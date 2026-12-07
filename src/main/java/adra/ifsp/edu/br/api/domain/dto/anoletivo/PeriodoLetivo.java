package adra.ifsp.edu.br.api.domain.dto.anoletivo;

import java.time.LocalDate;

/**
 * Período de atividades de um ano. Sem configuração ({@code configurado = false}) vale o ano
 * inteiro, de 01/01 a 31/12 — o comportamento de antes do ano letivo existir.
 */
public record PeriodoLetivo(int ano, LocalDate inicio, LocalDate fim, boolean configurado) {

    public static PeriodoLetivo civil(int ano) {
        return new PeriodoLetivo(ano, LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31), false);
    }

    public boolean contem(LocalDate dia) {
        return !dia.isBefore(inicio) && !dia.isAfter(fim);
    }
}
