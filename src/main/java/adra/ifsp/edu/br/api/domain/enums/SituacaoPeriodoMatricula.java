package adra.ifsp.edu.br.api.domain.enums;

/** Situação de um período de matrícula num dia: o link público só recebe inscrições com um período ABERTO. */
public enum SituacaoPeriodoMatricula {
    /** Ainda não começou. */
    AGENDADO,
    ABERTO,
    /** Já passou do fim. */
    ENCERRADO
}
