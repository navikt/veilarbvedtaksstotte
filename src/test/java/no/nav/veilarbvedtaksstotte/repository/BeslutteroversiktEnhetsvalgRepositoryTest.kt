package no.nav.veilarbvedtaksstotte.repository

import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.NavIdent
import no.nav.veilarbvedtaksstotte.utils.DatabaseTest
import no.nav.veilarbvedtaksstotte.utils.DbTestUtils
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.sql.Timestamp

class BeslutteroversiktEnhetsvalgRepositoryTest : DatabaseTest() {

    companion object {
        private lateinit var repository: BeslutteroversiktEnhetsvalgRepository

        @BeforeAll
        @JvmStatic
        fun setup() {
            repository = BeslutteroversiktEnhetsvalgRepository(jdbcTemplate)
        }

        @AfterAll
        @JvmStatic
        fun cleanup() {
            DbTestUtils.cleanupDb(jdbcTemplate)
        }
    }

    @Test
    fun `hentEnhetsvalg returnerer null naar veilederen ikke har lagret valg`() {
        assertNull(repository.hentEnhetsvalg(NavIdent.of("Z123456")))
    }

    @Test
    fun `lagreEnhetsvalg lagrer nye valg inkludert tom liste`() {
        val veilederMedValg = NavIdent.of("Z123457")
        val veilederMedTomListe = NavIdent.of("Z123458")
        val enheter = listOf(EnhetId.of("0101"), EnhetId.of("0202"))

        repository.lagreEnhetsvalg(veilederMedValg, enheter)
        repository.lagreEnhetsvalg(veilederMedTomListe, emptyList())

        assertEquals(enheter, repository.hentEnhetsvalg(veilederMedValg))
        assertEquals(emptyList<EnhetId>(), repository.hentEnhetsvalg(veilederMedTomListe))
    }

    @Test
    fun `lagreEnhetsvalg oppdaterer valg uten aa endre opprettet tidspunkt eller andre veiledere`() {
        val veileder = NavIdent.of("Z123459")
        val annenVeileder = NavIdent.of("Z123460")
        val opprinneligeEnheter = listOf(EnhetId.of("0101"))
        val nyeEnheter = listOf(EnhetId.of("0202"), EnhetId.of("0303"))
        val annenVeiledersEnheter = listOf(EnhetId.of("0404"))

        repository.lagreEnhetsvalg(veileder, opprinneligeEnheter)
        repository.lagreEnhetsvalg(annenVeileder, annenVeiledersEnheter)

        val opprinneligOpprettet = Timestamp.valueOf("2001-01-01 00:00:00")
        val opprinneligEndret = Timestamp.valueOf("2000-01-01 00:00:00")
        jdbcTemplate.update(
            "UPDATE ${BeslutteroversiktEnhetsvalgRepository.BESLUTTEROVERSIKT_ENHET_VALG_TABLE} " +
                "SET rad_opprettet = ?, rad_sist_endret = ? WHERE veileder_ident = ?",
            opprinneligOpprettet,
            opprinneligEndret,
            veileder.get()
        )

        repository.lagreEnhetsvalg(veileder, nyeEnheter)

        val tidsstempler = jdbcTemplate.queryForMap(
            "SELECT rad_opprettet, rad_sist_endret FROM ${BeslutteroversiktEnhetsvalgRepository.BESLUTTEROVERSIKT_ENHET_VALG_TABLE} WHERE veileder_ident = ?",
            veileder.get()
        )
        assertEquals(opprinneligOpprettet, tidsstempler["rad_opprettet"])
        assertEquals(true, (tidsstempler["rad_sist_endret"] as Timestamp).after(opprinneligEndret))
        assertEquals(nyeEnheter, repository.hentEnhetsvalg(veileder))
        assertEquals(annenVeiledersEnheter, repository.hentEnhetsvalg(annenVeileder))
    }
}
