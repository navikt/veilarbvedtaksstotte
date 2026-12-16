package no.nav.veilarbvedtaksstotte.domain

import no.nav.common.types.identer.AktorId
import no.nav.common.types.identer.Fnr

data class TilgangInnvilgetMedBrukerdata(val fnr: Fnr, val aktorId: AktorId)