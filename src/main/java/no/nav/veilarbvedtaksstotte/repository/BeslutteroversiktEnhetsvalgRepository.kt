package no.nav.veilarbvedtaksstotte.repository

import no.nav.common.types.identer.EnhetId
import no.nav.common.types.identer.NavIdent
import no.nav.veilarbvedtaksstotte.utils.DbUtils
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Repository
import java.sql.ResultSet

@Repository
class BeslutteroversiktEnhetsvalgRepository(private val jdbcTemplate: JdbcTemplate) {

    fun hentEnhetsvalg(veilederIdent: NavIdent): List<EnhetId>? {
        val sql = "SELECT $ENHETER FROM $BESLUTTEROVERSIKT_ENHET_VALG_TABLE WHERE $VEILEDER_IDENT = ?"
        return jdbcTemplate.query(
            sql,
            { rs: ResultSet, _: Int ->
                (rs.getArray(ENHETER).array as Array<*>).map { EnhetId.of(it as String) }
            },
            veilederIdent.get()
        ).firstOrNull()
    }

    fun lagreEnhetsvalg(veilederIdent: NavIdent, enheter: List<EnhetId>) {
        val sql = """
            INSERT INTO $BESLUTTEROVERSIKT_ENHET_VALG_TABLE ($VEILEDER_IDENT, $ENHETER, $RAD_OPPRETTET, $RAD_SIST_ENDRET)
            VALUES (?, ?::text[], CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT ($VEILEDER_IDENT) DO UPDATE
            SET $ENHETER = EXCLUDED.$ENHETER,
                $RAD_SIST_ENDRET = CURRENT_TIMESTAMP
        """.trimIndent()
        jdbcTemplate.update(
            sql,
            veilederIdent.get(),
            DbUtils.toPostgresArray(enheter.map { it.get() })
        )
    }

    companion object {
        const val BESLUTTEROVERSIKT_ENHET_VALG_TABLE = "beslutteroversikt_enhet_valg"
        private const val VEILEDER_IDENT = "veileder_ident"
        private const val ENHETER = "enheter"
        private const val RAD_OPPRETTET = "rad_opprettet"
        private const val RAD_SIST_ENDRET = "rad_sist_endret"
    }
}
