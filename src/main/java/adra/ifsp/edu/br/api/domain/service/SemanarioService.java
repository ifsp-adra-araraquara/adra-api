package adra.ifsp.edu.br.api.domain.service;

import adra.ifsp.edu.br.api.domain.dto.PaginaDTO;
import adra.ifsp.edu.br.api.domain.repository.SemanarioSpecification;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import adra.ifsp.edu.br.api.config.CacheConfig;
import adra.ifsp.edu.br.api.domain.dto.semanario.SemanarioRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.semanario.OficinaNaSemanaDTO;
import adra.ifsp.edu.br.api.domain.dto.semanario.SemanaDoGrupoDTO;
import adra.ifsp.edu.br.api.domain.dto.semanario.SemanarioResponseDTO;
import adra.ifsp.edu.br.api.domain.enums.CategoriaArquivo;
import adra.ifsp.edu.br.api.domain.model.Arquivo;
import adra.ifsp.edu.br.api.domain.model.Oficina;
import adra.ifsp.edu.br.api.domain.model.Turma;
import adra.ifsp.edu.br.api.domain.enums.AcaoSistema;
import adra.ifsp.edu.br.api.domain.enums.ModuloSistema;
import adra.ifsp.edu.br.api.domain.model.OficinaTurma;
import adra.ifsp.edu.br.api.domain.model.Semanario;
import adra.ifsp.edu.br.api.domain.enums.EntidadeArquivo;
import adra.ifsp.edu.br.api.domain.repository.ArquivoRepository;
import adra.ifsp.edu.br.api.domain.repository.OficinaTurmaRepository;
import adra.ifsp.edu.br.api.domain.repository.SemanarioRepository;
import adra.ifsp.edu.br.api.exception.EntidadeNaoEncontradaException;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class SemanarioService {

    private final SemanarioRepository semanarioRepository;
    private final OficinaTurmaRepository oficinaTurmaRepository;
    private final UsuarioAutenticadoService usuarioAutenticadoService;
    private final AuditoriaService auditoriaService;
    private final ArquivoRepository arquivoRepository;
    private final ArquivoService arquivoService;

    /** Um semanário por oficina, grupo e semana: enviar de novo na mesma semana atualiza o plano. */
    @CacheEvict(cacheNames = CacheConfig.PAINEL, allEntries = true) // aviso de semanário pendente
    public SemanarioResponseDTO enviar(SemanarioRequestDTO dto) {
        OficinaTurma vinculo = buscarVinculoAtivo(dto.oficinaId(), dto.turmaId());
        LocalDate segunda = dto.semana().with(DayOfWeek.MONDAY);

        Semanario semanario = semanarioRepository
                .findByOficina_OficinaIdAndTurma_TurmaIdAndSemanaInicio(dto.oficinaId(), dto.turmaId(), segunda)
                .orElseGet(() -> novo(vinculo, segunda));
        boolean ehNovo = semanario.getSemanarioId() == null;

        semanario.setConteudoPrevisto(dto.conteudoPrevisto().trim());
        semanario.setObjetivos(textoOuNulo(dto.objetivos()));
        semanario.setRecursosNecessarios(textoOuNulo(dto.recursosNecessarios()));
        semanario.setEnviadoPor(usuarioAutenticadoService.getUsuarioAtual());
        semanario = semanarioRepository.save(semanario);

        auditoriaService.registrar(
                ModuloSistema.SEMANARIOS,
                "semanario",
                semanario.getSemanarioId(),
                ehNovo ? AcaoSistema.CRIAR : AcaoSistema.EDITAR,
                null,
                Map.of("oficinaId", dto.oficinaId(), "turmaId", dto.turmaId(), "semanaInicio", segunda.toString()),
                ehNovo ? "Envio de semanário" : "Atualização de semanário"
        );

        return SemanarioResponseDTO.de(semanario);
    }

    /** Remove o semanário e o material anexado a ele. */
    @CacheEvict(cacheNames = CacheConfig.PAINEL, allEntries = true)
    public void remover(Long semanarioId) {
        Semanario semanario = semanarioRepository.findById(semanarioId)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Semanário não encontrado: id " + semanarioId));

        arquivoRepository.findByEntidadeTipoAndEntidadeIdAndExcluidoEmIsNullOrderByCriadoEmDesc(EntidadeArquivo.SEMANARIO, semanarioId)
                .forEach(arquivo -> arquivoService.remover(arquivo.getArquivoId()));
        semanarioRepository.delete(semanario);

        auditoriaService.registrar(
                ModuloSistema.SEMANARIOS,
                "semanario",
                semanarioId,
                AcaoSistema.EXCLUIR,
                Map.of("semanaInicio", semanario.getSemanaInicio().toString()),
                null,
                "Remoção de semanário"
        );
    }

    /** Semanários de todas as oficinas, a semana mais recente primeiro e, dentro dela, por grupo. */
    @Transactional(readOnly = true)
    public PaginaDTO<SemanarioResponseDTO> listar(LocalDate semana, Long turmaId, Long oficinaId, String busca,
                                                  int pagina, int tamanho) {
        return listar(semana, turmaId, oficinaId, busca, null, pagina, tamanho);
    }

    /** {@code ano}: ano de trabalho (só as semanas daquele ano); null = todas as semanas. */
    @Transactional(readOnly = true)
    public PaginaDTO<SemanarioResponseDTO> listar(LocalDate semana, Long turmaId, Long oficinaId, String busca,
                                                  Integer ano, int pagina, int tamanho) {
        Sort ordem = Sort.by(Sort.Order.desc("semanaInicio"), Sort.Order.asc("turma.nomeTurma"), Sort.Order.asc("semanarioId"));
        return PaginaDTO.de(semanarioRepository
                .findAll(SemanarioSpecification.comFiltros(semana, turmaId, oficinaId, busca, ano), PageRequest.of(pagina, tamanho, ordem))
                .map(SemanarioResponseDTO::de));
    }

    /**
     * Tela Semanários, modo "Por semana": cada grupo com as oficinas que o atendem e o semanário
     * de cada uma (ou pendente). Entram também semanários da semana cujo vínculo foi desativado
     * depois, para nada enviado sumir da tela.
     */
    @Transactional(readOnly = true)
    public List<SemanaDoGrupoDTO> daSemana(LocalDate semana) {
        LocalDate segunda = semana.with(DayOfWeek.MONDAY);
        Map<String, Semanario> enviados = semanarioRepository.findBySemanaInicio(segunda).stream()
                .collect(Collectors.toMap(s -> chave(s.getTurma(), s.getOficina()), Function.identity(), (a, b) -> a));
        Set<Long> comMaterial = enviados.isEmpty() ? Set.of() : arquivoRepository
                .findByEntidadeTipoAndEntidadeIdInAndCategoriaAndExcluidoEmIsNull(EntidadeArquivo.SEMANARIO,
                        enviados.values().stream().map(Semanario::getSemanarioId).toList(), CategoriaArquivo.MATERIAL_SEMANARIO)
                .stream().map(Arquivo::getEntidadeId).collect(Collectors.toSet());

        // Grupo -> (oficina -> linha); vínculos ativos primeiro, depois os semanários "órfãos".
        Map<Long, Turma> grupos = new LinkedHashMap<>();
        Map<Long, Map<Long, Oficina>> oficinasPorGrupo = new LinkedHashMap<>();
        oficinaTurmaRepository.vinculosComSemanario().forEach(v -> {
            grupos.putIfAbsent(v.getTurma().getTurmaId(), v.getTurma());
            oficinasPorGrupo.computeIfAbsent(v.getTurma().getTurmaId(), k -> new LinkedHashMap<>())
                    .putIfAbsent(v.getOficina().getOficinaId(), v.getOficina());
        });
        enviados.values().forEach(s -> {
            grupos.putIfAbsent(s.getTurma().getTurmaId(), s.getTurma());
            oficinasPorGrupo.computeIfAbsent(s.getTurma().getTurmaId(), k -> new LinkedHashMap<>())
                    .putIfAbsent(s.getOficina().getOficinaId(), s.getOficina());
        });

        return grupos.values().stream()
                .sorted(Comparator.comparing(Turma::getNomeTurma, String.CASE_INSENSITIVE_ORDER))
                .map(turma -> new SemanaDoGrupoDTO(turma.getTurmaId(), turma.getNomeTurma(),
                        oficinasPorGrupo.get(turma.getTurmaId()).values().stream()
                                .sorted(Comparator.comparing(Oficina::getNomeOficina, String.CASE_INSENSITIVE_ORDER))
                                .map(oficina -> {
                                    Semanario s = enviados.get(chave(turma, oficina));
                                    return new OficinaNaSemanaDTO(oficina.getOficinaId(), oficina.getNomeOficina(),
                                            oficina.getOficineiroResponsavel() != null
                                                    ? oficina.getOficineiroResponsavel().getNomeCompleto() : null,
                                            s != null ? SemanarioResponseDTO.de(s) : null,
                                            s != null && comMaterial.contains(s.getSemanarioId()));
                                })
                                .toList()))
                .toList();
    }

    private static String chave(Turma turma, Oficina oficina) {
        return turma.getTurmaId() + ":" + oficina.getOficinaId();
    }

    /** Um semanário (tela de impressão). */
    @Transactional(readOnly = true)
    public SemanarioResponseDTO buscar(Long semanarioId) {
        return semanarioRepository.findComDetalhesBySemanarioId(semanarioId)
                .map(SemanarioResponseDTO::de)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Semanário não encontrado: id " + semanarioId));
    }

    @Transactional(readOnly = true)
    public List<SemanarioResponseDTO> listarPorOficina(Long oficinaId) {
        return semanarioRepository.findByOficina_OficinaIdOrderBySemanaInicioDesc(oficinaId).stream()
                .map(SemanarioResponseDTO::de)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SemanarioResponseDTO> listarDoOficineiroAtual() {
        Long oficineiroId = usuarioAutenticadoService.getUsuarioAtual().getUsuarioId();
        return semanarioRepository.findByOficina_OficineiroResponsavel_UsuarioIdOrderBySemanaInicioDesc(oficineiroId).stream()
                .map(SemanarioResponseDTO::de)
                .toList();
    }

    private OficinaTurma buscarVinculoAtivo(Long oficinaId, Long turmaId) {
        return oficinaTurmaRepository.findByOficina_OficinaIdAndTurma_TurmaIdAndAtivoTrue(oficinaId, turmaId)
                .orElseThrow(() -> new RegraNegocioException("Esta oficina não atende o grupo informado."));
    }

    private Semanario novo(OficinaTurma vinculo, LocalDate segunda) {
        Semanario semanario = new Semanario();
        semanario.setOficina(vinculo.getOficina());
        semanario.setTurma(vinculo.getTurma());
        semanario.setSemanaInicio(segunda);
        return semanario;
    }

    private static String textoOuNulo(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }
}
