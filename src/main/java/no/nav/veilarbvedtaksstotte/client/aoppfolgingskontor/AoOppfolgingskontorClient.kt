package no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor

import no.nav.common.types.identer.EnhetId

interface AoOppfolgingskontorClient {
    fun hentAlleOppfolgingsenheter(): List<EnhetId>
}
