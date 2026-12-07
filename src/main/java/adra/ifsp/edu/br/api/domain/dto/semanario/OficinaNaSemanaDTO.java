package adra.ifsp.edu.br.api.domain.dto.semanario;

/**
 * Uma oficina que atende o grupo, na semana: o semanário enviado ou {@code null} (pendente).
 * {@code temMaterial}: o semanário tem PDF para impressão.
 */
public record OficinaNaSemanaDTO(
        Long oficinaId,
        String nomeOficina,
        String nomeOficineiro,
        SemanarioResponseDTO semanario,
        boolean temMaterial
) {
}
