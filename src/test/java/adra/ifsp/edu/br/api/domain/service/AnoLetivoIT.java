package adra.ifsp.edu.br.api.domain.service;

import static adra.ifsp.edu.br.api.domain.enums.NomeNivelPermissao.ASSISTENTE_SOCIAL;
import static adra.ifsp.edu.br.api.domain.enums.NomeNivelPermissao.COORDENADOR;
import static adra.ifsp.edu.br.api.domain.enums.NomeNivelPermissao.EDUCADOR_SOCIAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jayway.jsonpath.JsonPath;

import adra.ifsp.edu.br.api.ContainerPostgresAdra;
import adra.ifsp.edu.br.api.config.CacheConfig;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnoLetivoRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.assistido.AssistidoRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.vinculo.VinculoFamiliarComResponsavelRequestDTO;
import adra.ifsp.edu.br.api.domain.enums.NomeNivelPermissao;
import adra.ifsp.edu.br.api.domain.enums.StatusGeral;
import adra.ifsp.edu.br.api.domain.enums.Turno;
import adra.ifsp.edu.br.api.domain.model.Assistido;
import adra.ifsp.edu.br.api.domain.model.Chamada;
import adra.ifsp.edu.br.api.domain.model.Matricula;
import adra.ifsp.edu.br.api.domain.model.NivelPermissao;
import adra.ifsp.edu.br.api.domain.model.Oficina;
import adra.ifsp.edu.br.api.domain.model.Semanario;
import adra.ifsp.edu.br.api.domain.model.Turma;
import adra.ifsp.edu.br.api.domain.model.Usuario;
import adra.ifsp.edu.br.api.domain.repository.AssistidoRepository;
import adra.ifsp.edu.br.api.domain.repository.ChamadaRepository;
import adra.ifsp.edu.br.api.domain.repository.NivelPermissaoRepository;
import adra.ifsp.edu.br.api.domain.repository.OficinaRepository;
import adra.ifsp.edu.br.api.domain.repository.SemanarioRepository;
import adra.ifsp.edu.br.api.domain.repository.TurmaRepository;
import adra.ifsp.edu.br.api.domain.repository.UsuarioRepository;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;

