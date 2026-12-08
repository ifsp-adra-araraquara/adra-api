package adra.ifsp.edu.br.api.domain.service;

import adra.ifsp.edu.br.api.domain.dto.responsavel.AssistidoVinculadoDTO;
import adra.ifsp.edu.br.api.domain.dto.responsavel.ResponsavelRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.responsavel.ResponsavelResponseDTO;
import adra.ifsp.edu.br.api.domain.enums.AcaoSistema;
import adra.ifsp.edu.br.api.domain.enums.ModuloSistema;
import adra.ifsp.edu.br.api.domain.mapper.ResponsavelMapper;
import adra.ifsp.edu.br.api.domain.model.Responsavel;
import adra.ifsp.edu.br.api.domain.repository.AssistidoResponsavelRepository;
import adra.ifsp.edu.br.api.domain.repository.MatriculaRepository;
import adra.ifsp.edu.br.api.domain.repository.ResponsavelRepository;
import adra.ifsp.edu.br.api.exception.CpfDuplicadoException;
import adra.ifsp.edu.br.api.exception.EntidadeNaoEncontradaException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class ResponsavelService {

    private final ResponsavelRepository responsavelRepository;
    private final ResponsavelMapper responsavelMapper;
    private final AssistidoResponsavelRepository assistidoResponsavelRepository;
    private final AuditoriaService auditoriaService;
    private final MatriculaRepository matriculaRepository;

    public ResponsavelResponseDTO cadastrar(ResponsavelRequestDTO dto) {
        verificarCpfDisponivel(dto.cpf(), null);

        Responsavel responsavel = responsavelMapper.paraNovaEntidade(dto);
        responsavel = responsavelRepository.save(responsavel);

        auditoriaService.registrar(
                ModuloSistema.RESPONSAVEIS,
                "responsavel",
                responsavel.getResponsavelId(),
                AcaoSistema.CRIAR,
                null,
                Map.of("nomeCompleto", responsavel.getNomeCompleto()),
                "Cadastro de responsavel"
        );

        return responsavelMapper.paraDTO(responsavel);
    }

    @Transactional(readOnly = true)
    public ResponsavelResponseDTO buscarPorId(Long id) {
        return responsavelMapper.paraDTO(buscarEntidadePorId(id));
    }

    @Transactional(readOnly = true)
    public ResponsavelResponseDTO buscarPorCpf(String cpf) {
        Responsavel responsavel = responsavelRepository.findByCpf(cpf)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Responsavel nao encontrado para o CPF informado"));
        return responsavelMapper.paraDTO(responsavel);
    }

    @Transactional(readOnly = true)
    public List<ResponsavelResponseDTO> listar() {
        return listar(null);
    }

    /**
     * Com {@code ano} (ano de trabalho que não é o corrente), só os responsáveis de atendidos
     * matriculados naquele ano, com as contagens do ano. Sem ele, todos, como sempre.
     */
    @Transactional(readOnly = true)
    public List<ResponsavelResponseDTO> listar(Integer ano) {
        // 2 consultas no total: os responsáveis e a contagem agrupada de vínculos.
        List<Object[]> linhas = ano == null
                ? assistidoResponsavelRepository.contarAssistidosPorResponsavel()
                : assistidoResponsavelRepository.contarAssistidosPorResponsavelNoAno(ano);
        Map<Long, long[]> contagens = linhas.stream()
                .collect(Collectors.toMap(
                        linha -> (Long) linha[0],
                        linha -> new long[]{((Number) linha[1]).longValue(), ((Number) linha[2]).longValue()}));
        List<Responsavel> responsaveis = ano == null
                ? responsavelRepository.findAll()
                : responsavelRepository.findAllById(contagens.keySet());
        return responsaveis.stream()
                .map(r -> {
                    long[] c = contagens.getOrDefault(r.getResponsavelId(), new long[]{0, 0});
                    return responsavelMapper.paraDTO(r, (int) c[0], (int) c[1]);
                })
                .collect(Collectors.toList());
    }

    /** Seção "Assistidos vinculados" da ficha do responsável. */
    @Transactional(readOnly = true)
    public List<AssistidoVinculadoDTO> listarAssistidos(Long responsavelId) {
        return listarAssistidos(responsavelId, null);
    }

    /** {@code ano}: ano de trabalho que não é o corrente — só os atendidos matriculados naquele ano. */
    @Transactional(readOnly = true)
    public List<AssistidoVinculadoDTO> listarAssistidos(Long responsavelId, Integer ano) {
        buscarEntidadePorId(responsavelId);
        return assistidoResponsavelRepository.findComAssistidoByResponsavelId(responsavelId).stream()
                .filter(v -> ano == null || matriculaRepository
                        .findByAssistido_AssistidoIdAndAno(v.getAssistido().getAssistidoId(), ano).isPresent())
                .map(v -> new AssistidoVinculadoDTO(
                        v.getAssistido().getAssistidoId(),
                        v.getAssistido().getNomeCompleto(),
                        v.getAssistido().getStatus(),
                        v.getAssistido().getTurma() != null ? v.getAssistido().getTurma().getNomeTurma() : null,
                        v.getParentesco(),
                        v.isResponsavelPrincipal(),
                        v.isContatoEmergencia(),
                        v.isAutorizadoRetirada()))
                .toList();
    }

    public ResponsavelResponseDTO atualizar(Long id, ResponsavelRequestDTO dto) {
        Responsavel responsavel = buscarEntidadePorId(id);

        verificarCpfDisponivel(dto.cpf(), id);

        Map<String, Object> valorAnterior = Map.of(
                "nomeCompleto", responsavel.getNomeCompleto(),
                "telefone", String.valueOf(responsavel.getTelefone())
        );

        responsavelMapper.atualizarEntidade(responsavel, dto);
        responsavel = responsavelRepository.save(responsavel);

        auditoriaService.registrar(
                ModuloSistema.RESPONSAVEIS,
                "responsavel",
                responsavel.getResponsavelId(),
                AcaoSistema.EDITAR,
                valorAnterior,
                Map.of("nomeCompleto", responsavel.getNomeCompleto(), "telefone", String.valueOf(responsavel.getTelefone())),
                "Atualizacao de dados cadastrais"
        );

        return responsavelMapper.paraDTO(responsavel);
    }

    private void verificarCpfDisponivel(String cpf, Long idEmEdicao) {
        if (!StringUtils.hasText(cpf)) {
            return;
        }
        responsavelRepository.findByCpf(cpf)
                .filter(outro -> !outro.getResponsavelId().equals(idEmEdicao))
                .ifPresent(outro -> {
                    throw new CpfDuplicadoException(responsavelMapper.paraDTO(outro));
                });
    }

    Responsavel buscarEntidadePorId(Long id) {
        return responsavelRepository.findById(id)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Responsavel nao encontrado: id " + id));
    }
}