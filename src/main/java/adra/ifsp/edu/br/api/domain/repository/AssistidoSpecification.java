package adra.ifsp.edu.br.api.domain.repository;

import adra.ifsp.edu.br.api.domain.enums.StatusGeral;
import adra.ifsp.edu.br.api.domain.enums.StatusMatricula;
import adra.ifsp.edu.br.api.domain.model.Assistido;
import adra.ifsp.edu.br.api.domain.model.Matricula;
import adra.ifsp.edu.br.api.domain.model.OficinaTurma;
import adra.ifsp.edu.br.api.domain.model.TurmaAlunos;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class AssistidoSpecification {

    private static final Pattern DIACRITICAL_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private AssistidoSpecification() {}

    public static String removerAcentos(String texto) {
        if (texto == null) {
            return "";
        }
        String nfd = Normalizer.normalize(texto, Normalizer.Form.NFD);
        return DIACRITICAL_MARKS.matcher(nfd).replaceAll("").toLowerCase().trim();
    }

    /**
     * CA-70.1/CA-70.2: elegibilidade de um assistido pra chamada de uma aula
     * numa data especifica. Ativo sempre elegivel; desligado so continua
     * elegivel pra aulas ANTERIORES a data_saida (historico preservado).
     * Fronteira decidida no CA-70.1: "data_saida <= data_aula nao aparece",
     * ou seja o proprio dia da saida ja NAO e elegivel (comparacao estrita,
     * isAfter). Repare que isso e diferente do ">=" usado no dataSaida do
     * vinculo turma_aluno (TurmaAlunosRepository) — sao regras de negocio
     * distintas, uma por assistido (saida do programa) e outra por vinculo
     * (troca de turma, fora do escopo desta US).
     */
    public static boolean elegivelParaChamada(Assistido assistido, LocalDate dataAula) {
        if (assistido.getStatus() == StatusGeral.ATIVO) {
            return true;
        }
        LocalDate dataSaida = assistido.getDataSaida();
        return dataSaida != null && dataSaida.isAfter(dataAula);
    }

    public static Specification<Assistido> comFiltros(String busca, Long turmaId, StatusGeral status) {
        return comFiltros(busca, turmaId, null, status);
    }

    public static Specification<Assistido> comFiltros(String busca, Long turmaId, Long oficinaId, StatusGeral status) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // CA-A03.1: Busca por parte do nome ignorando acentos e caixa — ou
            // pelos dígitos do CPF, independente da máscara gravada.
            if (busca != null && !busca.isBlank()) {
                String termoNormalizado = "%" + removerAcentos(busca) + "%";
                Expression<String> nomeSemAcento = cb.function(
                        "unaccent",
                        String.class,
                        cb.lower(root.get("nomeCompleto"))
                );
                Predicate porNome = cb.like(nomeSemAcento, termoNormalizado);

                String digitos = apenasDigitos(busca);
                if (!pareceCpf(busca)) {
                    predicates.add(porNome);
                } else {
                    Expression<String> cpfDigitos = cb.function(
                            "regexp_replace",
                            String.class,
                            root.get("cpf"),
                            cb.literal("[^0-9]"),
                            cb.literal(""),
                            cb.literal("g")
                    );
                    predicates.add(cb.or(porNome, cb.like(cpfDigitos, "%" + digitos + "%")));
                }
            }

            // CA-A03.2: Filtro por turma — quem está OU já esteve na turma
            // (vínculo em turma_aluno), para a lista mostrar entrada e saída.
            if (turmaId != null) {
                Subquery<Long> vinculo = query.subquery(Long.class);
                Root<TurmaAlunos> ta = vinculo.from(TurmaAlunos.class);
                vinculo.select(ta.get("assistido").get("assistidoId"))
                        .where(cb.equal(ta.get("turma").get("turmaId"), turmaId),
                               cb.equal(ta.get("assistido").get("assistidoId"), root.get("assistidoId")));
                predicates.add(cb.or(
                        cb.equal(root.get("turma").get("turmaId"), turmaId),
                        cb.exists(vinculo)));
            }

            // Filtro por oficina: o grupo atual do assistido é atendido pela oficina
            if (oficinaId != null) {
                Subquery<Long> grupoDaOficina = query.subquery(Long.class);
                Root<OficinaTurma> vinculo = grupoDaOficina.from(OficinaTurma.class);
                grupoDaOficina.select(vinculo.get("turma").get("turmaId"))
                        .where(cb.equal(vinculo.get("oficina").get("oficinaId"), oficinaId),
                               cb.isTrue(vinculo.get("ativo")),
                               cb.equal(vinculo.get("turma"), root.get("turma")));
                predicates.add(cb.exists(grupoDaOficina));
            }

            // CA-A03.2: Filtro por status
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * Matrícula do próximo ano: o atendido entra em 1º de janeiro. Até lá ele fica
     * só na aba "Próximo ano" ({@code proximoAno=true}); as demais listam quem já começou.
     */
    public static Specification<Assistido> doProximoAno(boolean proximoAno, LocalDate hoje) {
        return (root, query, cb) -> proximoAno
                ? cb.greaterThan(root.get("dataEntrada"), hoje)
                : cb.lessThanOrEqualTo(root.get("dataEntrada"), hoje);
    }

    /**
     * Atendidos do ano de trabalho: quem tem matrícula naquele ano. Atendido sem nenhuma
     * matrícula (cadastro anterior à matrícula anual) aparece no ano corrente, para não sumir.
     * Com {@code status}: Ativos = matrícula do ano ATIVA ou ENCERRADA (concluiu o ano);
     * Inativos = DESLIGADA. Sem matrícula, vale o status da ficha.
     */
    public static Specification<Assistido> doAno(int ano, int anoCorrente, StatusGeral status) {
        return (root, query, cb) -> {
            Subquery<Long> doAno = query.subquery(Long.class);
            Root<Matricula> m = doAno.from(Matricula.class);
            List<Predicate> daMatricula = new ArrayList<>(List.of(
                    cb.equal(m.get("assistido"), root),
                    cb.equal(m.get("ano"), ano)));
            if (status == StatusGeral.ATIVO) {
                daMatricula.add(m.get("status").in(StatusMatricula.ATIVA, StatusMatricula.ENCERRADA));
            } else if (status == StatusGeral.INATIVO) {
                daMatricula.add(cb.equal(m.get("status"), StatusMatricula.DESLIGADA));
            }
            doAno.select(m.get("matriculaId")).where(daMatricula.toArray(new Predicate[0]));
            Predicate temMatriculaNoAno = cb.exists(doAno);
            if (ano != anoCorrente) {
                return temMatriculaNoAno;
            }

            Subquery<Long> qualquer = query.subquery(Long.class);
            Root<Matricula> outra = qualquer.from(Matricula.class);
            qualquer.select(outra.get("matriculaId")).where(cb.equal(outra.get("assistido"), root));
            Predicate semMatricula = cb.not(cb.exists(qualquer));
            if (status != null) {
                semMatricula = cb.and(semMatricula, cb.equal(root.get("status"), status));
            }
            return cb.or(temMatriculaNoAno, semMatricula);
        };
    }

    /**
     * Grupo no ano de trabalho: vínculo (turma_aluno) com o grupo que cruza o ano e é da
     * matrícula daquele ano — ou sem matrícula (anterior à matrícula anual), como na chamada.
     */
    public static Specification<Assistido> noGrupoNoAno(Long turmaId, int ano) {
        return (root, query, cb) -> {
            Subquery<Long> vinculo = query.subquery(Long.class);
            Root<TurmaAlunos> ta = vinculo.from(TurmaAlunos.class);
            Join<TurmaAlunos, Matricula> m = ta.join("matricula", JoinType.LEFT);
            vinculo.select(ta.get("turmaAlunoId")).where(
                    cb.equal(ta.get("turma").get("turmaId"), turmaId),
                    cb.equal(ta.get("assistido"), root),
                    cb.lessThanOrEqualTo(ta.get("dataEntrada"), LocalDate.of(ano, 12, 31)),
                    cb.or(cb.isNull(ta.get("dataSaida")), cb.greaterThanOrEqualTo(ta.get("dataSaida"), LocalDate.of(ano, 1, 1))),
                    cb.or(cb.isNull(m.get("matriculaId")), cb.equal(m.get("ano"), ano)));
            return cb.exists(vinculo);
        };
    }

    /** Termo só com dígitos e pontuação de CPF (ex.: "123", "123.456"): também busca no CPF. */
    public static boolean pareceCpf(String texto) {
        return texto != null && !apenasDigitos(texto).isEmpty() && texto.strip().matches("[\\d.\\-\\s]+");
    }

    public static String apenasDigitos(String texto) {
        return texto == null ? "" : texto.replaceAll("\\D", "");
    }
}
