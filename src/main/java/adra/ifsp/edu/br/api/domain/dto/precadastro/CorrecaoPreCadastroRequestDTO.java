package adra.ifsp.edu.br.api.domain.dto.precadastro;

import adra.ifsp.edu.br.api.domain.dto.comum.EnderecoDTO;
import adra.ifsp.edu.br.api.domain.enums.Sexo;
import adra.ifsp.edu.br.api.domain.validation.ValidCpf;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Correção da inscrição pela equipe durante a avaliação (nome escrito errado, CPF trocado...).
 * Só os dados de identificação e contato: renda, saúde e autorizações são respostas da família
 * e se ajustam na ficha ao aprovar. Mãe, pai e responsável legal só são corrigidos se a família
 * preencheu aquele bloco.
 */
public record CorrecaoPreCadastroRequestDTO(
        @NotBlank(message = "Informe o nome completo do atendido.")
        @Size(max = 180)
        String nomeCompleto,

        @Past(message = "Data de nascimento deve estar no passado.")
        LocalDate dataNascimento,

        @ValidCpf(message = "CPF do atendido inválido.")
        String cpf,

        Sexo sexo,

        @Email(message = "E-mail inválido.")
        @Size(max = 180)
        String email,

        @Valid
        Pessoa mae,

        @Valid
        Pessoa pai,

        @Valid
        Pessoa responsavelLegal,

        @Valid
        EnderecoDTO enderecoFamilia,

        @Valid
        ContatoEmergencia contatoEmergencia
) {

    private static final String TELEFONE = "^$|\\d{10,11}";
    private static final String MENSAGEM_TELEFONE = "Telefone deve ter DDD + número (10 ou 11 dígitos).";

    public record Pessoa(
            @NotBlank(message = "Informe o nome.")
            @Size(max = 180)
            String nomeCompleto,

            @ValidCpf(message = "CPF inválido.")
            String cpf,

            @Past(message = "Data de nascimento deve estar no passado.")
            LocalDate dataNascimento,

            @Pattern(regexp = TELEFONE, message = MENSAGEM_TELEFONE)
            String telefone,

            @Size(max = 60)
            String parentesco
    ) {
    }

    public record ContatoEmergencia(
            @Size(max = 180)
            String nome,

            @Pattern(regexp = TELEFONE, message = MENSAGEM_TELEFONE)
            String telefone
    ) {
    }
}