/**
 * Ano letivo (período de atividades) e ano de trabalho (seletor do topo). Usa sempre o ano
 * seguinte ao corrente: nenhum outro teste lança chamada nele, e o ano corrente fica como sempre.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(ContainerPostgresAdra.class)
@TestPropertySource(properties = {
        "spring.cache.type=caffeine",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.jpa.properties.hibernate.default_schema=adra",
        "spring.datasource.hikari.data-source-properties.stringtype=unspecified"
})
class AnoLetivoIT {

    private static final int CORRENTE = LocalDate.now().getYear();
    private static final int PROXIMO = CORRENTE + 1;

    @Autowired private MockMvc mvc;
    @Autowired private AnoLetivoService anoLetivoService;
    @Autowired private DiasDeChamadaService diasDeChamadaService;
    @Autowired private AssistidoService assistidoService;
    @Autowired private MatriculaService matriculaService;
    @Autowired private VinculoTurmaService vinculoTurmaService;
    @Autowired private TurmaService turmaService;
    @Autowired private SemanarioService semanarioService;
    @Autowired private OficinaService oficinaService;
    @Autowired private ResponsavelService responsavelService;
    @Autowired private ListaEventoService listaEventoService;
    @Autowired private FrequenciaService frequenciaService;
    @Autowired private adra.ifsp.edu.br.api.domain.repository.OficinaTurmaRepository oficinaTurmaRepository;
    @Autowired private AssistidoRepository assistidoRepository;
    @Autowired private TurmaRepository turmaRepository;
    @Autowired private ChamadaRepository chamadaRepository;
    @Autowired private OficinaRepository oficinaRepository;
    @Autowired private SemanarioRepository semanarioRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private NivelPermissaoRepository nivelPermissaoRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CacheManager cacheManager;
    @Autowired private TransactionTemplate transacao;
    @MockitoBean private UsuarioAutenticadoService usuarioAutenticadoService;

    private final List<Long> chamadasCriadas = new ArrayList<>();

    @BeforeEach
    void preparar() {
        for (String tabela : List.of("assistido", "responsavel", "assistido_responsavel", "usuario")) {
            jdbc.execute("alter table adra." + tabela + " alter column criado_em set default now()");
            if (!tabela.equals("assistido_responsavel")) {
                jdbc.execute("alter table adra." + tabela + " alter column atualizado_em set default now()");
            }
        }
        jdbc.execute("alter table adra.log_auditoria alter column data_hora set default now()");
        jdbc.execute("alter table adra.ano_letivo alter column criado_em set default now()");
        jdbc.execute("alter table adra.ano_letivo alter column atualizado_em set default now()");
    }

    @AfterEach
    void limpar() {
        chamadasCriadas.forEach(chamadaRepository::deleteById);
        chamadasCriadas.clear();
        jdbc.update("delete from adra.ano_letivo");
        cacheManager.getCacheNames().forEach(nome -> cacheManager.getCache(nome).clear());
    }

    @Test
    @DisplayName("Sem ano letivo definido, o ano inteiro tem chamada, como sempre")
    void semConfiguracaoComoAntes() {
        assertThat(anoLetivoService.periodoDe(PROXIMO).configurado()).isFalse();
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 1, 12))).isNull();
        assertThat(diasDeChamadaService.diasSemChamada(LocalDate.of(PROXIMO, 1, 11), LocalDate.of(PROXIMO, 1, 17))).isEmpty();
    }

    @Test
    @DisplayName("Fora do ano letivo não há chamada; feriado dentro dele continua feriado; o cache é limpo ao salvar")
    void foraDoAnoLetivoSemChamada() throws Exception {
        // Antes: em cache como ano inteiro.
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 1, 12))).isNull();

        mvc.perform(put("/api/anos-letivos/" + PROXIMO).with(comPerfil(COORDENADOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(datas(LocalDate.of(PROXIMO, 2, 1), LocalDate.of(PROXIMO, 12, 17))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configurado").value(true));

        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 1, 12)))
                .isEqualTo(DiasDeChamadaService.FORA_DO_ANO_LETIVO);
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 12, 20)))
                .isEqualTo(DiasDeChamadaService.FORA_DO_ANO_LETIVO);
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 2, 1))).isNull();
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 12, 17))).isNull();
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 9, 7))).isEqualTo("Feriado nacional");

        // Intervalo que cruza a virada: dezembro do ano corrente segue como antes (sem configuração).
        var dias = diasDeChamadaService.diasSemChamada(LocalDate.of(CORRENTE, 12, 28), LocalDate.of(PROXIMO, 1, 31));
        assertThat(dias.get(LocalDate.of(PROXIMO, 1, 1))).isEqualTo(DiasDeChamadaService.FORA_DO_ANO_LETIVO);
        assertThat(dias.get(LocalDate.of(PROXIMO, 1, 20))).isEqualTo(DiasDeChamadaService.FORA_DO_ANO_LETIVO);
        assertThat(dias.get(LocalDate.of(CORRENTE, 12, 25))).isNull();
        assertThat(dias.get(LocalDate.of(CORRENTE, 12, 29))).isNull();

        // Remover volta ao ano inteiro.
        mvc.perform(delete("/api/anos-letivos/" + PROXIMO).with(comPerfil(COORDENADOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configurado").value(false));
        assertThat(diasDeChamadaService.motivoSemChamada(LocalDate.of(PROXIMO, 1, 12))).isNull();
    }

    @Test
    @DisplayName("Validações: datas do próprio ano, fim depois do início, só ano corrente ou seguinte, só o Coordenador")
    void validacoes() throws Exception {
        assertThatThrownBy(() -> anoLetivoService.salvar(PROXIMO,
                new AnoLetivoRequestDTO(LocalDate.of(PROXIMO, 2, 1), LocalDate.of(PROXIMO + 1, 1, 10))))
                .isInstanceOf(RegraNegocioException.class).hasMessageContaining("datas de " + PROXIMO);
        assertThatThrownBy(() -> anoLetivoService.salvar(PROXIMO,
                new AnoLetivoRequestDTO(LocalDate.of(PROXIMO, 12, 17), LocalDate.of(PROXIMO, 2, 1))))
                .isInstanceOf(RegraNegocioException.class).hasMessageContaining("depois do início");
        assertThatThrownBy(() -> anoLetivoService.salvar(PROXIMO + 1,
                new AnoLetivoRequestDTO(LocalDate.of(PROXIMO + 1, 2, 1), LocalDate.of(PROXIMO + 1, 12, 17))))
                .isInstanceOf(RegraNegocioException.class);

        mvc.perform(put("/api/anos-letivos/" + PROXIMO).with(comPerfil(ASSISTENTE_SOCIAL))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(datas(LocalDate.of(PROXIMO, 2, 1), LocalDate.of(PROXIMO, 12, 17))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/anos-letivos").with(comPerfil(EDUCADOR_SOCIAL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anoPadrao").value(matriculaService.anoParaNovoCadastro()));
    }

    @Test
    @DisplayName("Não deixa chamada já lançada fora do ano letivo")
    void recusaComChamadaLancadaFora() {
        Turma turma = grupo("Grupo Ano Letivo Chamada");
        Usuario usuario = usuario();
        Chamada chamada = new Chamada();
        chamada.setTurma(turma);
        chamada.setDataChamada(LocalDate.of(PROXIMO, 1, 20));
        chamada.setCriadoPor(usuario);
        chamada.setAtualizadoPor(usuario);
        chamadasCriadas.add(chamadaRepository.save(chamada).getChamadaId());

        assertThatThrownBy(() -> anoLetivoService.salvar(PROXIMO,
                new AnoLetivoRequestDTO(LocalDate.of(PROXIMO, 2, 1), LocalDate.of(PROXIMO, 12, 17))))
                .isInstanceOf(RegraNegocioException.class).hasMessageContaining("1 chamada lançada");
        // Com o período incluindo a chamada, salva.
        assertThat(anoLetivoService.salvar(PROXIMO,
                new AnoLetivoRequestDTO(LocalDate.of(PROXIMO, 1, 20), LocalDate.of(PROXIMO, 12, 17))).configurado()).isTrue();
    }

    @Test
    @DisplayName("Ano de trabalho: atendidos, grupos e semanários do ano seguinte; o ano corrente e os demais perfis seguem como antes")
    void anoDeTrabalho() throws Exception {
        Turma turma = grupo("Grupo Ano Seguinte");
        Long renovou = assistidoService.cadastrar(assistido("Renovou Ano Letivo", "36845745200", "13874161463")).assistidoId();
        Long naoRenovou = assistidoService.cadastrar(assistido("Nao Renovou Ano Letivo", "88447233600", "80671061771")).assistidoId();
        transacao.executeWithoutResult(s -> {
            Assistido a = assistidoRepository.findById(renovou).orElseThrow();
            Matricula m = matriculaService.abrir(a, PROXIMO, assistido("x", null, null), null);
            vinculoTurmaService.vincularNaMatricula(a, turma, m);
        });

        var doProximo = assistidoService.listarPaginado(null, null, null, StatusGeral.ATIVO, false, false, PROXIMO, 0, 100)
                .conteudo().stream().map(d -> d.assistidoId()).toList();
        assertThat(doProximo).contains(renovou).doesNotContain(naoRenovou);
        var doGrupo = assistidoService.listarPaginado(null, turma.getTurmaId(), null, null, false, false, PROXIMO, 0, 100)
                .conteudo().stream().map(d -> d.assistidoId()).toList();
        assertThat(doGrupo).containsExactly(renovou);
        assertThat(assistidoService.contar(null, turma.getTurmaId(), null, PROXIMO).ativos()).isEqualTo(1);

        assertThat(turmaService.listarComFiltros("Grupo Ano Seguinte", null, null, PROXIMO))
                .singleElement().extracting(t -> t.quantidadeAlunos()).isEqualTo(1);

        // Pela API: ano corrente = comportamento de sempre; Educador mandando ano é ignorado; ano fora dá erro.
        String comAno = mvc.perform(get("/api/assistidos").param("ano", String.valueOf(PROXIMO))
                        .param("status", "ATIVO").param("tamanho", "100").with(comPerfil(COORDENADOR)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Integer> idsComAno = JsonPath.read(comAno, "$.conteudo[*].assistidoId");
        assertThat(idsComAno).contains(renovou.intValue()).doesNotContain(naoRenovou.intValue());

        String educador = mvc.perform(get("/api/assistidos").param("ano", String.valueOf(PROXIMO))
                        .param("status", "ATIVO").param("tamanho", "100").with(comPerfil(EDUCADOR_SOCIAL)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Integer> idsEducador = JsonPath.read(educador, "$.conteudo[*].assistidoId");
        assertThat(idsEducador).contains(naoRenovou.intValue());

        String corrente = mvc.perform(get("/api/assistidos").param("ano", String.valueOf(CORRENTE))
                        .param("status", "ATIVO").param("tamanho", "100").with(comPerfil(COORDENADOR)))
                .andReturn().getResponse().getContentAsString();
        String semAno = mvc.perform(get("/api/assistidos")
                        .param("status", "ATIVO").param("tamanho", "100").with(comPerfil(COORDENADOR)))
                .andReturn().getResponse().getContentAsString();
        assertThat(corrente).isEqualTo(semAno);

        mvc.perform(get("/api/assistidos").param("ano", String.valueOf(PROXIMO + 5)).with(comPerfil(COORDENADOR)))
                .andExpect(status().isConflict());

        // Semanários: só as semanas daquele ano.
        Usuario oficineiro = usuario();
        Oficina oficina = new Oficina();
        oficina.setNomeOficina("Oficina Ano Letivo");
        oficina.setOficineiroResponsavel(oficineiro);
        oficina = oficinaRepository.save(oficina);
        Semanario semanario = new Semanario();
        semanario.setOficina(oficina);
        semanario.setTurma(turma);
        semanario.setSemanaInicio(LocalDate.of(PROXIMO, 2, 1).with(java.time.DayOfWeek.MONDAY));
        semanario.setConteudoPrevisto("Primeira semana do ano seguinte");
        semanario.setEnviadoPor(oficineiro);
        semanario = semanarioRepository.save(semanario);
        assertThat(semanarioService.listar(null, turma.getTurmaId(), null, null, PROXIMO, 0, 20).conteudo())
                .extracting(s -> s.semanarioId()).containsExactly(semanario.getSemanarioId());
        assertThat(semanarioService.listar(null, turma.getTurmaId(), null, null, CORRENTE, 0, 20).conteudo()).isEmpty();

        // Oficinas: as vagas ocupadas do card seguem o ano (o grupo tem 1 atendido no ano seguinte).
        oficinaTurmaRepository.save(new adra.ifsp.edu.br.api.domain.model.OficinaTurma(oficina, turma));
        Long oficinaId = oficina.getOficinaId();
        assertThat(oficinaService.resumo(PROXIMO)).filteredOn(r -> r.oficinaId().equals(oficinaId))
                .singleElement().extracting(r -> r.alunos()).isEqualTo(1L);
        assertThat(oficinaService.resumo(null)).filteredOn(r -> r.oficinaId().equals(oficinaId))
                .singleElement().extracting(r -> r.alunos()).isEqualTo(0L);

        // Responsáveis: só os de atendidos matriculados no ano, com a contagem do ano.
        var responsaveisDoProximo = responsavelService.listar(PROXIMO);
        assertThat(responsaveisDoProximo).extracting(r -> r.cpf()).contains("13874161463").doesNotContain("80671061771");
        assertThat(responsaveisDoProximo).filteredOn(r -> "13874161463".equals(r.cpf()))
                .singleElement().satisfies(r -> {
                    assertThat(r.totalAssistidos()).isEqualTo(1);
                    assertThat(r.assistidosAtivos()).isEqualTo(1);
                });
        assertThat(responsavelService.listar(null)).extracting(r -> r.cpf()).contains("13874161463", "80671061771");

        // Quem não renovou continua no grupo neste ano (vínculo aberto até o encerramento), mas não entra
        // na lista de evento, na grade de um mês do ano seguinte nem conta no ano seguinte.
        transacao.executeWithoutResult(s -> vinculoTurmaService.vincular(
                assistidoRepository.findById(naoRenovou).orElseThrow(), turmaRepository.findById(turma.getTurmaId()).orElseThrow()));
        List<Long> turmaIds = List.of(turma.getTurmaId());
        assertThat(listaEventoService.atendidos(turmaIds, false, PROXIMO)).extracting(a -> a.assistidoId())
                .containsExactly(renovou);
        assertThat(listaEventoService.atendidos(turmaIds, false, null)).extracting(a -> a.assistidoId())
                .containsExactly(naoRenovou);
        assertThat(frequenciaService.gradeMensal(turma.getTurmaId(), java.time.YearMonth.of(PROXIMO, 2)).alunos())
                .extracting(l -> l.assistidoId()).containsExactly(renovou);
        assertThat(frequenciaService.historicoDoAtendido(renovou, PROXIMO)).isEmpty();
    }

    private Turma grupo(String nome) {
        Turma turma = new Turma();
        turma.setNomeTurma(nome);
        turma.setTurno(Turno.MANHA);
        turma.setCapacidade(20);
        turma.setDiasDaSemana(new ArrayList<>());
        return turmaRepository.save(turma);
    }

    private Usuario usuario() {
        NivelPermissao nivel = nivelPermissaoRepository.findByNome(NomeNivelPermissao.COORDENADOR)
                .orElseGet(() -> nivelPermissaoRepository.save(NivelPermissao.builder().nome(NomeNivelPermissao.COORDENADOR).build()));
        return usuarioRepository.save(Usuario.builder().nivelPermissao(nivel).nomeCompleto("Coordenação Ano Letivo")
                .email("ano-letivo-" + UUID.randomUUID() + "@teste.local").build());
    }

    private static String datas(LocalDate inicio, LocalDate fim) {
        return "{\"inicio\": \"" + inicio + "\", \"fim\": \"" + fim + "\"}";
    }

    private static AssistidoRequestDTO assistido(String nome, String cpf, String cpfResponsavel) {
        List<VinculoFamiliarComResponsavelRequestDTO> responsaveis = cpfResponsavel == null ? List.of()
                : List.of(new VinculoFamiliarComResponsavelRequestDTO("Responsavel " + nome, null, cpfResponsavel,
                        null, null, null, null, null, null, null, null, "Mãe", true, false, false, null));
        return new AssistidoRequestDTO(nome, LocalDate.of(2015, 6, 1), cpf, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                responsaveis, null);
    }

    private RequestPostProcessor comPerfil(NomeNivelPermissao perfil) {
        return jwt()
                .jwt(token -> token.subject("1").claim(TokenService.CLAIM_PERFIL, perfil.name()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + perfil.name()));
    }
}
