package adra.ifsp.edu.br.api.domain.service;

import adra.ifsp.edu.br.api.domain.dto.anoletivo.PeriodoLetivo;
import adra.ifsp.edu.br.api.domain.model.ExcecaoCalendario;
import adra.ifsp.edu.br.api.domain.model.Turma;
import adra.ifsp.edu.br.api.domain.repository.ExcecaoCalendarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Em quais dias um grupo tem chamada: os dias da semana do grupo (turma_dia_semana),
 * dentro do ano letivo (ano_letivo; sem configuração, o ano inteiro), menos feriados
 * nacionais e dias sem atividade do calendário (excecao_calendario).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DiasDeChamadaService {

    private static final String FERIADO_NACIONAL = "Feriado nacional";
    private static final String DIA_SEM_CHAMADA = "Dia sem chamada no calendário";
    public static final String FORA_DO_ANO_LETIVO = "Fora do ano letivo";

    private final ExcecaoCalendarioRepository excecaoCalendarioRepository;
    private final AnoLetivoService anoLetivoService;

    public boolean temChamadaNoDia(Turma turma, LocalDate data) {
        return turma.getDiasDaSemana() != null && turma.getDiasDaSemana().contains(data.getDayOfWeek());
    }

    /** Por que o dia não tem chamada (fora do ano letivo, feriado ou calendário); null quando tem. */
    public String motivoSemChamada(LocalDate data) {
        if (!anoLetivoService.periodoDe(data.getYear()).contem(data)) {
            return FORA_DO_ANO_LETIVO;
        }
        if (FeriadosNacionais.ehFeriado(data)) {
            return FERIADO_NACIONAL;
        }
        return excecaoCalendarioRepository.findByDataExcecao(data)
                .map(DiasDeChamadaService::descricao)
                .orElse(null);
    }

    /** Dias sem chamada no período (inclusive), com o motivo de cada um. */
    public Map<LocalDate, String> diasSemChamada(LocalDate inicio, LocalDate fim) {
        Map<LocalDate, String> dias = new HashMap<>();
        // Fora do ano letivo vem primeiro: é o motivo que vale nesses dias.
        for (int ano = inicio.getYear(); ano <= fim.getYear(); ano++) {
            PeriodoLetivo periodo = anoLetivoService.periodoDe(ano);
            if (!periodo.configurado()) continue;
            LocalDate primeiro = inicio.isAfter(LocalDate.of(ano, 1, 1)) ? inicio : LocalDate.of(ano, 1, 1);
            LocalDate ultimo = fim.isBefore(LocalDate.of(ano, 12, 31)) ? fim : LocalDate.of(ano, 12, 31);
            for (LocalDate dia = primeiro; !dia.isAfter(ultimo); dia = dia.plusDays(1)) {
                if (!periodo.contem(dia)) dias.put(dia, FORA_DO_ANO_LETIVO);
            }
        }
        FeriadosNacionais.entre(inicio, fim).forEach(data -> dias.putIfAbsent(data, FERIADO_NACIONAL));
        excecaoCalendarioRepository.findByDataExcecaoBetween(inicio, fim)
                .forEach(excecao -> dias.putIfAbsent(excecao.getDataExcecao(), descricao(excecao)));
        return dias;
    }

    private static String descricao(ExcecaoCalendario excecao) {
        return excecao.getDescricao() != null && !excecao.getDescricao().isBlank()
                ? excecao.getDescricao()
                : DIA_SEM_CHAMADA;
    }
}
