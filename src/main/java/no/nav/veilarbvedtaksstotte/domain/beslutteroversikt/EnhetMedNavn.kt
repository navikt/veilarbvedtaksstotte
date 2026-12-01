package no.nav.veilarbvedtaksstotte.domain.beslutteroversikt

import no.nav.common.types.identer.EnhetId

data class EnhetMedNavn(
    val enhetId: EnhetId,
    val enhetNavn: String,
)
