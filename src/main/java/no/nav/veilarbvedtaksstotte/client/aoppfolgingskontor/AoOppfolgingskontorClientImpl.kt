package no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor

import no.nav.common.json.JsonUtils
import no.nav.common.rest.client.RestClient
import no.nav.common.rest.client.RestUtils
import no.nav.common.types.identer.EnhetId
import no.nav.common.utils.AuthUtils.bearerToken
import no.nav.common.utils.UrlUtils.joinPaths
import no.nav.veilarbvedtaksstotte.config.CacheConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.springframework.cache.annotation.Cacheable
import org.springframework.http.HttpHeaders
import java.util.function.Supplier

class AoOppfolgingskontorFeil(melding: String, cause: Throwable? = null) : RuntimeException(melding, cause)

open class AoOppfolgingskontorClientImpl(
    private val aoOppfolgingskontorUrl: String,
    private val tokenSupplier: Supplier<String>,
    private val client: OkHttpClient = RestClient.baseClient(),
) : AoOppfolgingskontorClient {

    // Tom liste caches ikke, slik at et tomt svar ikke blokkerer lagring av enhetsvalg i hele TTL-en.
    @Cacheable(CacheConfig.ALLE_OPPFOLGINGSENHETER_CACHE_NAME, unless = "#result.isEmpty()")
    override fun hentAlleOppfolgingsenheter(): List<EnhetId> {
        val request = Request.Builder()
            .url(joinPaths(aoOppfolgingskontorUrl, "/graphql"))
            .header(HttpHeaders.AUTHORIZATION, bearerToken(tokenSupplier.get()))
            .header(HttpHeaders.CONTENT_TYPE, "application/json")
            .post(RestUtils.toJsonRequestBody(mapOf("query" to ALLE_KONTOR_QUERY)))
            .build()

        client.newCall(request).execute().use { response ->
            RestUtils.throwIfNotSuccessful(response)
            val responsJson = RestUtils.getBodyStr(response)
                .orElseThrow { AoOppfolgingskontorFeil("Tom respons fra ao-oppfolgingskontor") }
            return tolkAlleKontorRespons(responsJson)
        }
    }

    companion object {
        private const val ALLE_KONTOR_QUERY = "query { alleKontor { kontorId } }"

        // Eneste overgang fra rått GraphQL-svar til domenetyper. Alt som ikke kan bli en gyldig
        // EnhetId, gir AoOppfolgingskontorFeil i stedet for en ufullstendig liste.
        internal fun tolkAlleKontorRespons(json: String): List<EnhetId> {
            val respons = try {
                JsonUtils.fromJson(json, AlleKontorRespons::class.java)
            } catch (e: RuntimeException) {
                throw AoOppfolgingskontorFeil("Kunne ikke tolke svar fra ao-oppfolgingskontor", e)
            } ?: throw AoOppfolgingskontorFeil("Tomt svar fra ao-oppfolgingskontor")

            return respons.tilEnheter()
        }
    }
}

// Speiler GraphQL-svaret. Bare data og errors kan mangle, i tråd med GraphQL-spesifikasjonen.
private data class AlleKontorRespons(
    val data: AlleKontorData? = null,
    val errors: List<GraphqlFeil> = emptyList(),
) {
    fun tilEnheter(): List<EnhetId> = when {
        errors.isNotEmpty() ->
            throw AoOppfolgingskontorFeil("GraphQL-feil fra ao-oppfolgingskontor: ${errors.joinToString("; ") { it.message }}")
        data == null ->
            throw AoOppfolgingskontorFeil("Svar fra ao-oppfolgingskontor mangler data")
        else ->
            data.alleKontor.map { it.tilEnhetId() }
    }
}

private data class AlleKontorData(val alleKontor: List<Kontor>)

private data class Kontor(val kontorId: String) {
    fun tilEnhetId(): EnhetId {
        if (kontorId.isBlank()) {
            throw AoOppfolgingskontorFeil("Svar fra ao-oppfolgingskontor inneholder kontor uten kontorId")
        }
        return EnhetId.of(kontorId)
    }
}

private data class GraphqlFeil(val message: String)
