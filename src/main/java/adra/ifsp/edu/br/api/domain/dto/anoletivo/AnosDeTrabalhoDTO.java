package adra.ifsp.edu.br.api.domain.dto.anoletivo;

import java.util.List;

/**
 * Anos que a equipe pode escolher no topo do sistema. {@code anoPadrao}: o ano em curso
 * (o seguinte, depois que o Coordenador encerra o ano).
 */
public record AnosDeTrabalhoDTO(int anoPadrao, List<AnoLetivoDTO> anos) {
}
