package no.nav.veilarbvedtaksstotte

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext
import no.nav.common.auth.context.AuthContextHolder
import no.nav.common.auth.context.AuthContextHolderThreadLocal
import no.nav.common.auth.context.UserRole
import no.nav.common.client.norg2.Enhet
import no.nav.common.health.HealthCheckResult
import no.nav.common.test.auth.AuthTestUtils.createAuthContext
import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.NorskIdent
import no.nav.common.utils.fn.UnsafeSupplier
import no.nav.poao_tilgang.client.Decision
import no.nav.poao_tilgang.client.NavAnsattBehandleStrengtFortroligBrukerePolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEksternBrukerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilModiaPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilNavEnhetPolicyInput
import no.nav.poao_tilgang.client.PoaoTilgangClient
import no.nav.poao_tilgang.client.PolicyInput
import no.nav.poao_tilgang.client.api.ApiResult
import no.nav.veilarbvedtaksstotte.client.norg2.EnhetKontaktinformasjon
import no.nav.veilarbvedtaksstotte.client.norg2.EnhetStedsadresse
import no.nav.veilarbvedtaksstotte.client.norg2.Norg2Client
import no.nav.veilarbvedtaksstotte.client.tilgangsmaskin.TilgangsmaskinClient
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.VeilarbveilederClient
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.dto.PortefoljeEnhet
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.dto.Veileder
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.dto.VeilederEnheterDTO
import no.nav.veilarbvedtaksstotte.config.ApplicationTestConfig
import no.nav.veilarbvedtaksstotte.controller.TilgangController
import no.nav.veilarbvedtaksstotte.utils.DbTestUtils
import no.nav.veilarbvedtaksstotte.utils.MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_BESLUTTER_IDENT
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_BESLUTTER_NAVN
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_FNR
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_OPPFOLGINGSENHET_ID
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_OPPFOLGINGSENHET_NAVN
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_VEILEDER_IDENT
import no.nav.veilarbvedtaksstotte.utils.TestData.TEST_VEILEDER_NAVN
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.reset
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.util.UUID

/**
 * Full verdikjedetest for kvalitetssikring av § 14 a-vedtak gjennom MockMvc mot ekte controllere,
 * servicer, AuthService og PostgreSQL.
 */
