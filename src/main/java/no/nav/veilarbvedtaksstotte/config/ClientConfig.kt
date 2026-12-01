package no.nav.veilarbvedtaksstotte.config

import io.getunleash.DefaultUnleash
import io.getunleash.UnleashContext
import io.getunleash.util.UnleashConfig
import no.nav.common.auth.context.AuthContextHolder
import no.nav.common.client.aktoroppslag.AktorOppslagClient
import no.nav.common.client.aktoroppslag.CachedAktorOppslagClient
import no.nav.common.client.aktoroppslag.PdlAktorOppslagClient
import no.nav.common.client.pdl.PdlClientImpl
import no.nav.common.job.leader_election.LeaderElectionClient
import no.nav.common.job.leader_election.LeaderElectionHttpClient
import no.nav.common.token_client.client.AzureAdMachineToMachineTokenClient
import no.nav.common.token_client.client.AzureAdOnBehalfOfTokenClient
import no.nav.common.utils.AuthUtils
import no.nav.common.utils.EnvironmentUtils
import no.nav.poao_tilgang.client.PoaoTilgangCachedClient
import no.nav.poao_tilgang.client.PoaoTilgangClient
import no.nav.poao_tilgang.client.PoaoTilgangHttpClient
import no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor.AoOppfolgingskontorClient
import no.nav.veilarbvedtaksstotte.client.aoppfolgingskontor.AoOppfolgingskontorClientImpl
import no.nav.veilarbvedtaksstotte.client.arbeidssoekerregisteret.ArbeidssoekerregisteretApiOppslagV2Client
import no.nav.veilarbvedtaksstotte.client.arbeidssoekerregisteret.ArbeidssoekerregisteretApiOppslagV2ClientImpl
import no.nav.veilarbvedtaksstotte.client.arbeidssoekerregisteret.EgenvurderingDialogTjenesteClient
import no.nav.veilarbvedtaksstotte.client.arbeidssoekerregisteret.EgenvurderingDialogTjenesteClientImpl
import no.nav.veilarbvedtaksstotte.client.arena.VeilarbarenaClient
import no.nav.veilarbvedtaksstotte.client.arena.VeilarbarenaClientImpl
import no.nav.veilarbvedtaksstotte.client.dokarkiv.DokarkivClient
import no.nav.veilarbvedtaksstotte.client.dokarkiv.DokarkivClientImpl
import no.nav.veilarbvedtaksstotte.client.dokarkiv.SafClient
import no.nav.veilarbvedtaksstotte.client.dokarkiv.SafClientImpl
import no.nav.veilarbvedtaksstotte.client.dokdistfordeling.DokdistribusjonClient
import no.nav.veilarbvedtaksstotte.client.dokdistfordeling.DokdistribusjonClientImpl
import no.nav.veilarbvedtaksstotte.client.dokdistkanal.DokdistkanalClient
import no.nav.veilarbvedtaksstotte.client.dokdistkanal.DokdistkanalClientImpl
import no.nav.veilarbvedtaksstotte.client.norg2.Norg2Client
import no.nav.veilarbvedtaksstotte.client.norg2.Norg2ClientImpl
import no.nav.veilarbvedtaksstotte.client.pdf.PdfClient
import no.nav.veilarbvedtaksstotte.client.pdf.PdfClientImpl
import no.nav.veilarbvedtaksstotte.client.person.BehandlingsNummer
import no.nav.veilarbvedtaksstotte.client.person.VeilarbpersonClient
import no.nav.veilarbvedtaksstotte.client.person.VeilarbpersonClientImpl
import no.nav.veilarbvedtaksstotte.client.regoppslag.RegoppslagClient
import no.nav.veilarbvedtaksstotte.client.regoppslag.RegoppslagClientImpl
import no.nav.veilarbvedtaksstotte.client.tilgangsmaskin.TilgangsmaskinClient
import no.nav.veilarbvedtaksstotte.client.tilgangsmaskin.TilgangsmaskinClientImpl
import no.nav.veilarbvedtaksstotte.client.tilgangsmaskin.TilgangsmaskinDevClientImpl
import no.nav.veilarbvedtaksstotte.client.veilarboppfolging.VeilarboppfolgingClient
import no.nav.veilarbvedtaksstotte.client.veilarboppfolging.VeilarboppfolgingClientImpl
import no.nav.veilarbvedtaksstotte.client.veilarbportefolje.VeilarbportefoljeClient
import no.nav.veilarbvedtaksstotte.client.veilarbportefolje.VeilarbportefoljeClientImpl
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.VeilarbveilederClient
import no.nav.veilarbvedtaksstotte.client.veilederogenhet.VeilarbveilederClientImpl
import no.nav.veilarbvedtaksstotte.klagebehandling.client.KabalClient
import no.nav.veilarbvedtaksstotte.klagebehandling.client.KabalClientImpl
import no.nav.veilarbvedtaksstotte.service.AuthService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class ClientConfig {

    @Bean
    fun arenaClient(
        properties: EnvironmentProperties, machineTokenClient: AzureAdMachineToMachineTokenClient
    ): VeilarbarenaClient {
        return VeilarbarenaClientImpl(
            properties.veilarbarenaUrl,
        ) { machineTokenClient.createMachineToMachineToken(properties.veilarbarenaScope) }
    }

    @Bean
    fun pdfClient(properties: EnvironmentProperties): PdfClient {
        return PdfClientImpl(properties.oboPdfgenUrl)
    }

    @Bean
    fun ArbeidssoekerregisteretApiOppslagV2Client(
        properties: EnvironmentProperties,
        aadOboTokenClient: AzureAdOnBehalfOfTokenClient,
        authContextHolder: AuthContextHolder
    ): ArbeidssoekerregisteretApiOppslagV2Client {
        return ArbeidssoekerregisteretApiOppslagV2ClientImpl(
            properties.arbeidssokerregisteretOppslagApiV2Url
        ) {
            AuthUtils.bearerToken(
                aadOboTokenClient.exchangeOnBehalfOfToken(
                    properties.arbeidssokerregisteretOppslagApiV2Scope,
                    authContextHolder.requireIdTokenString()
                )
            )
        }
    }

    @Bean
    fun EgenvurderingDialogTjenesteClient(
        properties: EnvironmentProperties,
        machineTokenClient: AzureAdMachineToMachineTokenClient
    ): EgenvurderingDialogTjenesteClient {
        return EgenvurderingDialogTjenesteClientImpl(
            properties.egenvurderingDialogTjenesteUrl,
        ) { machineTokenClient.createMachineToMachineToken(properties.egenvurderingDialogTjenesteScope) }
    }

    @Bean
    fun oppfolgingClient(
        properties: EnvironmentProperties, machineTokenClient: AzureAdMachineToMachineTokenClient
    ): VeilarboppfolgingClient {
        return VeilarboppfolgingClientImpl(
            properties.veilarboppfolgingUrl,
        ) { machineTokenClient.createMachineToMachineToken(properties.veilarboppfolgingScope) }
    }

    @Bean
    fun personClient(
        properties: EnvironmentProperties,
        aadOboTokenClient: AzureAdOnBehalfOfTokenClient,
        authContextHolder: AuthContextHolder,
        machineTokenClient: AzureAdMachineToMachineTokenClient
    ): VeilarbpersonClient {
        return VeilarbpersonClientImpl(
            properties.veilarbpersonUrl,
            {
                AuthUtils.bearerToken(
                    aadOboTokenClient.exchangeOnBehalfOfToken(
                        properties.veilarbpersonScope,
                        authContextHolder.requireIdTokenString()
                    )
                )
            }
        ) { machineTokenClient.createMachineToMachineToken(properties.veilarbpersonScope) }
    }

    @Bean
    fun safClient(
        properties: EnvironmentProperties,
        machineTokenClient: AzureAdMachineToMachineTokenClient,
        onBehalfOfTokenClient: AzureAdOnBehalfOfTokenClient,
        authContextHolder: AuthContextHolder,
        authService: AuthService
    ): SafClient {
        return SafClientImpl(
            properties.safUrl,
            { machineTokenClient.createMachineToMachineToken(properties.safScope) },
            {
                onBehalfOfTokenClient.exchangeOnBehalfOfToken(
                    properties.safScope,
                    authContextHolder.requireIdTokenString()
                )
            },
            authService
        )
    }

    @Bean
    fun veilederOgEnhetClient(
        properties: EnvironmentProperties,
        authContextHolder: AuthContextHolder,
        aadOboTokenClient: AzureAdOnBehalfOfTokenClient,
        machineTokenClient: AzureAdMachineToMachineTokenClient
    ): VeilarbveilederClient {
        return VeilarbveilederClientImpl(
            properties.veilarbveilederUrl,
            authContextHolder,
            {
                AuthUtils.bearerToken(
                    aadOboTokenClient.exchangeOnBehalfOfToken(
                        properties.veilarbveilederScope,
                        authContextHolder.requireIdTokenString()
                    )
                )
            }
        ) { machineTokenClient.createMachineToMachineToken(properties.veilarbveilederScope) }
    }

    @Bean
    fun dokarkivClient(
        properties: EnvironmentProperties, machineTokenClient: AzureAdMachineToMachineTokenClient
    ): DokarkivClient {
        return DokarkivClientImpl(
            properties.dokarkivUrl,
        ) { machineTokenClient.createMachineToMachineToken(properties.dokarkivScope) }
    }

    @Bean
    fun dokdistkanalClient(
        properties: EnvironmentProperties, machineTokenClient: AzureAdMachineToMachineTokenClient
    ): DokdistkanalClient {
        return DokdistkanalClientImpl(
            properties.dokdistkanalUrl,
        ) { machineTokenClient.createMachineToMachineToken(properties.dokdistkanalScope) }
    }

    @Bean
    fun regoppslagClient(
        properties: EnvironmentProperties, machineTokenClient: AzureAdMachineToMachineTokenClient
    ): RegoppslagClient {
        return RegoppslagClientImpl(properties.regoppslagUrl) {
            machineTokenClient.createMachineToMachineToken(
                properties.regoppslagScope
            )
        }
    }

    @Bean
    fun dokDistribusjonClient(
        properties: EnvironmentProperties, machineTokenClient: AzureAdMachineToMachineTokenClient
    ): DokdistribusjonClient {
        return DokdistribusjonClientImpl(properties.dokdistfordelingUrl) {
            machineTokenClient.createMachineToMachineToken(
                properties.dokdistfordelingScope
            )
        }
    }

    @Bean
    fun aktorOppslagClient(
        properties: EnvironmentProperties, tokenClient: AzureAdMachineToMachineTokenClient
    ): AktorOppslagClient {
        val pdlClient = PdlClientImpl(
            properties.pdlUrl,
            { tokenClient.createMachineToMachineToken(properties.pdlScope) },
            BehandlingsNummer.VEDTAKSTOTTE.value
        )
        return CachedAktorOppslagClient(PdlAktorOppslagClient(pdlClient))
    }

    @Bean
    fun unleashClient(properties: EnvironmentProperties): DefaultUnleash = DefaultUnleash(
        UnleashConfig.builder()
            .appName(properties.naisAppName)
            .instanceId(properties.naisPodName)
            .unleashAPI(properties.unleashUrl)
            .apiKey(properties.unleashApiToken)
            .unleashContextProvider {
                UnleashContext.builder()
                    .environment(if (isProduction) "production" else "development")
                    .build()
            }
            .build()
    )

//    @Bean
//    fun influxMetricsClient(): MetricsClient {
//        return InfluxClient()
//    }

    @Bean
    fun leaderElectionClient(): LeaderElectionClient {
        return LeaderElectionHttpClient()
    }

    @Bean
    fun norg2Client(properties: EnvironmentProperties): Norg2Client {
        return Norg2ClientImpl(properties.norg2Url)
    }

    @Bean
    fun poaoTilgangClient(
        properties: EnvironmentProperties, tokenClient: AzureAdMachineToMachineTokenClient
    ): PoaoTilgangClient {
        return PoaoTilgangCachedClient(
            PoaoTilgangHttpClient(
                properties.poaoTilgangUrl,
                { tokenClient.createMachineToMachineToken(properties.poaoTilgangScope) })
        )
    }

    @Bean
    fun kabalKlageClient(
        properties: EnvironmentProperties, tokenClient: AzureAdMachineToMachineTokenClient
    ): KabalClient {
        return KabalClientImpl(
            properties.kabalUrl,
            { tokenClient.createMachineToMachineToken(properties.kabalScope) }
        )
    }

    @Bean
    fun veilarbportefoljeClient(
        properties: EnvironmentProperties, tokenClient: AzureAdMachineToMachineTokenClient
    ): VeilarbportefoljeClient {
        return VeilarbportefoljeClientImpl(
            properties.veilarbportefoljeUrl,
            { tokenClient.createMachineToMachineToken(properties.veilarbportefoljeScope) }
        )
    }

    @Bean
    fun tilgangsmaskinClient(
        properties: EnvironmentProperties,
        tokenClient: AzureAdOnBehalfOfTokenClient,
        authContextHolder: AuthContextHolder,
    ): TilgangsmaskinClient {
        return if (isProduction) {
            TilgangsmaskinClientImpl(properties.tilgangsmaskinUrl) {
                tokenClient.exchangeOnBehalfOfToken(
                    properties.tilgangsmaskinTokenScope,
                    authContextHolder.requireIdTokenString()
                )
            }
        } else {
            TilgangsmaskinDevClientImpl(properties.tilgangsmaskinUrl)
        }
    }

    @Bean
    fun aoOppfolgingskontorClient(
        properties: EnvironmentProperties,
        tokenClient: AzureAdMachineToMachineTokenClient,
    ): AoOppfolgingskontorClient {
        return AoOppfolgingskontorClientImpl(
            properties.aoOppfolgingskontorUrl,
            { tokenClient.createMachineToMachineToken(properties.aoOppfolgingskontorScope) }
        )
    }

    companion object {
        private val isProduction: Boolean
            get() = EnvironmentUtils.isProduction().orElse(false) ?: false
    }
}
