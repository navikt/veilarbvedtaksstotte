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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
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
        stubAlleKontor("""{ "data": { "alleKontor": [ { "kontorId": "0101" } ] } }""")

        assertEquals(listOf(EnhetId.of("0101")), client.hentAlleOppfolgingsenheter())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            """{ "errors": [ { "message": "Validation error" } ], "data": null }""",
            """{ "data": null }""",
            """{ "data": { "alleKontor": [ { "kontorNavn": "Mangler id" } ] } }""",
            """{ "data": { "alleKontor": [ { "kontorId": " " } ] } }""",
        ]
    )
    fun `hentAlleOppfolgingsenheter kaster feil ved ugyldig svar`(responsBody: String) {
        stubAlleKontor(responsBody)

        assertThrows(AoOppfolgingskontorFeil::class.java) { client.hentAlleOppfolgingsenheter() }
    }

    @Test
    fun `hentAlleOppfolgingsenheter cacher gyldig liste men ikke tom liste`(wireMockRuntimeInfo: WireMockRuntimeInfo) {
        stubAlleKontor("""{ "data": { "alleKontor": [] } }""")

        ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CacheAutoConfiguration::class.java))
            .withUserConfiguration(CacheConfig::class.java)
            .withBean(AoOppfolgingskontorClient::class.java, {
                AoOppfolgingskontorClientImpl("http://localhost:" + wireMockRuntimeInfo.httpPort, { "SYSTEM_TOKEN" })
            })
            .run { context ->
                val cachetKlient = context.getBean(AoOppfolgingskontorClient::class.java)

                cachetKlient.hentAlleOppfolgingsenheter()
                cachetKlient.hentAlleOppfolgingsenheter()
                verify(exactly(2), postRequestedFor(urlEqualTo("/graphql")))

                stubAlleKontor("""{ "data": { "alleKontor": [ { "kontorId": "0101" } ] } }""")
                cachetKlient.hentAlleOppfolgingsenheter()
                cachetKlient.hentAlleOppfolgingsenheter()
                verify(exactly(3), postRequestedFor(urlEqualTo("/graphql")))
            }
    }

    private fun stubAlleKontor(responsBody: String) {
        givenThat(
            post(urlEqualTo("/graphql"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer SYSTEM_TOKEN"))
                .withRequestBody(equalToJson("""{"query":"query { alleKontor { kontorId } }"}"""))
                .willReturn(aResponse().withStatus(200).withBody(responsBody))
        )
    }
}
