package adra.ifsp.edu.br.api.domain.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import adra.ifsp.edu.br.api.domain.dto.matricula.InscricaoAbertaDTO;
import adra.ifsp.edu.br.api.domain.dto.matricula.PeriodoMatriculaDTO;
import adra.ifsp.edu.br.api.domain.dto.matricula.PeriodoMatriculaRequestDTO;
import adra.ifsp.edu.br.api.domain.enums.AcaoSistema;
import adra.ifsp.edu.br.api.domain.enums.ModuloSistema;
import adra.ifsp.edu.br.api.domain.model.PeriodoMatricula;
import adra.ifsp.edu.br.api.domain.repository.EncerramentoAnoRepository;
import adra.ifsp.edu.br.api.domain.repository.PeriodoMatriculaRepository;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;
import lombok.RequiredArgsConstructor;

/**
 * Período de matrícula: decide se o link público recebe inscrições hoje e de que ano elas são.
 * Sem período aberto, o link fica encerrado: mostra o aviso e recusa o envio.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PeriodoMatriculaService {

    private final PeriodoMatriculaRepository repository;
    private final UsuarioAutenticadoService usuarioAutenticadoService;
    private final AuditoriaService auditoriaService;
    private final EncerramentoAnoRepository encerramentoRepository;

    static final String MENSAGEM_ENCERRADO =
            "As inscrições estão encerradas. Procure a ADRA para saber quando abrem de novo.";

    @Transactional(readOnly = true)
    public InscricaoAbertaDTO inscricaoDeHoje() {
        LocalDate hoje = LocalDate.now();
        return repository.findAbertoEm(hoje)
                .map(periodo -> new InscricaoAbertaDTO(periodo.getAno(), true, periodo.getFim(), null))
                .orElseGet(() -> {
                    // Encerrado: o ano de referência da equipe é o corrente, ou o seguinte se o corrente já foi encerrado.
                    int ano = encerramentoRepository.existsById(hoje.getYear()) ? hoje.getYear() + 1 : hoje.getYear();
                    LocalDate abreEm = repository.findFirstByInicioAfterOrderByInicioAsc(hoje)
                            .map(PeriodoMatricula::getInicio).orElse(null);
                    return new InscricaoAbertaDTO(ano, false, null, abreEm);
                });
    }

    /** Ano gravado no pré-cadastro enviado hoje; fora do período, recusa o envio. */
    @Transactional(readOnly = true)
    public int anoDaInscricaoAberta() {
        return repository.findAbertoEm(LocalDate.now())
                .map(PeriodoMatricula::getAno)
                .orElseThrow(() -> new RegraNegocioException(MENSAGEM_ENCERRADO));
    }

    @Transactional(readOnly = true)
    public List<PeriodoMatriculaDTO> listar() {
        LocalDate hoje = LocalDate.now();
        return repository.findAllByOrderByAnoDesc().stream().map(p -> PeriodoMatriculaDTO.de(p, hoje)).toList();
    }

    /** Abre (ou ajusta) o período do ano. Só para o ano corrente ou os seguintes. */
    public PeriodoMatriculaDTO salvar(int ano, PeriodoMatriculaRequestDTO dto) {
        LocalDate hoje = LocalDate.now();
        if (ano < hoje.getYear()) {
            throw new RegraNegocioException("Só é possível abrir matrícula para " + hoje.getYear() + " ou anos seguintes.");
        }
        if (ano > hoje.getYear() + 1) {
            throw new RegraNegocioException("Abra a matrícula de " + ano + " a partir de " + (ano - 1) + ".");
        }
        if (encerramentoRepository.existsById(ano)) {
            throw new RegraNegocioException("O ano " + ano + " já foi encerrado.");
        }
        if (dto.fim() != null && dto.fim().isBefore(dto.inicio())) {
            throw new RegraNegocioException("O fim das inscrições não pode ser antes do início.");
        }

        PeriodoMatricula periodo = repository.findById(ano).orElseGet(() -> new PeriodoMatricula(ano));
        Map<String, Object> antes = periodo.getInicio() == null ? null : datas(periodo);
        periodo.setInicio(dto.inicio());
        periodo.setFim(dto.fim());
        periodo.setAlteradoPor(usuarioAutenticadoService.getUsuarioAtual());
        repository.save(periodo);

        auditoriaService.registrar(ModuloSistema.PRE_CADASTRO, "periodo_matricula", (long) ano,
                antes == null ? AcaoSistema.CRIAR : AcaoSistema.EDITAR, antes, datas(periodo),
                "Período de matrícula " + ano);
        return PeriodoMatriculaDTO.de(periodo, hoje);
    }

    /** "Encerrar agora": o link para de receber inscrições hoje mesmo, sem esperar a data de fim. */
    public PeriodoMatriculaDTO encerrar(int ano) {
        LocalDate hoje = LocalDate.now();
        PeriodoMatricula periodo = repository.findById(ano)
                .orElseThrow(() -> new RegraNegocioException("Não há período de matrícula de " + ano + "."));
        if (!periodo.abertoEm(hoje)) {
            throw new RegraNegocioException("As inscrições de " + ano + " não estão abertas.");
        }
        Map<String, Object> antes = datas(periodo);
        periodo.encerrarEm(hoje);
        periodo.setAlteradoPor(usuarioAutenticadoService.getUsuarioAtual());
        repository.save(periodo);

        auditoriaService.registrar(ModuloSistema.PRE_CADASTRO, "periodo_matricula", (long) ano,
                AcaoSistema.EDITAR, antes, datas(periodo), "Inscrições de " + ano + " encerradas");
        return PeriodoMatriculaDTO.de(periodo, hoje);
    }

    private static Map<String, Object> datas(PeriodoMatricula periodo) {
        Map<String, Object> valores = new HashMap<>();
        valores.put("inicio", periodo.getInicio().toString());
        valores.put("fim", periodo.getFim() == null ? null : periodo.getFim().toString());
        return valores;
    }
}
