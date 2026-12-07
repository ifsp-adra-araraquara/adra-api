package adra.ifsp.edu.br.api.domain.dto.semanario;

import java.util.List;

/** Tela Semanários, modo "Por semana": um grupo e o semanário de cada oficina dele. */
public record SemanaDoGrupoDTO(
        Long turmaId,
        String nomeTurma,
        List<OficinaNaSemanaDTO> oficinas
) {
}
