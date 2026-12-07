package adra.ifsp.edu.br.api.domain.dto.anoletivo;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

public record AnoLetivoRequestDTO(
        @NotNull(message = "Informe o início do ano letivo.")
        LocalDate inicio,

        @NotNull(message = "Informe o fim do ano letivo.")
        LocalDate fim
) {
}
