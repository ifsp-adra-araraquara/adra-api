package adra.ifsp.edu.br.api;

import java.time.LocalDate;

import org.springframework.jdbc.core.JdbcTemplate;

/** O link público só aceita inscrição com período aberto: os testes que enviam abrem o do ano corrente. */
public final class PeriodoDeTeste {

    private PeriodoDeTeste() {
    }

    public static void abrirAnoCorrente(JdbcTemplate jdbc) {
        LocalDate hoje = LocalDate.now();
        jdbc.update("""
                insert into adra.periodo_matricula (ano, inicio, fim, criado_em, atualizado_em)
                values (?, ?, null, now(), now())
                on conflict (ano) do update set inicio = excluded.inicio, fim = null
                """, hoje.getYear(), hoje.minusDays(1));
    }

    /** Os testes dividem o contexto: o período aberto mudaria o ano das inscrições dos outros. */
    public static void fecharTodos(JdbcTemplate jdbc) {
        jdbc.update("delete from adra.periodo_matricula");
    }
}
