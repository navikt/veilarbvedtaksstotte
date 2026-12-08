package no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.exactly
import com.github.tomakehurst.wiremock.client.WireMock.givenThat
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.verify
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo
import com.github.tomakehurst.wiremock.junit5.WireMockTest
import no.nav.common.types.identer.EnhetId
import no.nav.veilarbvedtaksstotte.config.CacheConfig
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.EnhetMedNavn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.concurrent.ConcurrentMapCache
import org.springframework.cache.support.SimpleCacheManager
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.http.HttpHeaders

@WireMockTest
class AoOppfolgingskontorClientImplTest {

    companion object {
        private lateinit var client: AoOppfolgingskontorClientImpl

        @BeforeAll
        @JvmStatic
        fun setup(wireMockRuntimeInfo: WireMockRuntimeInfo) {
            client = AoOppfolgingskontorClientImpl("http://localhost:" + wireMockRuntimeInfo.httpPort, { "SYSTEM_TOKEN" })
        }
    }

    @Test
    fun `hentAlleOppfolgingsenheter sender graphql-query og tolker kontorer`() {
        stubAlleKontor("""{ "data": { "alleKontor": [ { "kontorId": "0101", "kontorNavn": "Nav Halden" } ] } }""")

        assertEquals(listOf(EnhetMedNavn.of(EnhetId.of("0101"), "Nav Halden")), client.hentAlleOppfolgingsenheter())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{ "errors": [ { "message": "Validation error" } ], "data": null }""",
            """{ "data": null }""",
            """{ "data": { "alleKontor": [ { "kontorNavn": "Mangler id" } ] } }""",
            """{ "data": { "alleKontor": [ { "kontorId": " ", "kontorNavn": "Blank id" } ] } }""",
        ]
    )
    fun `hentAlleOppfolgingsenheter kaster feil ved ugyldig svar`(responsBody: String) {
        stubAlleKontor(responsBody)

        assertThrows(AoOppfolgingskontorFeil::class.java) { client.hentAlleOppfolgingsenheter() }
    }

    @Test
    fun `hentAlleOppfolgingsenheter caches ikke tom liste`(wireMockRuntimeInfo: WireMockRuntimeInfo) {
        stubAlleKontor("""{ "data": { "alleKontor": [] } }""")

        AnnotationConfigApplicationContext().use { context ->
            context.beanFactory.registerSingleton("aoOppfolgingskontorUrl", "http://localhost:" + wireMockRuntimeInfo.httpPort)
            context.register(CachetKlientTestConfig::class.java)
            context.refresh()
            val cachetKlient = context.getBean(AoOppfolgingskontorClient::class.java)

            cachetKlient.hentAlleOppfolgingsenheter()
            cachetKlient.hentAlleOppfolgingsenheter()
        }

        verify(exactly(2), postRequestedFor(urlEqualTo("/graphql")))
    }

    private fun stubAlleKontor(responsBody: String) {
        givenThat(
            post(urlEqualTo("/graphql"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer SYSTEM_TOKEN"))
                .withRequestBody(equalToJson("""{"query":"query { alleKontor(ident: null) { kontorId kontorNavn } }"}"""))
                .willReturn(aResponse().withStatus(200).withBody(responsBody))
        )
    }
}

// Bevisst uten @Configuration, slik at klassen ikke plukkes opp av komponentskanning i andre Spring-tester.
@EnableCaching
class CachetKlientTestConfig {

    @Bean
    fun cacheManager(): CacheManager = SimpleCacheManager().apply {
        setCaches(listOf(ConcurrentMapCache(CacheConfig.ALLE_OPPFOLGINGSENHETER_CACHE_NAME)))
    }

    @Bean
    fun aoOppfolgingskontorClient(aoOppfolgingskontorUrl: String): AoOppfolgingskontorClient =
        AoOppfolgingskontorClientImpl(aoOppfolgingskontorUrl, { "SYSTEM_TOKEN" })
}
