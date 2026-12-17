package no.nav.veilarbvedtaksstotte.service

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext.builder
import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.NavIdent
import no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor.AoOppfolgingskontorClient
import no.nav.veilarbvedtaksstotte.client.norg2.Norg2Client
import no.nav.veilarbvedtaksstotte.client.veilarbportefolje.dto.Etiketter
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.VeilarbveilederClient
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.*
import no.nav.veilarbvedtaksstotte.repository.BeslutteroversiktEnhetsvalgRepository
import no.nav.veilarbvedtaksstotte.repository.BeslutteroversiktRepository
import no.nav.veilarbvedtaksstotte.utils.MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException

@Service
class BeslutteroversiktService(
    private val beslutteroversiktRepository: BeslutteroversiktRepository,
    private val beslutteroversiktEnhetsvalgRepository: BeslutteroversiktEnhetsvalgRepository,
    private val aoOppfolgingskontorClient: AoOppfolgingskontorClient,
    private val norg2Client: Norg2Client,
    private val veiledereOgEnhetClient: VeilarbveilederClient,
    private val etiketterService: EtiketterService,
    private val authService: AuthService,
    private val defaultUnleash: DefaultUnleash
) {
    fun hentBeslutteroversikt(sok: BeslutteroversiktSok): BrukereMedAntall {
        val veilederIdent = NavIdent.of(authService.innloggetVeilederIdent)

        val context = builder().userId(veilederIdent.get()).build()
        return if (defaultUnleash.isEnabled(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK, context)) {
            hentForAlleEnheter(sok, veilederIdent)
        } else {
            hentForVeiledersEnheter(sok, veilederIdent)
        }
    }

    private fun hentForAlleEnheter(sok: BeslutteroversiktSok, veilederIdent: NavIdent): BrukereMedAntall {
        authService.sjekkModiaGenerellTilgang()

        val ekskluderteEnheter = hentEkskluderteEnheter()

        if (sok.filter.enheter.any { it in ekskluderteEnheter }) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Veileder mangler tilgang til enhet")
        }

        val resultat = beslutteroversiktRepository.sokEtterBrukere(sok, veilederIdent, ekskluderteEnheter)
        val brukereMedEtiketter = leggTilEtiketter(resultat.brukere)

        return resultat.copy(
            brukere = sensurerBrukere(brukereMedEtiketter, authService::harInnloggetVeilederTilgangTilBrukereMedKjerneregler)
        )
    }

    // Søk begrenset til veilederens enheter (togglen er av).
    private fun hentForVeiledersEnheter(sok: BeslutteroversiktSok, veilederIdent: NavIdent): BrukereMedAntall {
        val enheterFilter = bestemEnheter(sok.filter.enheter, hentVeilederEnheter())

        // Repository tolker tom enhetsliste som «ingen enhetsfilter» og ville returnert utkast fra alle enheter.
        // En veileder uten enheter har ikke tilgang til noen utkast.
        if (enheterFilter.isEmpty()) return BrukereMedAntall(brukere = emptyList(), totaltAntall = 0)

        val sokMedEnheter = sok.copy(filter = sok.filter.copy(enheter = enheterFilter))

        val resultat = beslutteroversiktRepository.sokEtterBrukere(sokMedEnheter, veilederIdent)
        val brukereMedEtiketter = leggTilEtiketter(resultat.brukere)

        return resultat.copy(brukere = sensurerBrukere(brukereMedEtiketter))
    }

    // Tomt filter betyr alle enhetene veilederen har tilgang til.
    // Søkte enheter utenfor veilederens enheter gir 403.
    private fun bestemEnheter(sokteEnheter: List<EnhetId>, veilederEnheter: List<EnhetId>): List<EnhetId> {
        if (sokteEnheter.isEmpty()) return veilederEnheter

        if (!veilederEnheter.containsAll(sokteEnheter)) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Veileder mangler tilgang til enhet")
        }

        return sokteEnheter
    }

    private fun hentVeilederEnheter(): List<EnhetId> {
        val enheter = checkNotNull(veiledereOgEnhetClient.hentInnloggetVeilederEnheter()?.enhetliste) {
            "Fant ikke veilederens enheter"
        }
        return enheter.mapTo(ArrayList()) { enhet ->
            EnhetId(checkNotNull(enhet?.enhetId) { "Veilederens enhet mangler identifikator" })
        }
    }

    private fun leggTilEtiketter(brukere: List<BeslutteroversiktBruker>): List<BeslutteroversiktBruker> {
        if (brukere.isEmpty()) return emptyList()

        val etiketterForBrukere: Map<String, Etiketter> = etiketterService.hentEtiketter(brukere.map { it.brukerFnr })
        return brukere.map { bruker ->
            val etiketter: Etiketter? = etiketterForBrukere[bruker.brukerFnr]
            if (etiketter != null) bruker.copy(etiketter = etiketter) else bruker
        }
    }

    // Returnerer brukerne i samme rekkefølge. Brukere veilederen ikke har bekreftet tilgang til,
    // får tomt fnr og navn.
    fun sensurerBrukere(brukere: List<BeslutteroversiktBruker>): List<BeslutteroversiktBruker> {
        return sensurerBrukere(brukere, authService::harInnloggetVeilederTilgangTilBrukere)
    }

    private fun sensurerBrukere(
        brukere: List<BeslutteroversiktBruker>,
        sjekkTilgang: (List<String>) -> Map<String, Boolean>
    ): List<BeslutteroversiktBruker> {
        if (brukere.isEmpty()) return brukere

        val tilgang = sjekkTilgang(brukere.map { it.brukerFnr })

        return brukere.map { bruker ->
            if (tilgang[bruker.brukerFnr] == true) bruker
            else bruker.copy(brukerFnr = "", brukerFornavn = "", brukerEtternavn = "")
        }
    }

    // Enheter innlogget veileder ikke skal se. Hver regel legger til enheter uavhengig av de andre.
    fun hentEkskluderteEnheter(): List<EnhetId> = buildList {
        if (!authService.harTilgangTilKode6Brukere()) add(VIKAFOSSEN_ENHET_ID)
    }

    fun hentEnhetsvalg(
        veilederIdent: NavIdent,
        ekskluderteEnheter: List<EnhetId> = hentEkskluderteEnheter(),
    ): BeslutteroversiktEnhetsvalgResponse {
        val oppfolgingsenheter = aoOppfolgingskontorClient.hentAlleOppfolgingsenheter()
        val utkastEnheter = beslutteroversiktRepository.hentEnheterMedUtkast()

        val lagredeValg = beslutteroversiktEnhetsvalgRepository.hentEnhetsvalg(veilederIdent) ?: emptyList()

        val valgteEnhetIder = lagredeValg
            .filter { it !in ekskluderteEnheter }
            .toSortedSet(ETTER_ENHET_ID)

        val enheterMedUtkastIder = utkastEnheter
            .filter { it !in ekskluderteEnheter && it !in valgteEnhetIder }
            .toSortedSet(ETTER_ENHET_ID)

        val alleEnhetIder = oppfolgingsenheter
            .filter {
                it !in ekskluderteEnheter &&
                        it !in valgteEnhetIder &&
                        it !in enheterMedUtkastIder
            }
            .toSortedSet(ETTER_ENHET_ID)

        val enhetsnavn = hentEnhetsnavnFraNorg(buildSet {
            addAll(valgteEnhetIder)
            addAll(enheterMedUtkastIder)
            addAll(alleEnhetIder)
        })

        fun Set<EnhetId>.medNavn() = map { EnhetMedNavn(enhetId = it, enhetNavn = enhetsnavn.getValue(it)) }

        return BeslutteroversiktEnhetsvalgResponse(
            alleEnheter = alleEnhetIder.medNavn(),
            enheterMedUtkast = enheterMedUtkastIder.medNavn(),
            valgteEnheter = valgteEnhetIder.medNavn(),
        )
    }

    // NORG er fasit for enhetsnavn. Aktive enheter hentes i ett kall; inaktive eller nedlagte enheter,
    // for eksempel tidligere lagrede valg etter en sammenslåing, slås opp enkeltvis via hentEnhet
    // (/api/v1/enhet/{id}, uten statusfilter). Begge kallene caches i 12 timer i CachedNorg2Client.
    private fun hentEnhetsnavnFraNorg(enhetIder: Set<EnhetId>): Map<EnhetId, Enhetsnavn> {
        val aktiveEnheter = norg2Client.hentAktiveEnheter().associate { enhet ->
            val enhetNr = checkNotNull(enhet.enhetNr) { "Enhet fra NORG mangler enhetNr" }
            val navn = checkNotNull(enhet.navn) { "Enhet $enhetNr fra NORG mangler navn" }

            EnhetId.of(enhetNr) to Enhetsnavn(navn)
        }

        return enhetIder.associateWith { enhetId ->
            aktiveEnheter[enhetId]
                ?: Enhetsnavn(checkNotNull(norg2Client.hentEnhet(enhetId.get())?.navn) { "Fant ikke navn for enhet $enhetId i NORG" })
        }
    }

    fun lagreEnhetsvalg(
        veilederIdent: NavIdent,
        enheter: List<EnhetId>,
        ekskluderteEnheter: List<EnhetId> = hentEkskluderteEnheter(),
    ) {
        if (enheter.any { it in ekskluderteEnheter }) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Veileder mangler tilgang til enhet")
        }

        if (enheter.isNotEmpty()) {
            val gyldigeEnhetIder = hentGyldigeEnhetIder(veilederIdent)
            if (enheter.any { it !in gyldigeEnhetIder }) {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Enhet er ikke et gyldig enhetsvalg")
            }
        }

        beslutteroversiktEnhetsvalgRepository.lagreEnhetsvalg(veilederIdent, enheter.distinct())
    }

    // Godtar enheter som finnes i minst én av listene fra GET: oppfølgingskontor, enheter med utkast,
    // eller enheter veilederen allerede har lagret (f.eks. en enhet som er slått sammen og inaktivert).
    private fun hentGyldigeEnhetIder(veilederIdent: NavIdent): Set<EnhetId> = buildSet {
        addAll(aoOppfolgingskontorClient.hentAlleOppfolgingsenheter())
        addAll(beslutteroversiktRepository.hentEnheterMedUtkast())
        addAll(beslutteroversiktEnhetsvalgRepository.hentEnhetsvalg(veilederIdent).orEmpty())
    }

    private companion object {
        val VIKAFOSSEN_ENHET_ID = EnhetId("2103")
        val ETTER_ENHET_ID: Comparator<EnhetId> = compareBy { it.get() }
    }
}
