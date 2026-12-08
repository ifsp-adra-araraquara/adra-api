package adra.ifsp.edu.br.api.domain.repository;

import adra.ifsp.edu.br.api.domain.model.AssistidoResponsavel;
import adra.ifsp.edu.br.api.domain.model.AssistidoResponsavelId;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AssistidoResponsavelRepository extends JpaRepository<AssistidoResponsavel, AssistidoResponsavelId> {

    List<AssistidoResponsavel> findByIdAssistidoId(Long assistidoId);

    List<AssistidoResponsavel> findByIdResponsavelId(Long responsavelId);

    Optional<AssistidoResponsavel> findByIdAssistidoIdAndIdResponsavelId(Long assistidoId, Long responsavelId);

    /**
     * Existe algum vinculo principal para este assistido, diferente do
     * proprio responsavel informado? Usado para validar a regra de
     * "no maximo 1 responsavel principal por assistido" antes de gravar,
     * tanto na criacao quanto na edicao do vinculo.
     */
    boolean existsByIdAssistidoIdAndResponsavelPrincipalTrueAndIdResponsavelIdNot(Long assistidoId, Long responsavelId);

    /**
     * [responsavelId, total, ativos] de cada responsável com vínculo — uma
     * consulta agrupada para a listagem inteira (em vez de contar por linha).
     */
    @Query("""
            SELECT ar.responsavel.responsavelId, COUNT(ar),
                   SUM(CASE WHEN ar.assistido.status = adra.ifsp.edu.br.api.domain.enums.StatusGeral.ATIVO THEN 1 ELSE 0 END)
              FROM AssistidoResponsavel ar
             GROUP BY ar.responsavel.responsavelId
            """)
    List<Object[]> contarAssistidosPorResponsavel();

    /**
     * Mesmo formato de {@link #contarAssistidosPorResponsavel()}, só com os atendidos matriculados
     * no ano: total = matrícula do ano em qualquer situação; ativos = matrícula não desligada.
     * Responsável sem atendido no ano não aparece.
     */
    @Query("""
            SELECT ar.responsavel.responsavelId, COUNT(DISTINCT m.assistido.assistidoId),
                   COUNT(DISTINCT CASE WHEN m.status <> adra.ifsp.edu.br.api.domain.enums.StatusMatricula.DESLIGADA
                                       THEN m.assistido.assistidoId END)
              FROM AssistidoResponsavel ar, Matricula m
             WHERE m.assistido = ar.assistido AND m.ano = :ano
             GROUP BY ar.responsavel.responsavelId
            """)
    List<Object[]> contarAssistidosPorResponsavelNoAno(@Param("ano") Integer ano);

    /** Assistidos de um responsável com turma já carregada, em ordem alfabética. */
    @Query("""
            SELECT ar FROM AssistidoResponsavel ar
              JOIN FETCH ar.assistido a
              LEFT JOIN FETCH a.turma
             WHERE ar.responsavel.responsavelId = :responsavelId
             ORDER BY a.nomeCompleto
            """)
    List<AssistidoResponsavel> findComAssistidoByResponsavelId(@Param("responsavelId") Long responsavelId);

    /** Vínculos de vários assistidos com o responsável já carregado (sem N+1) — coluna "Responsável" da listagem. */
    @Query("SELECT ar FROM AssistidoResponsavel ar JOIN FETCH ar.responsavel WHERE ar.assistido.assistidoId IN :assistidoIds")
    List<AssistidoResponsavel> findComResponsavelByAssistidoIds(@Param("assistidoIds") Collection<Long> assistidoIds);
}
