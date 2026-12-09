package no.nav.veilarbvedtaksstotte.config;

import no.nav.veilarbvedtaksstotte.klagebehandling.repository.KlagebehandlingRepository;
import no.nav.veilarbvedtaksstotte.repository.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration
@Import({
        BeslutteroversiktRepository.class,
        BeslutteroversiktEnhetsvalgRepository.class,
        KilderRepository.class,
        MeldingRepository.class,
        OyeblikksbildeRepository.class,
        VedtaksstotteRepository.class,
        ArenaVedtakRepository.class,
        SakStatistikkRepository.class,
        SisteOppfolgingPeriodeRepository.class,
        RetryVedtakdistribusjonRepository.class,
        KlagebehandlingRepository.class,
        TestvedtakRepository.class
})
public class RepositoryTestConfig {}
