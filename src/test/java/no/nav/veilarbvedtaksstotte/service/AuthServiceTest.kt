package no.nav.veilarbvedtaksstotte.service

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext
import no.nav.common.auth.context.AuthContext
import no.nav.common.auth.context.AuthContextHolderThreadLocal
import no.nav.common.auth.context.UserRole
import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.test.auth.AuthTestUtils.createAuthContext
import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.EnhetId
import no.nav.common.utils.fn.UnsafeRunnable
import no.nav.poao_tilgang.client.Decision
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEksternBrukerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilModiaPolicyInput
import no.nav.poao_tilgang.client.NavAnsattTilgangTilNavEnhetPolicyInput
import no.nav.poao_tilgang.client.PoaoTilgangClient
import no.nav.poao_tilgang.client.TilgangType
import no.nav.poao_tilgang.client.api.ApiResult
import no.nav.poao_tilgang.client.api.NetworkApiException
import no.nav.veilarbvedtaksstotte.utils.MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK
import no.nav.veilarbvedtaksstotte.utils.TestData
import no.nav.veilarbvedtaksstotte.utils.TestUtils.assertThrowsWithMessage
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import org.mockito.kotlin.whenever
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.util.*

class AuthServiceTest {
    var authContextHolder = AuthContextHolderThreadLocal.instance()
    var aktorOppslagClient = mock(AktorOppslagClient::class.java)
    var oppfolgingsenhetService = mock(OppfolgingsenhetService::class.java)
    var poaoTilgangClient = org.mockito.kotlin.mock<PoaoTilgangClient>()
    var defaultUnleash = mock(DefaultUnleash::class.java)
    var authService =
        AuthService(aktorOppslagClient, oppfolgingsenhetService, authContextHolder, poaoTilgangClient, defaultUnleash)

    @BeforeEach
    fun setup() {
        `when`(aktorOppslagClient.hentAktorId(TestData.TEST_FNR)).thenReturn(AktorId.of(TestData.TEST_AKTOR_ID_STRING))
        `when`(aktorOppslagClient.hentFnr(AktorId.of(TestData.TEST_AKTOR_ID_STRING))).thenReturn(TestData.TEST_FNR)
        `when`(oppfolgingsenhetService.hentOppfolgingsenhet(TestData.TEST_FNR)).thenReturn(Optional.of(EnhetId.of(TestData.TEST_OPPFOLGINGSENHET_ID)))
    }

