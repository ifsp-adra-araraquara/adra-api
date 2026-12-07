package adra.ifsp.edu.br.api.domain.dto.matricula;

import java.time.LocalDate;

/**
 * Para o link público: se as inscrições estão abertas hoje e para que ano.
 * {@code periodoAberto} false = link encerrado (o formulário não aparece e o envio é recusado);
 * aí {@code ano} é só o ano de referência da equipe (o corrente, ou o seguinte se o corrente já foi encerrado).
 *
 * @param fim    último dia das inscrições (null = sem data para fechar, ou encerrado)
 * @param abreEm início do próximo período já agendado, quando o link está encerrado
 */
public record InscricaoAbertaDTO(int ano, boolean periodoAberto, LocalDate fim, LocalDate abreEm) {
}
