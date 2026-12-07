package adra.ifsp.edu.br.api.domain.dto.precadastro;

/**
 * Antes de desfazer uma aprovação: se dá ({@code permitido}), se a ficha do atendido sai junto
 * ({@code apagaFicha}: família nova) ou só a matrícula do ano (rematrícula), e, quando não dá,
 * o porquê ({@code impedimento}, com a orientação para a equipe).
 */
public record DesfazerAprovacaoPreviaDTO(
        boolean permitido,
        boolean apagaFicha,
        String nomeAtendido,
        String impedimento
) {
}
