package adra.ifsp.edu.br.api.domain.repository;

import adra.ifsp.edu.br.api.domain.enums.StatusGeral;
import adra.ifsp.edu.br.api.domain.model.Assistido;
import adra.ifsp.edu.br.api.domain.model.Turma;
import adra.ifsp.edu.br.api.domain.model.TurmaAlunos;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public interface TurmaAlunosRepository extends JpaRepository<TurmaAlunos, Long> {

    /** Vínculo(s) atualmente aberto(s) do assistido (dataSaida null), em qualquer turma. */
    List<TurmaAlunos> findByAssistidoAndStatusAndDataSaidaIsNull(Assistido assistido, StatusGeral status);

    /** Histórico completo de vínculos do assistido (turmas atuais e passadas) — aba "Turmas" no modal do assistido. */
    List<TurmaAlunos> findByAssistidoOrderByDataEntradaDesc(Assistido assistido);

    /** Quem está vinculado ativamente à turma HOJE — usado no "+ Vincular alunos" da tela de turmas. */
    List<TurmaAlunos> findByTurmaAndStatusAndDataSaidaIsNull(Turma turma, StatusGeral status);

    /**
     * Quem estava vinculado à turma numa data específica (a data da aula) —
     * não "quem está vinculado hoje". É o que dá pra reconstruir o roster de
     * uma aula antiga corretamente mesmo depois de alguém ter trocado de turma.
     * ATENÇÃO: isso só funciona se TurmaAlunos for de fato populada quando um
     * assistido entra/sai de uma turma (fechando dataSaida do vínculo antigo e
     * abrindo um novo). Se ainda não tiver esse código em TurmaService/
     * AssistidoService, essa query sempre vai vir vazia.
     */
    @Query("""
            select ta from TurmaAlunos ta
            where ta.turma = :turma
              and ta.status = :status
              and ta.dataEntrada <= :data
              and (ta.dataSaida is null or ta.dataSaida >= :data)
            """)
    List<TurmaAlunos> findVinculosAtivosNaData(
            @Param("turma") Turma turma,
            @Param("status") StatusGeral status,
            @Param("data") LocalDate data);

    /**
     * CA-70.1/CA-70.2: roster real de "quem pode ter chamada lançada" numa
     * aula — vínculo ativo na data (regra acima) E assistido não desligado
     * antes/na data da aula (AssistidoSpecification.elegivelParaChamada).
     * Filtra em Java de propósito: é uma regra de Assistido, não de
     * TurmaAlunos, e não vale a pena reescrever/duplicar a JPQL acima só
     * pra isso (turma pequena, filtro em memória é irrelevante em custo).
     */
    default List<TurmaAlunos> findElegiveisParaChamada(Turma turma, LocalDate data) {
        return findVinculosNoPeriodo(turma, data, data).stream()
                .filter(vinculo -> AssistidoSpecification.elegivelParaChamada(vinculo.getAssistido(), data))
                .toList();
    }

    @EntityGraph(attributePaths = "matricula")
    List<TurmaAlunos> findByTurma_TurmaIdAndAssistidoIn(Long turmaId, Collection<Assistido> assistidos);

    /**
     * Vínculos (qualquer status) que cruzam o período — roster da grade
     * mensal. Não filtra por status ATIVO de propósito: quem trocou de turma
     * tem o vínculo antigo fechado como INATIVO, mas continua fazendo parte
     * do histórico dos dias em que esteve aqui.
     */
    default List<TurmaAlunos> findVinculosNoPeriodo(Turma turma, LocalDate inicio, LocalDate fim) {
        return findVinculosNoPeriodo(turma, inicio, fim, inicio.getYear(), fim.getYear());
    }

    /**
     * Matrícula anual: o vínculo só vale nos dias do ano da matrícula dele.
     * Quem não renovou sai da chamada do ano seguinte mesmo antes de o
     * Coordenador encerrar o ano (o vínculo antigo ainda está aberto).
     * Vínculo sem matrícula (anterior à matrícula anual) vale como antes.
     */
    @Query("""
            select ta from TurmaAlunos ta
            join fetch ta.assistido
            left join ta.matricula m
            where ta.turma = :turma
              and ta.dataEntrada <= :fim
              and (ta.dataSaida is null or ta.dataSaida >= :inicio)
              and (m is null or m.ano between :anoInicio and :anoFim)
            """)
    List<TurmaAlunos> findVinculosNoPeriodo(
            @Param("turma") Turma turma,
            @Param("inicio") LocalDate inicio,
            @Param("fim") LocalDate fim,
            @Param("anoInicio") Integer anoInicio,
            @Param("anoFim") Integer anoFim);

    /**
     * Ocupação dos grupos num ano que não é o corrente: quem tem vínculo no grupo na data de
     * referência (01/01 de um ano futuro, 31/12 de um ano passado), pela matrícula daquele ano
     * não desligada. O desligamento não fecha o vínculo, por isso o status é o da matrícula.
     */
    @Query("""
            select ta.turma.turmaId, count(distinct ta.assistido.assistidoId) from TurmaAlunos ta
            join ta.matricula m
            where ta.turma.turmaId in :turmaIds
              and m.ano = :ano and m.status <> adra.ifsp.edu.br.api.domain.enums.StatusMatricula.DESLIGADA
              and ta.dataEntrada <= :referencia
              and (ta.dataSaida is null or ta.dataSaida >= :referencia)
            group by ta.turma.turmaId
            """)
    List<Object[]> contarPorTurmaNoAno(@Param("turmaIds") Collection<Long> turmaIds, @Param("ano") Integer ano,
                                       @Param("referencia") LocalDate referencia);

    /**
     * Ocupação de cada grupo no ano: na data de referência 01/01 de um ano futuro ou 31/12 de um
     * ano passado (ver {@link #contarPorTurmaNoAno}). Grupo sem ninguém fica fora do mapa.
     */
    default Map<Long, Integer> ocupacaoNoAno(Collection<Long> turmaIds, int ano) {
        if (turmaIds.isEmpty()) {
            return Map.of();
        }
        LocalDate referencia = ano > LocalDate.now().getYear() ? LocalDate.of(ano, 1, 1) : LocalDate.of(ano, 12, 31);
        return contarPorTurmaNoAno(turmaIds, ano, referencia).stream()
                .collect(Collectors.toMap(linha -> (Long) linha[0], linha -> ((Number) linha[1]).intValue()));
    }
}
