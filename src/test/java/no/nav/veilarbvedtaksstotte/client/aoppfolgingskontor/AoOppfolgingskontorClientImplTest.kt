package no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor

import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.equalToJson
import com.github.tomakehurst.wiremock.client.WireMock.givenThat
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo
import com.github.tomakehurst.wiremock.junit5.WireMockTest
import no.nav.common.types.identer.EnhetId
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.EnhetMedNavn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders

@WireMockTest
class AoOppfolgingskontorClientImplTest {

    companion object {
        private lateinit var client: AoOppfolgingskontorClientImpl

        @BeforeAll
        @JvmStatic
        fun setup(wireMockRuntimeInfo: WireMockRuntimeInfo) {
            val apiUrl = "http://localhost:" + wireMockRuntimeInfo.httpPort
            client = AoOppfolgingskontorClientImpl(apiUrl, { "SYSTEM_TOKEN" })
        }
    }

    @Test
    fun `hentAlleOppfolgingsenheter sender graphql-query og parser kontorer`() {
        givenThat(
            post(urlEqualTo("/graphql"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer SYSTEM_TOKEN"))
                .withRequestBody(equalToJson("""{"query":"query { alleKontor(ident: \"\") { kontorId kontorNavn } }"}"""))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withBody(
                            """
                            {
                              "data": {
                                "alleKontor": [
                                  { "kontorId": "0101", "kontorNavn": "Nav Halden" },
                                  { "kontorId": "0220", "kontorNavn": "Nav Asker" }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                )
        )

        val enheter = client.hentAlleOppfolgingsenheter()

        assertEquals(
            listOf(
                EnhetMedNavn(EnhetId.of("0101"), "Nav Halden"),
                EnhetMedNavn(EnhetId.of("0220"), "Nav Asker"),
            ),
            enheter
        )
    }

    @Test
    fun `hentAlleOppfolgingsenheter kaster feil ved graphql errors`() {
        givenThat(
            post(urlEqualTo("/graphql"))
                .withHeader(HttpHeaders.AUTHORIZATION, equalTo("Bearer SYSTEM_TOKEN"))
                .withRequestBody(equalToJson("""{"query":"query { alleKontor(ident: \"\") { kontorId kontorNavn } }"}"""))
                .willReturn(
                    aResponse()
                        .withStatus(200)
                        .withBody(
                            """
                            {
                              "errors": [
                                { "message": "Validation error" }
                              ],
                              "data": null
                            }
                            """.trimIndent()
                        )
                )
        )

        assertThrows(IllegalStateException::class.java) {
            client.hentAlleOppfolgingsenheter()
        }
    }
}
