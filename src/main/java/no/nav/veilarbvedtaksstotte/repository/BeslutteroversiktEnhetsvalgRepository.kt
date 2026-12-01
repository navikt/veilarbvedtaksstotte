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
        val sql = "SELECT enheter FROM $BESLUTTEROVERSIKT_ENHET_VALG_TABLE WHERE veileder_ident = ?"
        return jdbcTemplate.query(
            sql,
            { rs: ResultSet, _: Int ->
                (rs.getArray("enheter").array as Array<*>).map { EnhetId.of(it as String) }
            },
            veilederIdent.get()
        ).firstOrNull()
    }

    fun lagreEnhetsvalg(veilederIdent: NavIdent, enheter: List<EnhetId>) {
        val sql = """
            INSERT INTO $BESLUTTEROVERSIKT_ENHET_VALG_TABLE (veileder_ident, enheter, rad_opprettet, rad_sist_endret)
            VALUES (?, ?::text[], CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT (veileder_ident) DO UPDATE
            SET enheter = EXCLUDED.enheter,
                rad_sist_endret = CURRENT_TIMESTAMP
        """.trimIndent()
        jdbcTemplate.update(
            sql,
            veilederIdent.get(),
            DbUtils.toPostgresArray(enheter.map { it.get() })
        )
    }

    companion object {
        const val BESLUTTEROVERSIKT_ENHET_VALG_TABLE = "beslutteroversikt_enhet_valg"
    }
}
