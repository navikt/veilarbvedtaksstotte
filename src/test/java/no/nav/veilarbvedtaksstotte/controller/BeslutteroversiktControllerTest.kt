package no.nav.veilarbvedtaksstotte.controller

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext
import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.NavIdent
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktEnhetsvalgResponse
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktSok
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BeslutteroversiktSokFilter
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.BrukereMedAntall
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.EnhetMedNavn
import no.nav.veilarbvedtaksstotte.service.AuthService
import no.nav.veilarbvedtaksstotte.service.BeslutteroversiktService
import no.nav.veilarbvedtaksstotte.utils.MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.server.ResponseStatusException

@WebMvcTest(BeslutteroversiktController::class)
class BeslutteroversiktControllerTest {

    @MockitoBean
    lateinit var beslutteroversiktService: BeslutteroversiktService

    @MockitoBean
    lateinit var unleashService: DefaultUnleash

    @MockitoBean
    lateinit var authService: AuthService

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun `sok med null i enheter gir 400 uten å kalle tjenesten`() {
        sok("""{"filter":{"enheter":["1234",null]}}""")
            .andExpect(status().isBadRequest)

        verifyNoInteractions(beslutteroversiktService)
    }

    @Test
    fun `sok med gyldige enheter sendes videre til tjenesten`() {
        whenever(beslutteroversiktService.hentBeslutteroversikt(any())).thenReturn(BrukereMedAntall(emptyList(), 0))

        sok("""{"filter":{"enheter":["1234"]}}""")
            .andExpect(status().isOk)

        verify(beslutteroversiktService).hentBeslutteroversikt(
            BeslutteroversiktSok(filter = BeslutteroversiktSokFilter(enheter = listOf(EnhetId.of("1234"))))
        )
    }

    @Test
    fun `sok med antall over 100 gir 400 uten å kalle tjenesten`() {
        sok("""{"antall":101}""")
            .andExpect(status().isBadRequest)

        verifyNoInteractions(beslutteroversiktService)
    }

    @Test
    fun `sok med antall 100 sendes videre til tjenesten`() {
        whenever(beslutteroversiktService.hentBeslutteroversikt(any())).thenReturn(BrukereMedAntall(emptyList(), 0))

        sok("""{"antall":100}""")
            .andExpect(status().isOk)

        verify(beslutteroversiktService).hentBeslutteroversikt(BeslutteroversiktSok(antall = 100))
    }

    @Test
    fun `hentEnhetsvalg returnerer alleEnheter enheterMedUtkast og valgteEnheter nar toggle er pa`() {
        whenever(authService.innloggetVeilederIdent).thenReturn("Z123456")
        whenever(unleashService.isEnabled(eq(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK), any<UnleashContext>())).thenReturn(true)
        whenever(beslutteroversiktService.hentEnhetsvalg(eq(NavIdent.of("Z123456")), any())).thenReturn(
            BeslutteroversiktEnhetsvalgResponse(
                alleEnheter = listOf(EnhetMedNavn.of(EnhetId.of("4321"), "Nav Annen")),
                enheterMedUtkast = listOf(EnhetMedNavn.of(EnhetId.of("5678"), "Nav Med Utkast")),
                valgteEnheter = listOf(EnhetMedNavn.of(EnhetId.of("1234"), "Nav Eksempel"))
            )
        )

        mockMvc.perform(get("/api/beslutteroversikt/enheter"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.alleEnheter[0].enhetId").value("4321"))
            .andExpect(jsonPath("$.enheterMedUtkast[0].enhetId").value("5678"))
            .andExpect(jsonPath("$.valgteEnheter[0].enhetId").value("1234"))
            .andExpect(jsonPath("$.valgteEnheter[0].enhetNavn").value("Nav Eksempel"))

        verify(authService).sjekkModiaGenerellTilgang()
    }

    @Test
    fun `hentEnhetsvalg gir 403 uten modia-tilgang uten a kalle tjenesten`() {
        whenever(authService.innloggetVeilederIdent).thenReturn("Z123456")
        whenever(unleashService.isEnabled(eq(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK), any<UnleashContext>())).thenReturn(true)
        doThrow(ResponseStatusException(HttpStatus.FORBIDDEN)).whenever(authService).sjekkModiaGenerellTilgang()

        mockMvc.perform(get("/api/beslutteroversikt/enheter"))
            .andExpect(status().isForbidden)

        verifyNoInteractions(beslutteroversiktService)
    }

    @Test
    fun `lagreEnhetsvalg sender enheter videre til tjenesten nar toggle er pa`() {
        whenever(authService.innloggetVeilederIdent).thenReturn("Z123456")
        whenever(unleashService.isEnabled(eq(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK), any<UnleashContext>())).thenReturn(true)

        mockMvc.perform(
            put("/api/beslutteroversikt/enheter")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"enheter":["1234","4321"]}""")
        ).andExpect(status().isOk)

        verify(authService).sjekkModiaGenerellTilgang()
        verify(beslutteroversiktService).lagreEnhetsvalg(
            eq(NavIdent.of("Z123456")),
            eq(listOf(EnhetId.of("1234"), EnhetId.of("4321"))),
            any(),
        )
    }

    private fun sok(json: String) = mockMvc.perform(
        post("/api/beslutteroversikt/sok")
            .contentType(MediaType.APPLICATION_JSON)
            .content(json)
    )
}
