package no.nav.veilarbvedtaksstotte.domain.beslutteroversikt

import com.fasterxml.jackson.annotation.JsonProperty
import no.nav.common.types.identer.EnhetId

data class EnhetMedNavn(
    val enhetId: EnhetId,
    // Kotlin legger et hash-suffiks på gettere for value class-felt (getEnhetNavn-qJ5jusk).
    // Navnet settes eksplisitt så JSON-feltet heter enhetNavn også uten Jacksons Kotlin-modul.
    @get:JsonProperty("enhetNavn")
    val enhetNavn: Enhetsnavn,
) {
    companion object {
        // Java kan ikke kalle konstruktører med value class-parametre.
        // @JvmExposeBoxed kan eksponere en Java-vennlig konstruktør, men er fortsatt @ExperimentalStdlibApi i Kotlin 2.4.
        @JvmStatic
        fun of(enhetId: EnhetId, enhetNavn: String) = EnhetMedNavn(enhetId, Enhetsnavn(enhetNavn))
    }
}

@JvmInline
value class Enhetsnavn(val verdi: String) {
    init {
        require(verdi.isNotBlank()) { "Enhetsnavn kan ikke være tomt" }
    }
}
