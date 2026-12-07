package adra.ifsp.edu.br.api.domain.dto.precadastro;

import jakarta.validation.constraints.NotNull;

/** "É a mesma pessoa": a ficha antiga, sem CPF, que recebe o CPF da inscrição. */
public record VincularFichaRequestDTO(
        @NotNull(message = "Informe a ficha do atendido.")
        Long assistidoId
) {
}
