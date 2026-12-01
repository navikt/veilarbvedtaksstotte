package no.nav.veilarbvedtaksstotte.domain.beslutteroversikt

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import no.nav.common.types.identer.EnhetId

data class BeslutteroversiktEnhetsvalgResponse(
    val alleEnheter: List<EnhetMedNavn>,
    val enheterMedUtkast: List<EnhetMedNavn>,
    val valgteEnheter: List<EnhetMedNavn>,
)

data class LagreEnhetsvalgRequest(
    @param:JsonSetter(nulls = Nulls.SKIP, contentNulls = Nulls.FAIL)
    val enheter: List<EnhetId> = emptyList(),
)
