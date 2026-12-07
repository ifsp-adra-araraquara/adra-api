package adra.ifsp.edu.br.api.domain.service;

import adra.ifsp.edu.br.api.domain.dto.comum.EnderecoDTO;
import adra.ifsp.edu.br.api.domain.dto.precadastro.CorrecaoPreCadastroRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.precadastro.CorrecaoPreCadastroRequestDTO.ContatoEmergencia;
import adra.ifsp.edu.br.api.domain.dto.precadastro.CorrecaoPreCadastroRequestDTO.Pessoa;
import adra.ifsp.edu.br.api.domain.dto.precadastro.PreCadastroDadosDTO;
import adra.ifsp.edu.br.api.domain.dto.precadastro.PreCadastroDadosDTO.Mae;
import adra.ifsp.edu.br.api.domain.dto.precadastro.PreCadastroDadosDTO.Pai;
import adra.ifsp.edu.br.api.domain.dto.precadastro.PreCadastroDadosDTO.ResponsavelLegal;
import adra.ifsp.edu.br.api.domain.dto.precadastro.PreCadastroDadosDTO.Saude;
import adra.ifsp.edu.br.api.domain.model.PreCadastro;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Aplica na inscrição a correção feita pela equipe na avaliação. Só troca o que veio
 * diferente e devolve o que mudou (rótulos, para a auditoria). O resto do que a família
 * respondeu (renda, escolaridade, saúde, autorizações) fica como foi enviado.
 */
final class CorrecaoDaInscricao {

    private CorrecaoDaInscricao() {
    }

    static List<String> aplicar(PreCadastro registro, CorrecaoPreCadastroRequestDTO correcao) {
        List<String> alterados = new ArrayList<>();

        String nome = correcao.nomeCompleto().trim();
        if (!nome.equals(registro.getNomeCompleto())) {
            registro.setNomeCompleto(nome);
            alterados.add("Nome do atendido");
        }
        if (correcao.dataNascimento() != null && !correcao.dataNascimento().equals(registro.getDataNascimento())) {
            registro.setDataNascimento(correcao.dataNascimento());
            alterados.add("Data de nascimento");
        }
        String cpf = texto(correcao.cpf());
        if (cpf == null && registro.getCpf() != null) {
            throw new RegraNegocioException("Informe o CPF do atendido.");
        }
        if (!Objects.equals(cpf, registro.getCpf())) {
            registro.setCpf(cpf);
            alterados.add("CPF do atendido");
        }
        if (correcao.sexo() != null && correcao.sexo() != registro.getSexo()) {
            registro.setSexo(correcao.sexo());
            alterados.add("Sexo");
        }
        String email = texto(correcao.email());
        if (!Objects.equals(email, registro.getEmail())) {
            registro.setEmail(email);
            alterados.add("E-mail");
        }

        PreCadastroDadosDTO dados = registro.getDados();
        Mae mae = corrigirMae(dados.mae(), correcao.mae(), alterados);
        Pai pai = corrigirPai(dados.pai(), correcao.pai(), alterados);
        ResponsavelLegal legal = corrigirLegal(dados.responsavelLegal(), correcao.responsavelLegal(), mae == null, alterados);
        EnderecoDTO endereco = corrigirEndereco(dados.enderecoFamilia(), correcao.enderecoFamilia(), alterados);
        Saude saude = corrigirContato(dados.saude(), correcao.contatoEmergencia(), alterados);

        PreCadastroDadosDTO corrigidos = new PreCadastroDadosDTO(dados.termos(), dados.crianca(), mae, pai, legal,
                endereco, dados.transferencia(), saude, dados.autorizacoes());
        if (!corrigidos.equals(dados)) {
            registro.setDados(corrigidos);
            // Nome e telefone de contato que aparecem na lista (mãe, ou o responsável legal).
            if (mae != null) {
                registro.setResponsavelNome(mae.nomeCompleto());
                registro.setResponsavelTelefone(mae.telefone());
            } else if (legal != null) {
                registro.setResponsavelNome(legal.nomeCompleto());
                registro.setResponsavelTelefone(legal.telefone());
            }
        }
        return alterados;
    }

