package adra.ifsp.edu.br.api.domain.repository;

import adra.ifsp.edu.br.api.domain.model.Semanario;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface SemanarioRepository extends JpaRepository<Semanario, Long>, JpaSpecificationExecutor<Semanario> {

    Optional<Semanario> findByOficina_OficinaIdAndTurma_TurmaIdAndSemanaInicio(Long oficinaId, Long turmaId, LocalDate semanaInicio);

    List<Semanario> findByOficina_OficinaIdOrderBySemanaInicioDesc(Long oficinaId);

    /** Um semanário para imprimir, já com oficina, grupo e autor. */
    @EntityGraph(attributePaths = {"oficina", "turma", "enviadoPor"})
    Optional<Semanario> findComDetalhesBySemanarioId(Long semanarioId);

    /** Tela Semanários da coordenação (filtros em SemanarioSpecification), já com oficina, grupo e autor — sem N+1. */
    @EntityGraph(attributePaths = {"oficina", "turma", "enviadoPor"})
    Page<Semanario> findAll(Specification<Semanario> spec, Pageable pageable);

    List<Semanario> findByOficina_OficineiroResponsavel_UsuarioIdOrderBySemanaInicioDesc(Long oficineiroId);

    /** Semanários de uma semana (tela "Por semana"), já com oficina, oficineiro, grupo e autor. */
    @EntityGraph(attributePaths = {"oficina", "oficina.oficineiroResponsavel", "turma", "enviadoPor"})
    List<Semanario> findBySemanaInicio(LocalDate semanaInicio);

    /** O semanário é de uma oficina deste oficineiro? (ver AcessoTurmaService) */
    boolean existsBySemanarioIdAndOficina_OficineiroResponsavel_UsuarioId(Long semanarioId, Long oficineiroId);

    /** Oficina ativa com oficineiro e quantos grupos ativos dela ainda não têm o semanário da semana. */
    interface SemanarioPendente {
        Long getOficinaId();

        String getNomeOficina();

        long getGrupos();
    }

    @Query("""
            SELECT o.oficinaId AS oficinaId, o.nomeOficina AS nomeOficina, COUNT(ot) AS grupos
            FROM OficinaTurma ot JOIN ot.oficina o JOIN ot.turma t
            WHERE ot.ativo = true AND o.ativo = true AND t.ativo = true
              AND o.oficineiroResponsavel IS NOT NULL
              AND NOT EXISTS (SELECT 1 FROM Semanario s
                              WHERE s.oficina = o AND s.turma = t AND s.semanaInicio = :semana)
            GROUP BY o.oficinaId, o.nomeOficina
            ORDER BY o.nomeOficina
            """)
    List<SemanarioPendente> pendentesDaSemana(@Param("semana") LocalDate semana);
}
