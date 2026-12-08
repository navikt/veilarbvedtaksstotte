package no.nav.veilarbvedtaksstotte.domain.beslutteroversikt

import no.nav.common.types.identer.EnhetId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tools.jackson.databind.ObjectMapper

class EnhetMedNavnTest {
    @Test
    fun serialisererEnheterSomObjekterMedIdOgNavn() {
        val objectMapper = ObjectMapper()

        val json = objectMapper.writeValueAsString(listOf(EnhetMedNavn.of(EnhetId.of("1234"), "Nav Eksempel")))

        assertEquals("[{\"enhetId\":\"1234\",\"enhetNavn\":\"Nav Eksempel\"}]", json)
    }

    @Test
    fun dataClassHarVerdibasertLikhet() {
        assertEquals(EnhetMedNavn.of(EnhetId.of("1234"), "Nav Eksempel"), EnhetMedNavn.of(EnhetId.of("1234"), "Nav Eksempel"))
    }
}
