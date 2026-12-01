package no.nav.veilarbvedtaksstotte.service

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext.builder
import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.NavIdent
import no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor.AoOppfolgingskontorClient
import no.nav.veilarbvedtaksstotte.client.norg2.Norg2Client
import no.nav.veilarbvedtaksstotte.client.veilarbportefolje.dto.Etiketter
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.VeilarbveilederClient
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktBruker
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktEnhetsvalgResponse
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktSok
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BrukereMedAntall
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.EnhetMedNavn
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

        val ekskluderteEnheter = if (!authService.harTilgangTilKode6Brukere()) {
            listOf(VIKAFOSSEN_ENHET_ID)
        } else {
            emptyList()
        }

        if (sok.filter.enheter.any { it in ekskluderteEnheter }) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Veileder mangler tilgang til enhet")
        }

        val resultat = beslutteroversiktRepository.sokEtterBrukere(sok, veilederIdent, ekskluderteEnheter)
        val brukereMedEtiketter = leggTilEtiketter(resultat.brukere)

        return resultat.copy(brukere = sensurerBrukere(brukereMedEtiketter))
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
        if (brukere.isEmpty()) return brukere

        val tilgang = authService.harInnloggetVeilederTilgangTilBrukere(brukere.map { it.brukerFnr })

        return brukere.map { bruker ->
            if (tilgang[bruker.brukerFnr] == true) bruker
            else bruker.copy(brukerFnr = "", brukerFornavn = "", brukerEtternavn = "")
        }
    }

    fun hentEnheterMedUtkast(): List<EnhetMedNavn> {
        val harKode6Tilgang = authService.harTilgangTilKode6Brukere()
        return beslutteroversiktRepository.hentEnheterMedUtkast()
            .filter { it.enhetId != VIKAFOSSEN_ENHET_ID || harKode6Tilgang }
    }

    fun hentEnhetsvalg(): BeslutteroversiktEnhetsvalgResponse {
        authService.sjekkModiaGenerellTilgang()
        val veilederIdent = NavIdent.of(authService.innloggetVeilederIdent)
        val harKode6Tilgang = authService.harTilgangTilKode6Brukere()

        val norgNavnPerEnhet = norg2Client.hentAktiveEnheter()
            .filter { it.enhetNr != null && it.navn != null }
            .associate { EnhetId.of(it.enhetNr) to it.navn }

        fun medNorgNavn(enhetId: EnhetId): EnhetMedNavn {
            val navn = norgNavnPerEnhet[enhetId]
                ?: norg2Client.hentEnhet(enhetId.get())?.navn
                ?: throw IllegalStateException("Fant ikke navn for enhet $enhetId i NORG")
            return EnhetMedNavn(enhetId = enhetId, enhetNavn = navn)
        }

        val lagredeValg = beslutteroversiktEnhetsvalgRepository.hentEnhetsvalg(veilederIdent) ?: emptyList()

        val valgteEnhetIder = lagredeValg
            .filter { it != VIKAFOSSEN_ENHET_ID || harKode6Tilgang }
            .distinct()
        val valgteEnhetIdSet = valgteEnhetIder.toSet()

        val enheterMedUtkastIder = beslutteroversiktRepository.hentEnheterMedUtkast()
            .map { it.enhetId }
            .filter { (it != VIKAFOSSEN_ENHET_ID || harKode6Tilgang) && it !in valgteEnhetIdSet }
        val enheterMedUtkastIdSet = enheterMedUtkastIder.toSet()

        val alleEnhetIder = aoOppfolgingskontorClient.hentAlleOppfolgingsenheter()
            .map { it.enhetId }
            .filter {
                (it != VIKAFOSSEN_ENHET_ID || harKode6Tilgang) &&
                    it !in valgteEnhetIdSet &&
                    it !in enheterMedUtkastIdSet
            }

        return BeslutteroversiktEnhetsvalgResponse(
            alleEnheter = alleEnhetIder.map(::medNorgNavn),
            enheterMedUtkast = enheterMedUtkastIder.map(::medNorgNavn),
            valgteEnheter = valgteEnhetIder.map(::medNorgNavn),
        )
    }

    fun lagreEnhetsvalg(enheter: List<EnhetId>) {
        authService.sjekkModiaGenerellTilgang()
        val veilederIdent = NavIdent.of(authService.innloggetVeilederIdent)

        if (enheter.any { it == VIKAFOSSEN_ENHET_ID } && !authService.harTilgangTilKode6Brukere()) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Veileder mangler tilgang til enhet")
        }

        val gyldigeEnhetIder = hentGyldigeEnhetIder()
        if (enheter.any { it !in gyldigeEnhetIder }) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Enhet er ikke et gyldig enhetsvalg")
        }

        beslutteroversiktEnhetsvalgRepository.lagreEnhetsvalg(veilederIdent, enheter.distinct())
    }

    private fun hentGyldigeEnhetIder(): Set<EnhetId> = buildSet {
        aoOppfolgingskontorClient.hentAlleOppfolgingsenheter().forEach { add(it.enhetId) }
        beslutteroversiktRepository.hentEnheterMedUtkast().forEach { add(it.enhetId) }
    }

    private companion object {
        val VIKAFOSSEN_ENHET_ID = EnhetId("2103")
    }
}
