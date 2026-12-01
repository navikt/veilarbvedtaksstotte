package no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor

import no.nav.common.json.JsonUtils
import no.nav.common.rest.client.RestClient
import no.nav.common.rest.client.RestUtils
import no.nav.common.types.identer.EnhetId
import no.nav.common.utils.AuthUtils.bearerToken
import no.nav.common.utils.UrlUtils.joinPaths
import no.nav.veilarbvedtaksstotte.config.CacheConfig
import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.EnhetMedNavn
import okhttp3.OkHttpClient
import okhttp3.Request
import org.springframework.cache.annotation.Cacheable
import org.springframework.http.HttpHeaders
import java.util.function.Supplier

open class AoOppfolgingskontorClientImpl(
    private val aoOppfolgingskontorUrl: String,
    private val tokenSupplier: Supplier<String>,
    private val client: OkHttpClient = RestClient.baseClient(),
) : AoOppfolgingskontorClient {

    @Cacheable(CacheConfig.ALLE_OPPFOLGINGSENHETER_CACHE_NAME)
    override fun hentAlleOppfolgingsenheter(): List<EnhetMedNavn> {
        val body = mapOf("query" to ALLE_KONTOR_QUERY)

        val request = Request.Builder()
            .url(joinPaths(aoOppfolgingskontorUrl, "/graphql"))
            .header(HttpHeaders.AUTHORIZATION, bearerToken(tokenSupplier.get()))
            .header(HttpHeaders.CONTENT_TYPE, "application/json")
            .post(RestUtils.toJsonRequestBody(body))
            .build()

        client.newCall(request).execute().use { response ->
            RestUtils.throwIfNotSuccessful(response)

            val responseJson = RestUtils.getBodyStr(response)
                .orElseThrow { IllegalStateException("Tom respons fra ao-oppfolgingskontor") }

            val parsed = JsonUtils.fromJson(responseJson, GraphqlAlleKontorResponse::class.java)
            if (!parsed?.errors.isNullOrEmpty()) {
                val feilmelding = parsed.errors.joinToString("; ") { it.message ?: "Ukjent GraphQL-feil" }
                throw IllegalStateException("GraphQL-feil fra ao-oppfolgingskontor: $feilmelding")
            }
            val kontorer = parsed?.data?.alleKontor
                ?: throw IllegalStateException("Mangler data.alleKontor i respons fra ao-oppfolgingskontor")

            return kontorer.map { EnhetMedNavn(enhetId = EnhetId.of(it.kontorId), enhetNavn = it.kontorNavn) }
        }
    }

    data class GraphqlAlleKontorResponse(
        val data: GraphqlAlleKontorData? = null,
        val errors: List<GraphqlError>? = null,
    )

    data class GraphqlError(
        val message: String? = null,
    )

    data class GraphqlAlleKontorData(
        val alleKontor: List<KontorDto>? = null,
    )

    data class KontorDto(
        val kontorId: String = "",
        val kontorNavn: String = "",
    )

    companion object {
        private const val ALLE_KONTOR_QUERY = "query { alleKontor(ident: \"\") { kontorId kontorNavn } }"
    }
}
