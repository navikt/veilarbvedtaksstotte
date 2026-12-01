package no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor

import no.nav.veilarbvedtaksstotte.domain.beslutteroversikt.EnhetMedNavn

interface AoOppfolgingskontorClient {
    fun hentAlleOppfolgingsenheter(): List<EnhetMedNavn>
}