@SpringBootTest(classes = [KvalitetssikringVerdikjedeTest.TestApp::class])
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("local")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class KvalitetssikringVerdikjedeTest {

    @EnableAutoConfiguration
    @Import(ApplicationTestConfig::class, TilgangController::class)
    class TestApp

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Autowired
    lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    lateinit var unleash: DefaultUnleash

    @Autowired
    lateinit var authContextHolder: AuthContextHolder

    @MockitoBean
    lateinit var poaoTilgangClient: PoaoTilgangClient

    @MockitoBean
    lateinit var veilarbveilederClient: VeilarbveilederClient

    @MockitoBean
    lateinit var tilgangsmaskinClient: TilgangsmaskinClient

    @MockitoBean
    lateinit var norg2Client: Norg2Client

    private data class TestBruker(val ident: String, val navn: String, val oid: UUID)
    private var kvalitetssikrerHarTilgangTilBruker = true

    companion object {
        private val VEILEDER = TestBruker(
            ident = TEST_VEILEDER_IDENT,
            navn = TEST_VEILEDER_NAVN,
            oid = UUID.fromString("00000000-0000-0000-0000-000000000001")
        )
        private val KVALITETSSIKRER = TestBruker(
            ident = TEST_BESLUTTER_IDENT,
            navn = TEST_BESLUTTER_NAVN,
            oid = UUID.fromString("00000000-0000-0000-0000-000000000002")
        )

        private const val VEILEDER_ENHET = TEST_OPPFOLGINGSENHET_ID
        private const val KVALITETSSIKRER_ENHET = "5678"
        private const val KVALITETSSIKRER_ENHET_NAVN = "Nav Annen Enhet"

        @BeforeAll
        @JvmStatic
        fun initSystemProperties() {
            System.setProperty("KAFKA_SCHEMA_REGISTRY", "kafka_schema_registry")
            System.setProperty("KAFKA_SCHEMA_REGISTRY_USER", "kafka_schema_registry_user")
            System.setProperty("KAFKA_SCHEMA_REGISTRY_PASSWORD", "kafka_schema_registry_password")
        }
    }

    @BeforeEach
    fun setup() {
        DbTestUtils.cleanupDb(jdbcTemplate)
        reset(unleash, poaoTilgangClient, veilarbveilederClient, tilgangsmaskinClient, norg2Client)
        kvalitetssikrerHarTilgangTilBruker = true
        doAnswer {
            kvalitetssikrerHarTilgangTilBruker = true
        }.whenever(tilgangsmaskinClient).opprettEnkelttilgang(any(), any(), any(), any())

        val veilederEnhet = Enhet().setEnhetNr(VEILEDER_ENHET).setNavn(TEST_OPPFOLGINGSENHET_NAVN)
        whenever(norg2Client.checkHealth()).thenReturn(HealthCheckResult.healthy())
        whenever(norg2Client.hentAktiveEnheter()).thenReturn(listOf(veilederEnhet))
        whenever(norg2Client.hentEnhet(any())).thenReturn(veilederEnhet)
        whenever(norg2Client.hentKontaktinfo(any())).thenReturn(
            EnhetKontaktinformasjon(EnhetId.of(VEILEDER_ENHET), EnhetStedsadresse(null, null, null, null, null, null), "")
        )
        whenever(norg2Client.hentEnhetOrganisering(any())).thenReturn(emptyList())

        whenever(veilarbveilederClient.checkHealth()).thenReturn(HealthCheckResult.healthy())
        whenever(veilarbveilederClient.hentEnhetNavn(any())).thenAnswer { invocation ->
            when (invocation.getArgument<String>(0)) {
                VEILEDER_ENHET -> TEST_OPPFOLGINGSENHET_NAVN
                KVALITETSSIKRER_ENHET -> KVALITETSSIKRER_ENHET_NAVN
                else -> "Nav Ukjent"
            }
        }
        whenever(veilarbveilederClient.hentVeileder(any())).thenAnswer { invocation ->
            when (val ident = invocation.getArgument<String>(0)) {
                VEILEDER.ident -> Veileder(VEILEDER.ident, VEILEDER.navn)
                KVALITETSSIKRER.ident -> Veileder(KVALITETSSIKRER.ident, KVALITETSSIKRER.navn)
                else -> Veileder(ident, "Ukjent Veileder")
            }
        }
        whenever(veilarbveilederClient.hentVeilederNavn(any())).thenAnswer { invocation ->
            when (invocation.getArgument<String>(0)) {
                VEILEDER.ident -> VEILEDER.navn
                KVALITETSSIKRER.ident -> KVALITETSSIKRER.navn
                else -> "Ukjent Veileder"
            }
        }
    }

    @AfterEach
    fun cleanup() {
        DbTestUtils.cleanupDb(jdbcTemplate)
    }

    @Test
    fun `full kvalitetssikringsflyt med gammel tilgangsmodell der kvalitetssikrer har tilgang til brukers enhet`() {
        konfigurerTilgangsmodell(nyTilgangsmodell = false, kvalitetssikrerHarTilgangTilBrukersEnhet = true)

        kjorFullVerdikjede(nyTilgangsmodell = false)
    }

    @Test
    fun `full kvalitetssikringsflyt med ny tilgangsmodell der kvalitetssikrer mangler tilgang til brukers enhet`() {
        konfigurerTilgangsmodell(nyTilgangsmodell = true, kvalitetssikrerHarTilgangTilBrukersEnhet = false)

        kjorFullVerdikjede(nyTilgangsmodell = true)
    }

    @Test
    fun `enkelttilgang opprettes ikke nar kvalitetssikrer allerede har tilgang`() {
        konfigurerTilgangsmodell(nyTilgangsmodell = true, kvalitetssikrerHarTilgangTilBrukersEnhet = true)

        som(KVALITETSSIKRER, post("/api/v1/tilgang/enkelttilgang").jsonBody("""{"brukerId":"${TEST_FNR.get()}"}"""))
            .andExpect(status().isOk)

        verifyNoInteractions(tilgangsmaskinClient)
    }

    @Test
    fun `enkelttilgang opprettes nar kvalitetssikrer ikke allerede har tilgang`() {
        konfigurerTilgangsmodell(nyTilgangsmodell = true, kvalitetssikrerHarTilgangTilBrukersEnhet = false)
        kvalitetssikrerHarTilgangTilBruker = false

        som(KVALITETSSIKRER, post("/api/v1/tilgang/enkelttilgang").jsonBody("""{"brukerId":"${TEST_FNR.get()}"}"""))
            .andExpect(status().isOk)

        verify(tilgangsmaskinClient).opprettEnkelttilgang(
            eq(KVALITETSSIKRER.ident),
            eq(NorskIdent.of(TEST_FNR.get())),
            any(),
            any()
        )
    }

    @Test
    fun `ny tilgangsmodell avviser fortsatt opprettelse og overtakelse av utkast uten enhetstilgang`() {
        konfigurerTilgangsmodell(nyTilgangsmodell = true, kvalitetssikrerHarTilgangTilBrukersEnhet = false)
        val fnr = TEST_FNR.get()

        som(KVALITETSSIKRER, post("/api/utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isForbidden)

        som(VEILEDER, post("/api/utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)
        val opprettetUtkastJson = som(VEILEDER, post("/api/v2/hent-utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)
            .andReturn().response.contentAsString
        val vedtakId = objectMapper.readTree(opprettetUtkastJson).get("id").asLong()

        som(KVALITETSSIKRER, post("/api/utkast/$vedtakId/overta"))
            .andExpect(status().isForbidden)
    }

    private fun kjorFullVerdikjede(nyTilgangsmodell: Boolean) {
        val fnr = TEST_FNR.get()
        val forsteBegrunnelse = "Første begrunnelse for gradert varig tilpasset innsats"
        val oppdatertBegrunnelse = "Oppdatert begrunnelse etter tilbakemelding fra kvalitetssikrer"
        val meldingTekst = "Kan du utdype arbeidsevnevurderingen i begrunnelsen?"

        // 1) Utkast opprettes av veileder
        som(VEILEDER, post("/api/utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)

        val opprettetUtkastJson = som(VEILEDER, post("/api/v2/hent-utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)
            .andReturn().response.contentAsString
        val vedtakId = objectMapper.readTree(opprettetUtkastJson).get("id").asLong()

        // 2) Utkast endres av veileder og innsatsgruppe settes til en av de som krever kvalitetssikring
        som(
            VEILEDER,
            put("/api/utkast/$vedtakId").jsonBody(
                """
                {
                  "innsatsgruppe": "GRADERT_VARIG_TILPASSET_INNSATS",
                  "hovedmal": "BEHOLDE_ARBEID",
                  "begrunnelse": "$forsteBegrunnelse",
                  "opplysninger": ["Svarene dine fra da du registrerte deg"]
                }
                """.trimIndent()
            )
        ).andExpect(status().isOk)

        // 3) Kvalitetssikring startes av veileder
        som(VEILEDER, post("/api/beslutter/start").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)

        // 4) & 5) Kvalitetssikrer (på en annen enhet) søker opp utkast og finner det konkrete utkastet
        if (nyTilgangsmodell) {
            kvalitetssikrerHarTilgangTilBruker = false
        }
        val sokBody = """{"fra":0,"antall":100,"filter":{"enheter":["$VEILEDER_ENHET"]}}"""
        som(KVALITETSSIKRER, post("/api/beslutteroversikt/sok").jsonBody(sokBody))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.totaltAntall").value(1))
            .andExpect(jsonPath("$.brukere.length()").value(1))
            .andExpect(jsonPath("$.brukere[0].vedtakId").value(vedtakId))
            .andExpect(jsonPath("$.brukere[0].brukerFnr").value(fnr))
            .andExpect(jsonPath("$.brukere[0].brukerOppfolgingsenhetId").value(VEILEDER_ENHET))

        // 6) Kvalitetssikrer åpner utkastet og leser innholdet (med enkelttilgang i ny modell) og tar oppgaven
        if (nyTilgangsmodell) {
            som(KVALITETSSIKRER, post("/api/v1/tilgang/hent-tilgang").jsonBody("""{"brukerId":"$fnr"}"""))
                .andExpect(status().isOk)
                .andExpect(content().string("false"))
            som(KVALITETSSIKRER, post("/api/v1/tilgang/enkelttilgang").jsonBody("""{"brukerId":"$fnr"}"""))
                .andExpect(status().isOk)
            verify(tilgangsmaskinClient).opprettEnkelttilgang(
                eq(KVALITETSSIKRER.ident),
                eq(NorskIdent.of(fnr)),
                any(),
                any()
            )
            som(KVALITETSSIKRER, post("/api/v1/tilgang/hent-tilgang").jsonBody("""{"brukerId":"$fnr"}"""))
                .andExpect(status().isOk)
                .andExpect(content().string("true"))
        }

        som(KVALITETSSIKRER, post("/api/v2/utkast/hent-harUtkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)
            .andExpect(content().string("true"))

        som(KVALITETSSIKRER, post("/api/v2/hent-utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(vedtakId))
            .andExpect(jsonPath("$.innsatsgruppe").value("GRADERT_VARIG_TILPASSET_INNSATS"))
            .andExpect(jsonPath("$.begrunnelse").value(forsteBegrunnelse))

        som(KVALITETSSIKRER, get("/api/utkast/$vedtakId/beslutterprosessStatus"))
            .andExpect(status().isOk)

        som(KVALITETSSIKRER, get("/api/utkast/$vedtakId/pdf"))
            .andExpect(status().isOk)

        som(KVALITETSSIKRER, post("/api/v2/vedtak/hent-fattet").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)

        som(KVALITETSSIKRER, post("/api/v2/vedtak/hent-arena").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)

        som(KVALITETSSIKRER, get("/api/meldinger").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)

        som(KVALITETSSIKRER, post("/api/beslutter/bliBeslutter").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)

        // 7) Kvalitetssikrer skriver melding og sender tilbake til veileder
        som(
            KVALITETSSIKRER,
            post("/api/meldinger")
                .queryParam("vedtakId", vedtakId.toString())
                .jsonBody("""{"melding":"$meldingTekst"}""")
        ).andExpect(status().isOk)

        som(KVALITETSSIKRER, put("/api/beslutter/status").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)

        // 8) Veileder ser melding, tilpasser utkast og sender tilbake til kvalitetssikrer
        val meldingerJson = som(VEILEDER, get("/api/meldinger").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)
            .andReturn().response.contentAsString
        val meldinger = objectMapper.readTree(meldingerJson)
        assertTrue(
            meldinger.any {
                it.path("type").asString() == "DIALOG_MELDING" &&
                    it.path("melding").asString() == meldingTekst &&
                    it.path("opprettetAvIdent").asString() == KVALITETSSIKRER.ident
            },
            "Forventet å finne dialogmelding fra kvalitetssikrer i: $meldingerJson"
        )

        som(
            VEILEDER,
            put("/api/utkast/$vedtakId").jsonBody(
                """
                {
                  "innsatsgruppe": "GRADERT_VARIG_TILPASSET_INNSATS",
                  "hovedmal": "BEHOLDE_ARBEID",
                  "begrunnelse": "$oppdatertBegrunnelse",
                  "opplysninger": ["Svarene dine fra da du registrerte deg"]
                }
                """.trimIndent()
            )
        ).andExpect(status().isOk)

        som(VEILEDER, put("/api/beslutter/status").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)

        // 9) Kvalitetssikrer ser endringene og godkjenner utkastet
        som(KVALITETSSIKRER, post("/api/v2/hent-utkast").jsonBody("""{"fnr":"$fnr"}"""))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.begrunnelse").value(oppdatertBegrunnelse))

        som(KVALITETSSIKRER, post("/api/beslutter/godkjenn").queryParam("vedtakId", vedtakId.toString()))
            .andExpect(status().isOk)

        // 10) Veileder fatter vedtak
        som(VEILEDER, post("/api/utkast/$vedtakId/fattVedtak"))
            .andExpect(status().isOk)

        // 11) Kvalitetssikrer observerer at utkastet er borte fra søket
        val sokEtterFattetJson = som(KVALITETSSIKRER, post("/api/beslutteroversikt/sok").jsonBody(sokBody))
            .andExpect(status().isOk)
            .andReturn().response.contentAsString
        val sokEtterFattet = objectMapper.readTree(sokEtterFattetJson)
        assertEquals(0, sokEtterFattet.get("totaltAntall").asInt())
        assertEquals(0, sokEtterFattet.get("brukere").size())
    }

    private fun konfigurerTilgangsmodell(
        nyTilgangsmodell: Boolean,
        kvalitetssikrerHarTilgangTilBrukersEnhet: Boolean,
    ) {
        whenever(unleash.isEnabled(eq(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK), any<UnleashContext>()))
            .thenReturn(nyTilgangsmodell)

        val kvalitetssikrerEnheter = buildList {
            add(PortefoljeEnhet(KVALITETSSIKRER_ENHET, KVALITETSSIKRER_ENHET_NAVN))
            if (kvalitetssikrerHarTilgangTilBrukersEnhet) {
                add(PortefoljeEnhet(VEILEDER_ENHET, TEST_OPPFOLGINGSENHET_NAVN))
            }
        }

        whenever(veilarbveilederClient.hentInnloggetVeilederEnheter()).thenAnswer {
            when (val ident = authContextHolder.navIdent.orElseThrow().get()) {
                VEILEDER.ident -> VeilederEnheterDTO(
                    VEILEDER.ident,
                    listOf(PortefoljeEnhet(VEILEDER_ENHET, TEST_OPPFOLGINGSENHET_NAVN))
                )
                KVALITETSSIKRER.ident -> VeilederEnheterDTO(KVALITETSSIKRER.ident, kvalitetssikrerEnheter)
                else -> VeilederEnheterDTO(ident, emptyList())
            }
        }

        whenever(poaoTilgangClient.evaluatePolicy(any())).thenAnswer { invocation ->
            val decision = when (val input = invocation.getArgument<PolicyInput>(0)) {
                is NavAnsattTilgangTilModiaPolicyInput -> Decision.Permit
                is NavAnsattBehandleStrengtFortroligBrukerePolicyInput -> Decision.Permit
                is NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput -> Decision.Permit
                is NavAnsattTilgangTilEksternBrukerPolicyInput -> when {
                    input.navAnsattAzureId == KVALITETSSIKRER.oid &&
                        kvalitetssikrerHarTilgangTilBruker -> Decision.Permit
                    input.navAnsattAzureId == VEILEDER.oid -> Decision.Permit
                    else -> Decision.Deny("Kvalitetssikrer mangler tilgang til brukeren", "IKKE_TILGANG_TIL_BRUKER")
                }
                is NavAnsattTilgangTilNavEnhetPolicyInput -> when {
                    input.navAnsattAzureId == VEILEDER.oid && input.navEnhetId == VEILEDER_ENHET -> Decision.Permit
                    input.navAnsattAzureId == KVALITETSSIKRER.oid && input.navEnhetId == KVALITETSSIKRER_ENHET -> Decision.Permit
                    input.navAnsattAzureId == KVALITETSSIKRER.oid && input.navEnhetId == VEILEDER_ENHET && kvalitetssikrerHarTilgangTilBrukersEnhet -> Decision.Permit
                    else -> Decision.Deny("Mangler enhetstilgang til ${input.navEnhetId}", "IKKE_TILGANG_TIL_ENHET")
                }
                else -> Decision.Deny("Ukjent policy: ${input::class.simpleName}", "UKJENT_POLICY")
            }
            ApiResult.success(decision)
        }
    }

    private fun som(bruker: TestBruker, request: MockHttpServletRequestBuilder): ResultActions {
        val authContext = createAuthContext(
            UserRole.INTERN,
            mapOf(
                "sub" to bruker.ident,
                "NAVident" to bruker.ident,
                "oid" to bruker.oid.toString()
            )
        )
        return AuthContextHolderThreadLocal.instance().withContext(
            authContext,
            UnsafeSupplier { mockMvc.perform(request) }
        )
    }

    private fun MockHttpServletRequestBuilder.jsonBody(json: String): MockHttpServletRequestBuilder =
        contentType(MediaType.APPLICATION_JSON).content(json)
}