    private static Mae corrigirMae(Mae atual, Pessoa correcao, List<String> alterados) {
        if (atual == null || correcao == null) {
            return atual;
        }
        String cpf = obrigatorio(correcao.cpf(), "Informe o CPF da mãe.");
        String telefone = obrigatorio(correcao.telefone(), "Informe o telefone da mãe.");
        Mae nova = new Mae(correcao.nomeCompleto().trim(),
                correcao.dataNascimento() != null ? correcao.dataNascimento() : atual.dataNascimento(),
                cpf, atual.escolaridade(), atual.estadoCivil(), atual.estadoCivilOutro(), atual.profissao(),
                atual.renda(), telefone);
        Mae comparavel = new Mae(texto(atual.nomeCompleto()), atual.dataNascimento(), texto(atual.cpf()),
                atual.escolaridade(), atual.estadoCivil(), atual.estadoCivilOutro(), atual.profissao(), atual.renda(),
                texto(atual.telefone()));
        return trocou(atual, comparavel, nova, "Mãe", alterados);
    }

    private static Pai corrigirPai(Pai atual, Pessoa correcao, List<String> alterados) {
        if (atual == null || correcao == null) {
            return atual;
        }
        Pai novo = new Pai(correcao.nomeCompleto().trim(), texto(correcao.cpf()), atual.profissao(), atual.renda(),
                texto(correcao.telefone()));
        Pai comparavel = new Pai(texto(atual.nomeCompleto()), texto(atual.cpf()), atual.profissao(), atual.renda(),
                texto(atual.telefone()));
        return trocou(atual, comparavel, novo, "Pai", alterados);
    }

    private static ResponsavelLegal corrigirLegal(ResponsavelLegal atual, Pessoa correcao, boolean semMae,
                                                  List<String> alterados) {
        if (atual == null || correcao == null) {
            return atual;
        }
        String parentesco = obrigatorio(correcao.parentesco(), "Informe o parentesco do responsável legal.");
        String telefone = obrigatorio(correcao.telefone(), "Informe o telefone do responsável legal.");
        String cpf = semMae
                ? obrigatorio(correcao.cpf(), "Informe o CPF do responsável legal.")
                : texto(correcao.cpf());
        ResponsavelLegal novo = new ResponsavelLegal(correcao.nomeCompleto().trim(), parentesco, cpf, telefone);
        ResponsavelLegal comparavel = new ResponsavelLegal(texto(atual.nomeCompleto()), texto(atual.parentesco()),
                texto(atual.cpf()), texto(atual.telefone()));
        return trocou(atual, comparavel, novo, "Responsável legal", alterados);
    }

    private static EnderecoDTO corrigirEndereco(EnderecoDTO atual, EnderecoDTO correcao, List<String> alterados) {
        if (correcao == null) {
            return atual;
        }
        String rua = obrigatorio(correcao.logradouro(), "Informe a rua do endereço da família.");
        EnderecoDTO novo = new EnderecoDTO(rua, texto(correcao.numero()), texto(correcao.bairro()),
                texto(correcao.pontoReferencia()));
        EnderecoDTO comparavel = atual == null ? null : new EnderecoDTO(texto(atual.logradouro()), texto(atual.numero()),
                texto(atual.bairro()), texto(atual.pontoReferencia()));
        if (novo.equals(comparavel)) {
            return atual;
        }
        alterados.add("Endereço da família");
        return novo;
    }

    private static Saude corrigirContato(Saude atual, ContatoEmergencia correcao, List<String> alterados) {
        if (atual == null || correcao == null) {
            return atual;
        }
        String nome = obrigatorio(correcao.nome(), "Informe quem acionar em caso de adoecimento.");
        String telefone = obrigatorio(correcao.telefone(), "Informe o telefone de quem acionar em caso de adoecimento.");
        Saude nova = new Saude(atual.possuiProblema(), atual.descricao(), nome, telefone);
        Saude comparavel = new Saude(atual.possuiProblema(), atual.descricao(), texto(atual.contatoEmergenciaNome()),
                texto(atual.contatoEmergenciaTelefone()));
        return trocou(atual, comparavel, nova, "Contato em caso de adoecimento", alterados);
    }

    /** {@code comparavel}: o atual sem espaços nem "" (o formulário público grava "" nos campos em branco). */
    private static <T> T trocou(T atual, T comparavel, T novo, String rotulo, List<String> alterados) {
        if (novo.equals(comparavel)) {
            return atual;
        }
        alterados.add(rotulo);
        return novo;
    }

    private static String obrigatorio(String valor, String mensagem) {
        String texto = texto(valor);
        if (texto == null) {
            throw new RegraNegocioException(mensagem);
        }
        return texto;
    }

    private static String texto(String valor) {
        return StringUtils.hasText(valor) ? valor.trim() : null;
    }
}