    @Test
    fun sjekkTilgangTilBruker__gir_tilgang_for_intern_bruker() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Permit))
        withContext(UserRole.INTERN) {
            authService.sjekkVeilederTilgangTilBruker(
                tilgangType = TilgangType.SKRIVE,
                fnr = TestData.TEST_FNR
            )
        }
    }

    @Test
    fun sjekkTilgangTilBruker__kaster_exception_for_andre_enn_ekstern_bruker() {
        UserRole.entries.filter { userRole: UserRole -> userRole != UserRole.INTERN }.forEach { userRole: UserRole ->
            withContext(userRole) {
                assertThrowsWithMessage<ResponseStatusException>("""403 FORBIDDEN "Ikke intern bruker"""") {
                    authService.sjekkVeilederTilgangTilBruker(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
                }
            }
        }
    }

    @Test
    fun sjekkTilgangTilBruker__kaster_exception_ved_manglende_tilgang_til_bruker() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Deny("", "")))
        withContext(UserRole.INTERN) {
            assertThrowsWithMessage<ResponseStatusException>("403 FORBIDDEN") {
                authService.sjekkVeilederTilgangTilBruker(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
            }
        }
    }

    @Test
    fun sjekkTilgangTilBruker__skal_bruke_poao_tilgang_hvis_toggle_er_pa() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Permit))
        withContext(UserRole.INTERN) {
            authService.sjekkVeilederTilgangTilBruker(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
        }
        org.mockito.kotlin.verify(poaoTilgangClient, times(1)).evaluatePolicy(org.mockito.kotlin.any())
    }

    @Test
    fun sjekkTilgangTilBruker__skal_kaste_exception_hvis_poao_tilgang_gir_decision_deny() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Deny("", "")))
        withContext(UserRole.INTERN) {
            assertThrowsWithMessage<ResponseStatusException>("403 FORBIDDEN") {
                authService.sjekkVeilederTilgangTilBruker(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
            }
        }
        org.mockito.kotlin.verify(poaoTilgangClient, times(1)).evaluatePolicy(org.mockito.kotlin.any())
    }

    @Test
    fun sjekkTilgangTilEnhet__skal_bruke_poao_tilgang_hvis_toggle_er_pa() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Permit))
        withContext(UserRole.INTERN) {
            authService.sjekkTilgangTilBrukerOgEnhet(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
        }
        org.mockito.kotlin.verify(poaoTilgangClient, times(1))
            .evaluatePolicy(org.mockito.kotlin.any<NavAnsattTilgangTilNavEnhetPolicyInput>())
    }


    @Test
    fun sjekkTilgangTilBrukerOgEnhet__sjekkTilgangTilBruker__gir_tilgang_for_intern_bruker() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Permit))
        withContext(UserRole.INTERN) {
            authService.sjekkTilgangTilBrukerOgEnhet(
                tilgangType = TilgangType.SKRIVE,
                fnr = TestData.TEST_FNR
            )
        }
    }

    @Test
    fun sjekkTilgangTilBrukerOgEnhet__kaster_exception_for_andre_enn_ekstern_bruker() {
        Arrays.stream(UserRole.values()).filter { userRole: UserRole -> userRole != UserRole.INTERN }
            .forEach { userRole: UserRole ->
                withContext(userRole) {
                    assertThrowsWithMessage<ResponseStatusException>("""403 FORBIDDEN "Ikke intern bruker"""") {
                        authService.sjekkTilgangTilBrukerOgEnhet(
                            tilgangType = TilgangType.SKRIVE,
                            fnr = TestData.TEST_FNR
                        )
                    }
                }
            }
    }

    @Test
    fun sjekkTilgangTilBrukerOgEnhet__kaster_exception_ved_manglende_tilgang_til_bruker() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Deny("", "")))
        withContext(UserRole.INTERN) {
            assertThrowsWithMessage<ResponseStatusException>("403 FORBIDDEN") {
                authService.sjekkTilgangTilBrukerOgEnhet(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
            }
        }
    }

    @Test
    fun sjekkTilgangTilBrukerOgEnhet__kaster_exception_ved_manglende_tilgang_til_enhet() {
        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Deny("", "")))
        withContext(UserRole.INTERN) {
            assertThrowsWithMessage<ResponseStatusException>("403 FORBIDDEN") {
                authService.sjekkTilgangTilBrukerOgEnhet(tilgangType = TilgangType.SKRIVE, fnr = TestData.TEST_FNR)
            }
        }
    }

    @Test
    fun testHarInnloggetVeilederTilgangTilBrukere() {
        val brukere = listOf("1111", "2222", "33333", "44444")

        whenever(
            poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())
        ).thenReturn(ApiResult.success(Decision.Permit))
        withContext(UserRole.INTERN) {
            val harInnloggetVeilederTilgangTilBrukere = authService.harInnloggetVeilederTilgangTilBrukere(brukere)
            assertEquals(harInnloggetVeilederTilgangTilBrukere.size, brukere.size)
            assertTrue(
                harInnloggetVeilederTilgangTilBrukere.keys.stream()
                    .allMatch { harInnloggetVeilederTilgangTilBrukere.get(it) == true })
        }
    }

    @Test
    fun `kjerneregler krever SKRIVE og gir bare tilgang ved permit`() {
        val brukere = listOf("1111", "2222", "3333")
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any()))
            .thenReturn(ApiResult.success(Decision.Deny("", "")))

        withContext(UserRole.INTERN) {
            val veilederId = authService.hentInnloggetVeilederUUID()
            whenever(
                poaoTilgangClient.evaluatePolicy(
                    NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput(veilederId, TilgangType.SKRIVE, brukere[0])
                )
            ).thenReturn(ApiResult.success(Decision.Permit))
            whenever(
                poaoTilgangClient.evaluatePolicy(
                    NavAnsattTilgangTilEksternBrukerKjernereglerPolicyInput(veilederId, TilgangType.SKRIVE, brukere[2])
                )
            ).thenReturn(ApiResult.failure(NetworkApiException(RuntimeException("nede"))))

            assertEquals(
                mapOf(brukere[0] to true, brukere[1] to false, brukere[2] to false),
                authService.harInnloggetVeilederTilgangTilBrukereMedKjerneregler(brukere)
            )
            assertEquals(
                mapOf(brukere[0] to false),
                authService.harInnloggetVeilederTilgangTilBrukere(listOf(brukere[0]))
            )
        }
    }

    @Test
    fun `erSystemBrukerMedSystemTilSystemTilgang er true for system med rolle access_as_application`() {
        authContextHolder.withContext(
            systemMedRoller("access_as_application")
        ) {
            assertTrue(authService.harSystemTilSystemTilgang())
        }
    }

    @Test
    fun `erSystemBrukerMedSystemTilSystemTilgang er false for system uten rolle access_as_application`() {
        authContextHolder.withContext(
            systemMedRoller("access_as_foo")
        ) {
            assertFalse(authService.harSystemTilSystemTilgang())
        }
    }

    @Test
    fun `harSystemTilSystemTilgangMedEkstraRolle er true for system med rolle access_as_application og ekstra rolle`() {
        authContextHolder.withContext(
            systemMedRoller("access_as_application", "ekstra_rolle")
        ) {
            assertTrue(authService.harSystemTilSystemTilgangMedEkstraRolle("ekstra_rolle"))
        }
    }

    @Test
    fun `harSystemTilSystemTilgangMedEkstraRolle er false for system med rolle access_as_application og uten ekstra rolle`() {
        authContextHolder.withContext(
            systemMedRoller("access_as_application")
        ) {
            assertFalse(authService.harSystemTilSystemTilgangMedEkstraRolle("ekstra_rolle"))
        }
    }

    @Test
    fun `harSystemTilSystemTilgangMedEkstraRolle er false for system uten rolle access_as_application og ekstra rolle`() {
        authContextHolder.withContext(
            systemMedRoller("ekstra_rolle")
        ) {
            assertFalse(authService.harSystemTilSystemTilgangMedEkstraRolle("ekstra_rolle"))
        }
    }

    @Test
    fun `sjekkModiaGenerellTilgang gir tilgang ved permit for Modia-policyen`() {
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())).thenReturn(ApiResult.success(Decision.Permit))

        withContext(UserRole.INTERN) { authService.sjekkModiaGenerellTilgang() }

        org.mockito.kotlin.verify(poaoTilgangClient).evaluatePolicy(org.mockito.kotlin.isA<NavAnsattTilgangTilModiaPolicyInput>())
    }

    @Test
    fun `sjekkModiaGenerellTilgang gir 403 ved deny`() {
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any())).thenReturn(ApiResult.success(Decision.Deny("", "")))

        withContext(UserRole.INTERN) {
            val feil = assertThrows(ResponseStatusException::class.java) { authService.sjekkModiaGenerellTilgang() }
            assertEquals(HttpStatus.FORBIDDEN, feil.statusCode)
        }
    }

    @Test
    fun `sjekkModiaGenerellTilgang gir 403 når poao-tilgang feiler`() {
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any()))
            .thenReturn(ApiResult.failure(NetworkApiException(RuntimeException("nede"))))

        withContext(UserRole.INTERN) {
            val feil = assertThrows(ResponseStatusException::class.java) { authService.sjekkModiaGenerellTilgang() }
            assertEquals(HttpStatus.FORBIDDEN, feil.statusCode)
        }
    }

    @Test
    fun `sjekkTilgangTilBrukerEllerBrukerOgEnhet hopper over enhetssjekk når flagg er på`() {
        whenever(defaultUnleash.isEnabled(org.mockito.kotlin.eq(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK), org.mockito.kotlin.any<UnleashContext>()))
            .thenReturn(true)
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any<NavAnsattTilgangTilEksternBrukerPolicyInput>()))
            .thenReturn(ApiResult.success(Decision.Permit))

        withContext(UserRole.INTERN) {
            val fraFnr = authService.sjekkTilgangTilBrukerEllerBrukerOgEnhet(TilgangType.SKRIVE, TestData.TEST_FNR)
            val fraAktorId = authService.sjekkTilgangTilBrukerEllerBrukerOgEnhet(TilgangType.SKRIVE, TestData.TEST_AKTOR_ID)

            assertEquals(TestData.TEST_FNR, fraFnr.fnr)
            assertEquals(TestData.TEST_AKTOR_ID, fraFnr.aktorId)
            assertEquals(TestData.TEST_FNR, fraAktorId.fnr)
            assertEquals(TestData.TEST_AKTOR_ID, fraAktorId.aktorId)
        }

        verifyNoInteractions(oppfolgingsenhetService)
        org.mockito.kotlin.verify(poaoTilgangClient, never())
            .evaluatePolicy(org.mockito.kotlin.isA<NavAnsattTilgangTilNavEnhetPolicyInput>())
    }

    @Test
    fun `sjekkTilgangTilBrukerEllerBrukerOgEnhet krever enhetstilgang når flagg er av`() {
        whenever(defaultUnleash.isEnabled(org.mockito.kotlin.eq(MODIA_KVALITETSSIKRING_OPPFOLGINGSVEDTAK), org.mockito.kotlin.any<UnleashContext>()))
            .thenReturn(false)
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any<NavAnsattTilgangTilEksternBrukerPolicyInput>()))
            .thenReturn(ApiResult.success(Decision.Permit))
        whenever(poaoTilgangClient.evaluatePolicy(org.mockito.kotlin.any<NavAnsattTilgangTilNavEnhetPolicyInput>()))
            .thenReturn(ApiResult.success(Decision.Deny("Mangler enhet", "IKKE_TILGANG")))

        withContext(UserRole.INTERN) {
            val feil = assertThrows(ResponseStatusException::class.java) {
                authService.sjekkTilgangTilBrukerEllerBrukerOgEnhet(TilgangType.SKRIVE, TestData.TEST_FNR)
            }
            assertEquals(HttpStatus.FORBIDDEN, feil.statusCode)
        }
    }

    private fun withContext(userRole: UserRole, runnable: UnsafeRunnable) {
        authContextHolder.withContext(
            createAuthContext(
                userRole,
                mapOf("sub" to TestData.TEST_VEILEDER_IDENT, "oid" to UUID.randomUUID().toString())
            ), runnable
        )
    }

    private fun systemMedRoller(vararg roller: String): AuthContext {
        return createAuthContext(
            UserRole.SYSTEM,
            mapOf(
                Pair("sub", "123"),
                Pair("roles", roller.toList())
            )
        )
    }
}
