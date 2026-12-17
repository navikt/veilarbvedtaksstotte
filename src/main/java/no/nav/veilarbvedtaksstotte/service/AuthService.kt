package no.nav.veilarbvedtaksstotte.service

import com.nimbusds.jwt.JWTClaimsSet
import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext
import no.nav.common.auth.context.AuthContextHolder
import no.nav.common.auth.context.UserRole
import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.Fnr
import no.nav.poao_tilgang.client.*
import no.nav.veilarbvedtaksstotte.domain.AuthKontekst
import no.nav.veilarbvedtaksstotte.domain.TilgangInnvilgetMedBrukerdata
import no.nav.veilarbvedtaksstotte.domain.vedtak.Vedtak
import no.nav.veilarbvedtaksstotte.utils.MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.text.ParseException
import java.util.*
import java.util.function.Supplier

@Service
class AuthService(
    private val aktorOppslagClient: AktorOppslagClient,
    private val oppfolgingsenhetService: OppfolgingsenhetService,
    private val authContextHolder: AuthContextHolder,
    private val poaoTilgangClient: PoaoTilgangClient,
    private val defaultUnleash: DefaultUnleash,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun sjekkVeilederUtenModiarolleTilgangTilBruker(
        fnr: Fnr
    ) {
        sjekkInternBruker()

        val veilederTilgangTilPerson = poaoTilgangClient.evaluatePolicy(
            NavAnsattUtenModiarolleTilgangTilEksternBrukerPolicyInput(
                hentInnloggetVeilederUUID(), fnr.get()
            )
        ).getOrThrow()

        if (veilederTilgangTilPerson.isDeny) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
    }

    fun sjekkVeilederTilgangTilBruker(tilgangType: TilgangType, fnr: Fnr) {
        sjekkVeilederTilgangTilBruker(
            tilgangType = tilgangType,
            fnrSupplier = { fnr },
            aktorIdSupplier = { aktorOppslagClient.hentAktorId(fnr) }
        )
    }

    fun sjekkTilgangTilBrukerOgEnhet(tilgangType: TilgangType, fnr: Fnr): AuthKontekst {
        return sjekkTilgangTilBrukerOgEnhet(
            tilgangType = tilgangType,
            fnrSupplier = { fnr },
            aktorIdSupplier = { aktorOppslagClient.hentAktorId(fnr) }
        )
    }

    fun sjekkTilgangTilBrukerOgEnhet(tilgangType: TilgangType, aktorId: AktorId): AuthKontekst {
        return sjekkTilgangTilBrukerOgEnhet(
            tilgangType = tilgangType,
            fnrSupplier = { aktorOppslagClient.hentFnr(aktorId) },
            aktorIdSupplier = { aktorId }
        )
    }

    // Når MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK er på sjekkes kun tilgang til brukeren
    // (NavAnsattTilgangTilEksternBrukerPolicyInput i poao-tilgang), ikke tilgang til brukerens oppfølgingsenhet.
    // Når flagget er av sjekkes både bruker- og enhetstilgang.
    fun sjekkTilgangTilBrukerEllerBrukerOgEnhet(tilgangType: TilgangType, fnr: Fnr): TilgangInnvilgetMedBrukerdata {
        return sjekkTilgangTilBrukerEllerBrukerOgEnhet(
            tilgangType = tilgangType,
            fnrSupplier = { fnr },
            aktorIdSupplier = { aktorOppslagClient.hentAktorId(fnr) }
        )
    }

    fun sjekkTilgangTilBrukerEllerBrukerOgEnhet(tilgangType: TilgangType, aktorId: AktorId): TilgangInnvilgetMedBrukerdata {
        return sjekkTilgangTilBrukerEllerBrukerOgEnhet(
            tilgangType = tilgangType,
            fnrSupplier = { aktorOppslagClient.hentFnr(aktorId) },
            aktorIdSupplier = { aktorId }
        )
    }

    private fun sjekkTilgangTilBrukerEllerBrukerOgEnhet(
        tilgangType: TilgangType,
        fnrSupplier: Supplier<Fnr>,
        aktorIdSupplier: Supplier<AktorId>,
    ): TilgangInnvilgetMedBrukerdata {
        sjekkInternBruker()

        val unleashContext = UnleashContext.builder()
            .userId(innloggetVeilederIdent)
            .build()

        return if (defaultUnleash.isEnabled(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK, unleashContext)) {
            sjekkVeilederTilgangTilBruker(
                tilgangType = tilgangType,
                fnrSupplier = fnrSupplier,
                aktorIdSupplier = aktorIdSupplier
            )
        } else {
            val authKontekst = sjekkTilgangTilBrukerOgEnhet(
                tilgangType = tilgangType,
                fnrSupplier = fnrSupplier,
                aktorIdSupplier = aktorIdSupplier
            )
            TilgangInnvilgetMedBrukerdata(fnr = Fnr.of(authKontekst.fnr), aktorId = AktorId.of(authKontekst.aktorId))
        }
    }

    fun sjekkEksternbrukerTilgangTilBruker(fnr: Fnr) {
        harSikkerhetsNivaa4()
        val desicion = poaoTilgangClient.evaluatePolicy(
            EksternBrukerTilgangTilEksternBrukerPolicyInput(
                hentInnloggetPersonIdent(), fnr.get()
            )
        ).getOrThrow()
        if (desicion.isDeny) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
    }

    private fun sjekkVeilederTilgangTilBruker(
        tilgangType: TilgangType,
        fnrSupplier: Supplier<Fnr>,
        aktorIdSupplier: Supplier<AktorId>
    ): TilgangInnvilgetMedBrukerdata {
        sjekkInternBruker()
        val fnr = fnrSupplier.get()
        val aktorId = aktorIdSupplier.get()

        val veilederTilgangTilPerson = poaoTilgangClient.evaluatePolicy(
            NavAnsattTilgangTilEksternBrukerPolicyInput(
                hentInnloggetVeilederUUID(), tilgangType, fnr.get()
            )
        ).getOrThrow()

        if (veilederTilgangTilPerson.isDeny) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }

        return TilgangInnvilgetMedBrukerdata(fnr = fnr, aktorId = aktorId)
    }

    private fun sjekkTilgangTilBrukerOgEnhet(
        tilgangType: TilgangType,
        fnrSupplier: Supplier<Fnr>,
        aktorIdSupplier: Supplier<AktorId>
    ): AuthKontekst {
        val brukerdata = sjekkVeilederTilgangTilBruker(
            tilgangType = tilgangType,
            fnrSupplier = fnrSupplier,
            aktorIdSupplier = aktorIdSupplier
        )
        val enhet = sjekkTilgangTilEnhet(brukerdata.fnr.get())
        return AuthKontekst(
            fnr = brukerdata.fnr.get(),
            aktorId = brukerdata.aktorId.get(),
            oppfolgingsenhet = enhet
        )
    }

    val innloggetVeilederIdent: String
        get() = authContextHolder
            .navIdent
            .orElseThrow { ResponseStatusException(HttpStatus.FORBIDDEN, "Fant ikke ident for innlogget veileder") }
            .get()

    fun hentInnloggetVeilederUUID(): UUID =
        authContextHolder
            .idTokenClaims.flatMap { authContextHolder.getStringClaim(it, "oid") }
            .map { UUID.fromString(it) }
            .orElseThrow { ResponseStatusException(HttpStatus.FORBIDDEN, "Fant ikke oid for innlogget veileder") }


    fun getFnrOrThrow(aktorId: String?): Fnr {
        return aktorOppslagClient.hentFnr(AktorId.of(aktorId))
    }

    fun sjekkErAnsvarligVeilederFor(vedtak: Vedtak) {
        if (vedtak.veilederIdent != innloggetVeilederIdent) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Ikke ansvarlig veileder.")
        }
    }

    fun harInnloggetVeilederTilgangTilBrukere(brukerFnrs: List<String>): Map<String, Boolean> {
        return harInnloggetVeilederTilgangTilBrukere(brukerFnrs) { veilederId, fnr ->
            NavAnsattTilgangTilEksternBrukerPolicyInput(veilederId, TilgangType.SKRIVE, fnr)
        }
    }

    fun harInnloggetVeilederTilgangTilBrukereMedKjerneregler(brukerFnrs: List<String>): Map<String, Boolean> {
        return harInnloggetVeilederTilgangTilBrukere(brukerFnrs) { veilederId, fnr ->
            NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput(veilederId, TilgangType.SKRIVE, fnr)
        }
    }

    private fun harInnloggetVeilederTilgangTilBrukere(
        brukerFnrs: List<String>,
        policyInput: (UUID, String) -> PolicyInput
    ): Map<String, Boolean> {
        val tilgangTilBrukere: MutableMap<String, Boolean> = HashMap()
        brukerFnrs.forEach {
            val permitTilgang = poaoTilgangClient.evaluatePolicy(
                policyInput(hentInnloggetVeilederUUID(), it)
            ).map { decision -> decision.isPermit }.getOrDefault(false)
            tilgangTilBrukere.put(it, permitTilgang)
        }
        return tilgangTilBrukere
    }

    fun erInnloggetBrukerModiaAdmin() {
        val veilederHarModiaAdmin = poaoTilgangClient.evaluatePolicy(
            NavAnsattTilgangTilModiaAdminPolicyInput(
                hentInnloggetVeilederUUID()
            )
        ).getOrThrow()

        if (veilederHarModiaAdmin.isDeny) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
    }

    fun sjekkInternBruker() {
        authContextHolder
            .role
            .filter { role: UserRole -> role == UserRole.INTERN }
            .orElseThrow { ResponseStatusException(HttpStatus.FORBIDDEN, "Ikke intern bruker") }
    }

    private fun sjekkTilgangTilEnhet(fnr: String): String {
        val enhet = oppfolgingsenhetService.hentOppfolgingsenhet(Fnr.of(fnr))
            .orElseThrow { ResponseStatusException(HttpStatus.FORBIDDEN, "Enhet er ikke satt på bruker") }

        val veilederTilgangTilEnhet = poaoTilgangClient.evaluatePolicy(
            NavAnsattTilgangTilNavEnhetPolicyInput(
                hentInnloggetVeilederUUID(), enhet.get()
            )
        ).getOrThrow()

        if (veilederTilgangTilEnhet.isDeny) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
        return enhet.get()
    }

    fun erSystemBruker(): Boolean {
        return authContextHolder.erSystemBruker()
    }

    fun erEksternBruker(): Boolean {
        return authContextHolder.erEksternBruker()
    }

    fun erInternBruker(): Boolean {
        return authContextHolder.erInternBruker()
    }

    fun harSystemTilSystemTilgang(): Boolean {
        return authContextHolder.erSystemBruker() && harAADRollerForSystemTilSystemTilgang(null)
    }

    fun harSystemTilSystemTilgangMedEkstraRolle(rolle: String?): Boolean {
        return authContextHolder.erSystemBruker() && harAADRollerForSystemTilSystemTilgang(rolle)
    }

    fun hentApplikasjonFraContex(): String? {
        return authContextHolder.idTokenClaims
            .flatMap { claims: JWTClaimsSet -> getStringClaimOrEmpty(claims, "azp_name") } //  "cluster:team:app"
            .map { claim: String ->
                claim.split(":".toRegex()).dropLastWhile { it.isEmpty() }
                    .toTypedArray()
            }
            .filter { claims: Array<String> -> claims.size == 3 }
            .map { claims: Array<String> -> claims[2] }
            .orElse(null)
    }

    private fun harAADRollerForSystemTilSystemTilgang(ekstraRolle: String?): Boolean {
        val roles = authContextHolder.idTokenClaims
            .flatMap { claims: JWTClaimsSet ->
                try {
                    return@flatMap Optional.ofNullable(claims.getStringListClaim("roles"))
                } catch (_: ParseException) {
                    return@flatMap Optional.empty<List<String>>()
                }
            }
            .orElse(emptyList())
        return roles.contains("access_as_application") && (ekstraRolle == null || roles.contains(ekstraRolle))
    }

    private fun hentInnloggetPersonIdent(): String {
        log.info("Henter personIdent fra claim")
        return authContextHolder
            .idTokenClaims.flatMap { authContextHolder.getStringClaim(it, "pid") }
            .orElseThrow { ResponseStatusException(HttpStatus.FORBIDDEN, "Kunne ikke hente pid fra token") }
    }

    private fun harSikkerhetsNivaa4() {
        log.info("Sjekker sikkerhetsnivå fra claim")
        val acrClaim = authContextHolder
            .idTokenClaims.flatMap { authContextHolder.getStringClaim(it, "acr") }

        if (acrClaim.isEmpty || acrClaim.get() != "Level4") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Kunne ikke hente acr fra token")
        }
    }

    fun sjekkModiaGenerellTilgang() {
        val decision = poaoTilgangClient.evaluatePolicy(
            NavAnsattTilgangTilModiaPolicyInput(hentInnloggetVeilederUUID())
        ).getOrDefault(Decision.Deny("Tilgangssjekk feilet", "POAO_TILGANG_FEIL"))

        if (!decision.isPermit) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Veileder mangler Modia generell tilgang")
        }
    }

    fun harTilgangTilKode6Brukere(): Boolean {
        return poaoTilgangClient.evaluatePolicy(
            NavAnsattBehandleStrengtFortroligBrukerePolicyInput(hentInnloggetVeilederUUID())
        ).getOrDefault(Decision.Deny("Tilgangssjekk feilet", "POAO_TILGANG_FEIL")).isPermit
    }


    companion object {
        private fun getStringClaimOrEmpty(claims: JWTClaimsSet, claimName: String): Optional<String> {
            return try {
                Optional.ofNullable(claims.getStringClaim(claimName))
            } catch (_: Exception) {
                Optional.empty()
            }
        }
    }
}
