package adra.ifsp.edu.br.api.domain.service;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import adra.ifsp.edu.br.api.config.CacheConfig;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnoLetivoDTO;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnoLetivoRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnosDeTrabalhoDTO;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.PeriodoLetivo;
import adra.ifsp.edu.br.api.domain.enums.AcaoSistema;
import adra.ifsp.edu.br.api.domain.enums.ModuloSistema;
import adra.ifsp.edu.br.api.domain.model.AnoLetivo;
import adra.ifsp.edu.br.api.domain.repository.AnoLetivoRepository;
import adra.ifsp.edu.br.api.domain.repository.ChamadaRepository;
import adra.ifsp.edu.br.api.domain.repository.EncerramentoAnoRepository;
import adra.ifsp.edu.br.api.domain.repository.MatriculaRepository;
import adra.ifsp.edu.br.api.domain.repository.PeriodoMatriculaRepository;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;
import lombok.RequiredArgsConstructor;

/**
 * Ano letivo: o período de atividades de cada ano, que o Coordenador define (ex.: 2027 de 01/02
 * a 17/12). Fora dele não há chamada (ver {@link DiasDeChamadaService}). Ano sem configuração vale
 * de 01/01 a 31/12 — o comportamento de antes desta tabela existir.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AnoLetivoService {

    private final AnoLetivoRepository repository;
    private final EncerramentoAnoRepository encerramentoRepository;
    private final ChamadaRepository chamadaRepository;
    private final MatriculaRepository matriculaRepository;
    private final PeriodoMatriculaRepository periodoMatriculaRepository;
    private final MatriculaService matriculaService;
    private final UsuarioAutenticadoService usuarioAutenticadoService;
    private final AuditoriaService auditoriaService;

    /** Período do ano (nunca null): o configurado ou, sem configuração, o ano civil. */
    @Cacheable(CacheConfig.CALENDARIO)
    @Transactional(readOnly = true)
    public PeriodoLetivo periodoDe(int ano) {
        return repository.findById(ano)
                .map(a -> new PeriodoLetivo(ano, a.getInicio(), a.getFim(), true))
                .orElseGet(() -> PeriodoLetivo.civil(ano));
    }

    /**
     * Anos que a equipe escolhe no topo do sistema: os que têm matrícula, o corrente, o padrão
     * (o seguinte depois do encerramento), o seguinte quando já tem matrícula ou período de
     * matrícula, e os que têm ano letivo definido.
     */
    @Transactional(readOnly = true)
    public AnosDeTrabalhoDTO anosDeTrabalho() {
        int corrente = matriculaService.anoCorrente();
        int padrao = matriculaService.anoParaNovoCadastro();
        Set<Integer> anos = new TreeSet<>(matriculaRepository.anosComMatricula());
        anos.add(corrente);
        anos.add(padrao);
        if (periodoMatriculaRepository.existsById(corrente + 1)) {
            anos.add(corrente + 1);
        }
        Map<Integer, AnoLetivo> configurados = new HashMap<>();
        repository.findAll().forEach(a -> configurados.put(a.getAno(), a));
        anos.addAll(configurados.keySet());
        List<AnoLetivoDTO> lista = anos.stream()
                .sorted((a, b) -> b - a)
                .map(ano -> AnoLetivoDTO.de(paraPeriodo(ano, configurados.get(ano)), encerramentoRepository.existsById(ano)))
                .toList();
        return new AnosDeTrabalhoDTO(padrao, lista);
    }

    /** Define (ou ajusta) o ano letivo. Só o ano corrente ou o seguinte, e sem tirar chamadas já lançadas do período. */
    @CacheEvict(cacheNames = {CacheConfig.CALENDARIO, CacheConfig.PAINEL}, allEntries = true)
    public AnoLetivoDTO salvar(int ano, AnoLetivoRequestDTO dto) {
        validarAnoEditavel(ano);
        LocalDate inicio = dto.inicio();
        LocalDate fim = dto.fim();
        if (inicio.getYear() != ano || fim.getYear() != ano) {
            throw new RegraNegocioException("O início e o fim do ano letivo precisam ser datas de " + ano + ".");
        }
        if (!fim.isAfter(inicio)) {
            throw new RegraNegocioException("O fim do ano letivo precisa ser depois do início.");
        }
        // Nenhuma chamada já lançada pode ficar fora do ano letivo (ela continuaria valendo, mas sem poder editar).
        long antes = chamadaRepository.countByDataChamadaBetween(LocalDate.of(ano, 1, 1), inicio.minusDays(1));
        long depois = chamadaRepository.countByDataChamadaBetween(fim.plusDays(1), LocalDate.of(ano, 12, 31));
        if (antes + depois > 0) {
            throw new RegraNegocioException("Há " + (antes + depois) + (antes + depois == 1 ? " chamada lançada" : " chamadas lançadas")
                    + " em " + ano + " fora desse período. Ajuste as datas para incluí-las.");
        }

        AnoLetivo anoLetivo = repository.findById(ano).orElseGet(() -> new AnoLetivo(ano));
        Map<String, Object> anterior = anoLetivo.getInicio() == null ? null : datas(anoLetivo);
        anoLetivo.setInicio(inicio);
        anoLetivo.setFim(fim);
        anoLetivo.setAlteradoPor(usuarioAutenticadoService.getUsuarioAtual());
        repository.save(anoLetivo);

        auditoriaService.registrar(ModuloSistema.AULAS, "ano_letivo", (long) ano,
                anterior == null ? AcaoSistema.CRIAR : AcaoSistema.EDITAR, anterior, datas(anoLetivo),
                "Ano letivo " + ano);
        return AnoLetivoDTO.de(paraPeriodo(ano, anoLetivo), false);
    }

    /** Tira a configuração: o ano volta a valer de 01/01 a 31/12. */
    @CacheEvict(cacheNames = {CacheConfig.CALENDARIO, CacheConfig.PAINEL}, allEntries = true)
    public AnoLetivoDTO remover(int ano) {
        validarAnoEditavel(ano);
        AnoLetivo anoLetivo = repository.findById(ano)
                .orElseThrow(() -> new RegraNegocioException("O ano letivo de " + ano + " não foi definido."));
        Map<String, Object> anterior = datas(anoLetivo);
        repository.delete(anoLetivo);

        auditoriaService.registrar(ModuloSistema.AULAS, "ano_letivo", (long) ano, AcaoSistema.EXCLUIR, anterior,
                null, "Ano letivo " + ano + " removido (volta ao ano inteiro)");
        return AnoLetivoDTO.de(PeriodoLetivo.civil(ano), false);
    }

    private void validarAnoEditavel(int ano) {
        int corrente = matriculaService.anoCorrente();
        if (ano < corrente || ano > corrente + 1) {
            throw new RegraNegocioException("Só é possível definir o ano letivo de " + corrente + " ou " + (corrente + 1) + ".");
        }
        if (encerramentoRepository.existsById(ano)) {
            throw new RegraNegocioException("O ano " + ano + " já foi encerrado.");
        }
    }

    private static PeriodoLetivo paraPeriodo(int ano, AnoLetivo anoLetivo) {
        return anoLetivo == null ? PeriodoLetivo.civil(ano)
                : new PeriodoLetivo(ano, anoLetivo.getInicio(), anoLetivo.getFim(), true);
    }

    private static Map<String, Object> datas(AnoLetivo anoLetivo) {
        Map<String, Object> valores = new HashMap<>();
        valores.put("inicio", anoLetivo.getInicio().toString());
        valores.put("fim", anoLetivo.getFim().toString());
        return valores;
    }
}
