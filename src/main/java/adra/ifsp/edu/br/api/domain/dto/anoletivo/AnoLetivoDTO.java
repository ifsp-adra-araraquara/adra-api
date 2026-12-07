package adra.ifsp.edu.br.api.domain.dto.anoletivo;

import java.time.LocalDate;

/** Um ano no seletor e na tela do calendário: o período (configurado ou o ano civil) e se já foi encerrado. */
public record AnoLetivoDTO(int ano, LocalDate inicio, LocalDate fim, boolean configurado, boolean encerrado) {

    public static AnoLetivoDTO de(PeriodoLetivo periodo, boolean encerrado) {
        return new AnoLetivoDTO(periodo.ano(), periodo.inicio(), periodo.fim(), periodo.configurado(), encerrado);
    }
}
