package no.nav.veilarbvedtaksstotte.controller

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import no.nav.common.types.identer.NavIdent
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktEnhetsvalgResponse
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktSok
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BrukereMedAntall
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.LagreEnhetsvalgRequest
import no.nav.veilarbvedtaksstotte.service.AuthService
import no.nav.veilarbvedtaksstotte.service.BeslutteroversiktService
import no.nav.veilarbvedtaksstotte.utils.MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException

@RestController
@RequestMapping("/api/beslutteroversikt")
@Tag(
    name = "Kvalitetssikringsoversikt",
    description = "Funksjonalitet knyttet til kvalitetssikringsoversikten. Kvalitetssikringsoversikten gir mulighet " +
            "for kvalitetssikrere å følge opp utkast til § 14 a-vedtak som krever kvalitetssikring."
)
class BeslutteroversiktController @Autowired constructor(
    private val beslutteroversiktService: BeslutteroversiktService,
    private val unleashService: DefaultUnleash,
    private val authService: AuthService
) {
    @PostMapping("/sok")
    @Operation(
        summary = "Søk",
        description = """
                    Søker etter utkast til § 14 a-vedtak som krever kvalitetssikring.
                    Søket støtter paginering, sortering og følgende filtreringsmuligheter:
                    
                    * filtrering på en liste med Nav-enheter
                      * default oppførsel er å hente utkast for alle Nav-enheter som autentisert kvalitetssikrer har tilgang til
                    * filtrering på kvalitetssikringsstatusen til utkastet
                      * default oppførsel er å inkludere alle utkast uavhengig av status
                    * filtrering på autentisert kvalitetssikrer egne brukere
                      * default oppførsel er å inkludere alle utkast for alle brukere på alle Nav-enhetene som autentisert kvalitetssikrer har tilgang til
                    
                    Se `BeslutteroversiktSok`-modellen for detaljert beskrivelse av de ulike parametrene.
                    """,
        responses = [
            ApiResponse(
                responseCode = "200",
                content = [Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = BrukereMedAntall::class)
                )]
            ),
            ApiResponse(
                responseCode = "400",
                content = [Content(schema = Schema(hidden = true))]
            ),
            ApiResponse(
                responseCode = "403",
                content = [Content(schema = Schema(hidden = true))]
            ),
            ApiResponse(
                responseCode = "404",
                content = [Content(schema = Schema(hidden = true))]
            ),
            ApiResponse(
                responseCode = "500",
                content = [Content(schema = Schema(hidden = true))]
            )]
    )
    fun sokEtterUtkastTilKvalitetssikring(@RequestBody sokData: BeslutteroversiktSok): BrukereMedAntall? {
        if (sokData.antall > MAKS_ANTALL_PER_SIDE) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "antall kan ikke være større enn $MAKS_ANTALL_PER_SIDE")
        }

        return beslutteroversiktService.hentBeslutteroversikt(sokData)
    }

    @GetMapping("/enheter")
    @Operation(
        summary = "Hent enhetsvalg for kvalitetssikringsoversikten",
        description = """
                    Henter tre disjunkte lister med enheter. En enhet ligger bare i én av dem, i denne prioriteten:
                    
                    * valgteEnheter: innlogget veileders lagrede enhetsvalg. Listen er ikke filtrert mot de andre
                      listene, og kan inneholde enheter som ikke lenger har utkast eller er nedlagt.
                    * enheterMedUtkast: enheter med utkast i status TRENGER_BESLUTTER, KLAR_TIL_BESLUTTER eller
                      KLAR_TIL_VEILEDER som ikke er valgt.
                    * alleEnheter: øvrige oppfølgingskontor fra ao-oppfolgingskontor.
                    
                    Enhetsnavn hentes fra NORG. Enhet 2103 vises bare ved tilgang til 0000-GA-Strengt_Fortrolig_Adresse.
                    """,
        responses = [
            ApiResponse(
                responseCode = "200",
                content = [Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = Schema(implementation = BeslutteroversiktEnhetsvalgResponse::class)
                )]
            ),
            ApiResponse(responseCode = "403", content = [Content(schema = Schema(hidden = true))]),
            ApiResponse(responseCode = "500", content = [Content(schema = Schema(hidden = true))])
        ]
    )
    fun hentEnhetsvalg(): BeslutteroversiktEnhetsvalgResponse {
        sjekkLandsdekkendeKvalitetssikringToggle()
        authService.sjekkModiaGenerellTilgang()
        return beslutteroversiktService.hentEnhetsvalg(NavIdent.of(authService.innloggetVeilederIdent))
    }

    @PutMapping("/enheter")
    @Operation(
        summary = "Lagre enhetsvalg for kvalitetssikringsoversikten",
        description = """
                    Erstatter innlogget veileders lagrede enhetsvalg. Hver enhet må være et oppfølgingskontor fra
                    ao-oppfolgingskontor, ha utkast til kvalitetssikring, eller allerede være lagret som enhetsvalg
                    for veilederen. Enhet 2103 krever tilgang til 0000-GA-Strengt_Fortrolig_Adresse.
                    """,
        responses = [
            ApiResponse(responseCode = "200", content = [Content(schema = Schema(hidden = true))]),
            ApiResponse(responseCode = "400", content = [Content(schema = Schema(hidden = true))]),
            ApiResponse(responseCode = "403", content = [Content(schema = Schema(hidden = true))]),
            ApiResponse(responseCode = "500", content = [Content(schema = Schema(hidden = true))])
        ]
    )
    fun lagreEnhetsvalg(@RequestBody request: LagreEnhetsvalgRequest) {
        sjekkLandsdekkendeKvalitetssikringToggle()
        authService.sjekkModiaGenerellTilgang()
        beslutteroversiktService.lagreEnhetsvalg(NavIdent.of(authService.innloggetVeilederIdent), request.enheter)
    }

    private fun sjekkLandsdekkendeKvalitetssikringToggle() {
        val unleashContext = UnleashContext.builder()
            .userId(authService.innloggetVeilederIdent)
            .build()

        if (!unleashService.isEnabled(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK, unleashContext)) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
    }

    private companion object {
        const val MAKS_ANTALL_PER_SIDE = 100
    }
}
