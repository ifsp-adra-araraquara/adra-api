package adra.ifsp.edu.br.api.domain.service;

import adra.ifsp.edu.br.api.config.CacheConfig;
import adra.ifsp.edu.br.api.domain.dto.precadastro.DesfazerAprovacaoPreviaDTO;
import adra.ifsp.edu.br.api.domain.dto.precadastro.PreCadastroResponseDTO;
import adra.ifsp.edu.br.api.domain.enums.AcaoSistema;
import adra.ifsp.edu.br.api.domain.enums.ModuloSistema;
import adra.ifsp.edu.br.api.domain.enums.StatusPreCadastro;
import adra.ifsp.edu.br.api.domain.model.PreCadastro;
import adra.ifsp.edu.br.api.domain.repository.EncerramentoAnoRepository;
import adra.ifsp.edu.br.api.domain.repository.PreCadastroRepository;
import adra.ifsp.edu.br.api.exception.EntidadeNaoEncontradaException;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Desfazer aprovação" (aprovado por engano): a inscrição volta para a lista de espera e o que a
 * aprovação criou sai do sistema. Só vale enquanto o atendido não tem nenhum histórico — sem
 * presença, registro disciplinar, pedido de desligamento ou documento a mais. Com histórico, a
 * saída é o desligamento, que preserva tudo.
 *
 * <p>Família nova (a ficha nasceu desta aprovação): sai a ficha, a matrícula, os vínculos e os
 * responsáveis criados junto, se não forem de mais ninguém. Rematrícula (ficha que já existia): sai
 * só a matrícula do ano, e só se ela ainda não é a matrícula em curso.</p>
 *
 * <p>Nada é apagado sem conferência: as tabelas de presença, desligamento e histórico apagam em
 * cascata junto com a ficha, por isso a conferência é explícita e vem antes de qualquer alteração.
 * Os documentos enviados pela família não são apagados: voltam para a inscrição.</p>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DesfazerAprovacaoService {

    private final PreCadastroRepository preCadastroRepository;
    private final EncerramentoAnoRepository encerramentoAnoRepository;
    private final PreCadastroService preCadastroService;
    private final UsuarioAutenticadoService usuarioAutenticadoService;
    private final AuditoriaService auditoriaService;
    private final JdbcTemplate jdbc;

    /** O que a aprovação deixou no sistema e que vai ser desfeito. */
    private record Aprovacao(PreCadastro registro, long assistidoId, String nomeAtendido, long matriculaId, int ano,
                             boolean fichaNova) {
    }

    /** Para a tela: se dá para desfazer, o que acontece com a ficha e, se não der, o porquê. */
    @Transactional(readOnly = true)
    public DesfazerAprovacaoPreviaDTO previa(Long preCadastroId) {
        try {
            Aprovacao aprovacao = conferir(buscar(preCadastroId));
            return new DesfazerAprovacaoPreviaDTO(true, aprovacao.fichaNova(), aprovacao.nomeAtendido(), null);
        } catch (RegraNegocioException e) {
            return new DesfazerAprovacaoPreviaDTO(false, false, null, e.getMessage());
        }
    }

    @CacheEvict(cacheNames = {CacheConfig.ESTRUTURA, CacheConfig.PAINEL, CacheConfig.FOTOS_PERFIL,
            CacheConfig.URLS_ARQUIVO}, allEntries = true)
    public PreCadastroResponseDTO desfazer(Long preCadastroId) {
        PreCadastro registro = buscar(preCadastroId);
        Aprovacao aprovacao = conferir(registro);

        devolverDocumentos(aprovacao);

        // A inscrição solta a ficha antes de a ficha sair (pre_cadastro.assistido_id não apaga em cascata).
        registro.setStatus(StatusPreCadastro.LISTA_ESPERA);
        registro.setAssistidoId(null);
        registro.setRevisadoPor(usuarioAutenticadoService.getUsuarioAtual());
        registro.setRevisadoEm(OffsetDateTime.now());
        preCadastroRepository.saveAndFlush(registro);

        int responsaveisRemovidos = 0;
        if (aprovacao.fichaNova()) {
            responsaveisRemovidos = removerFichaNova(aprovacao);
        } else {
            // Só o que é da matrícula desfeita: o vínculo com o grupo do ano e a própria matrícula.
            jdbc.update("delete from adra.turma_aluno where matricula_id = ?", aprovacao.matriculaId());
            jdbc.update("delete from adra.matricula where matricula_id = ?", aprovacao.matriculaId());
        }

        Map<String, Object> depois = new LinkedHashMap<>();
        depois.put("status", "LISTA_ESPERA");
        depois.put("fichaRemovida", aprovacao.fichaNova());
        depois.put("matriculaRemovida", aprovacao.ano());
        depois.put("responsaveisRemovidos", responsaveisRemovidos);
        auditoriaService.registrar(ModuloSistema.PRE_CADASTRO, "pre_cadastro", preCadastroId, AcaoSistema.EDITAR,
                Map.of("status", "CONVERTIDO", "assistidoId", aprovacao.assistidoId()), depois,
                "Aprovação desfeita: inscrição voltou para a lista de espera");
        auditoriaService.registrar(ModuloSistema.ASSISTIDOS, "assistido", aprovacao.assistidoId(),
                aprovacao.fichaNova() ? AcaoSistema.EXCLUIR : AcaoSistema.EDITAR,
                Map.of("nomeCompleto", aprovacao.nomeAtendido(), "matriculaAno", aprovacao.ano()),
                Map.of("preCadastroId", preCadastroId),
                aprovacao.fichaNova() ? "Cadastro desfeito: aprovação por engano"
                        : "Matrícula " + aprovacao.ano() + " desfeita: rematrícula por engano");
        return preCadastroService.buscarDetalhe(preCadastroId);
    }

    /** Todas as travas. Lança {@link RegraNegocioException} com a orientação para a equipe. */
    private Aprovacao conferir(PreCadastro registro) {
        if (registro.getStatus() != StatusPreCadastro.CONVERTIDO || registro.getAssistidoId() == null) {
            throw new RegraNegocioException("Só uma inscrição aprovada pode ter a aprovação desfeita.");
        }
        long assistidoId = registro.getAssistidoId();
        int ano = registro.getAnoReferencia();
        Map<String, Object> ficha = jdbc.queryForList("""
                select a.nome_completo, a.status, a.criado_em >= p.criado_em as nasceu_depois,
                       a.matricula_atual_id, atual.status as status_atual
                from adra.assistido a
                join adra.pre_cadastro p on p.pre_cadastro_id = ?
                left join adra.matricula atual on atual.matricula_id = a.matricula_atual_id
                where a.assistido_id = ?
                """, registro.getPreCadastroId(), assistidoId).stream().findFirst()
                .orElseThrow(() -> new RegraNegocioException("A ficha criada por esta inscrição não existe mais."));
        String nome = (String) ficha.get("nome_completo");

        List<Long> matriculas = jdbc.queryForList("""
                select matricula_id from adra.matricula
                where assistido_id = ? and ano = ? and pre_cadastro_id = ?
                """, Long.class, assistidoId, ano, registro.getPreCadastroId());
        if (matriculas.isEmpty()) {
            throw new RegraNegocioException("A matrícula de " + ano + " de " + nome
                    + " não foi aberta por esta inscrição. Ajuste pela ficha do atendido.");
        }
        long matriculaId = matriculas.getFirst();
        if (encerramentoAnoRepository.existsById(ano)) {
            throw new RegraNegocioException("O ano " + ano + " já foi encerrado: a matrícula faz parte do histórico.");
        }

        int outrasMatriculas = contar("select count(*) from adra.matricula where assistido_id = ? and matricula_id <> ?",
                assistidoId, matriculaId);
        boolean fichaNova = outrasMatriculas == 0 && Boolean.TRUE.equals(ficha.get("nasceu_depois"));

        if (fichaNova) {
            conferirSemHistorico(assistidoId, nome);
            int outrosDocumentos = contar("""
                    select count(*) from adra.arquivo
                    where entidade_tipo = 'ASSISTIDO' and entidade_id = ? and excluido_em is null
                      and not (categoria = 'FOTO_PERFIL'
                               or (matricula_id = ? and categoria in ('DOCUMENTO_IDENTIDADE', 'DECLARACAO_RESIDENCIA')))
                    """, assistidoId, matriculaId);
            if (outrosDocumentos > 0) {
                throw new RegraNegocioException("A ficha de " + nome + " já tem documentos anexados pela equipe. "
                        + "Para tirar o atendido, use o pedido de desligamento.");
            }
        } else {
            Object atualId = ficha.get("matricula_atual_id");
            if (atualId != null && ((Number) atualId).longValue() == matriculaId) {
                throw new RegraNegocioException("A matrícula " + ano + " de " + nome + " já está em curso. "
                        + "Para tirar o atendido, use o pedido de desligamento.");
            }
            if ("DESLIGADA".equals(ficha.get("status_atual")) && "ATIVO".equals(ficha.get("status"))) {
                throw new RegraNegocioException(nome + " voltou a ser atendido(a) nesta rematrícula e isso não dá "
                        + "para desfazer aqui. Use o pedido de desligamento.");
            }
            conferirSemHistoricoNoAno(assistidoId, ano, nome);
        }
        int documentosDesconhecidos = contar("""
                select count(*) from adra.arquivo
                where matricula_id = ? and excluido_em is null
                  and not ((entidade_tipo = 'ASSISTIDO' and categoria in ('DOCUMENTO_IDENTIDADE', 'DECLARACAO_RESIDENCIA'))
                           or (entidade_tipo = 'RESPONSAVEL' and categoria = 'DOCUMENTO_IDENTIDADE'))
                """, matriculaId);
        if (documentosDesconhecidos > 0) {
            throw new RegraNegocioException("A matrícula " + ano + " de " + nome + " já tem outros documentos. "
                    + "Para tirar o atendido, use o pedido de desligamento.");
        }
        return new Aprovacao(registro, assistidoId, nome, matriculaId, ano, fichaNova);
    }

    /** Ficha nova: qualquer registro de acompanhamento impede apagar. */
    private void conferirSemHistorico(long assistidoId, String nome) {
        if (contar("select count(*) from adra.presenca where assistido_id = ?", assistidoId) > 0) {
            throw comHistorico(nome, "já tem presença registrada");
        }
        if (contar("select count(*) from adra.registro_disciplinar where assistido_id = ?", assistidoId) > 0) {
            throw comHistorico(nome, "já tem registro disciplinar");
        }
        if (contar("select count(*) from adra.solicitacao_desligamento where assistido_id = ?", assistidoId) > 0) {
            throw comHistorico(nome, "tem pedido de desligamento");
        }
        if (contar("select count(*) from adra.assistido_turma_historico where assistido_id = ?", assistidoId) > 0) {
            throw comHistorico(nome, "tem histórico de grupo");
        }
    }

    /** Rematrícula: só o que é do ano da matrícula desfeita. */
    private void conferirSemHistoricoNoAno(long assistidoId, int ano, String nome) {
        if (contar("""
                select count(*) from adra.presenca pr join adra.chamada c on c.chamada_id = pr.chamada_id
                where pr.assistido_id = ? and extract(year from c.data_chamada) = ?
                """, assistidoId, ano) > 0) {
            throw comHistorico(nome, "já tem presença registrada em " + ano);
        }
        if (contar("""
                select count(*) from adra.registro_disciplinar
                where assistido_id = ? and extract(year from data_registro) = ?
                """, assistidoId, ano) > 0) {
            throw comHistorico(nome, "já tem registro disciplinar em " + ano);
        }
    }

    private static RegraNegocioException comHistorico(String nome, String motivo) {
        return new RegraNegocioException(nome + " " + motivo + ". Para tirar o atendido sem perder o histórico, "
                + "use o pedido de desligamento.");
    }

    /**
     * Os documentos da matrícula voltam para a inscrição, nas categorias de origem. Na ficha nova a foto
     * também volta; na rematrícula ela fica na ficha (a foto anterior já tinha sido substituída).
     */
    private void devolverDocumentos(Aprovacao a) {
        long id = a.registro().getPreCadastroId();
        jdbc.update("""
                update adra.arquivo set entidade_tipo = 'PRE_CADASTRO', entidade_id = ?, matricula_id = null,
                       categoria = case when entidade_tipo = 'RESPONSAVEL' then 'DOCUMENTO_RESPONSAVEL' else categoria end
                where matricula_id = ? and excluido_em is null
                """, id, a.matriculaId());
        // Excluídos que ainda apontam para a matrícula (não voltam; só soltam a matrícula que vai sair).
        jdbc.update("update adra.arquivo set matricula_id = null where matricula_id = ?", a.matriculaId());
        if (a.fichaNova()) {
            jdbc.update("""
                    update adra.arquivo set entidade_tipo = 'PRE_CADASTRO', entidade_id = ?
                    where entidade_tipo = 'ASSISTIDO' and entidade_id = ? and categoria = 'FOTO_PERFIL' and excluido_em is null
                    """, id, a.assistidoId());
        }
    }

    /**
     * Apaga a ficha criada pela aprovação. Responsáveis só saem se nasceram junto (depois da inscrição),
     * não são de outro atendido e não têm documento próprio.
     */
    private int removerFichaNova(Aprovacao a) {
        List<Long> responsaveis = jdbc.queryForList("""
                select r.responsavel_id from adra.responsavel r
                join adra.assistido_responsavel ar on ar.responsavel_id = r.responsavel_id and ar.assistido_id = ?
                join adra.pre_cadastro p on p.pre_cadastro_id = ?
                where r.criado_em >= p.criado_em
                  and not exists (select 1 from adra.assistido_responsavel outro
                                  where outro.responsavel_id = r.responsavel_id and outro.assistido_id <> ?)
                  and not exists (select 1 from adra.arquivo arq
                                  where arq.entidade_tipo = 'RESPONSAVEL' and arq.entidade_id = r.responsavel_id
                                    and arq.excluido_em is null)
                """, Long.class, a.assistidoId(), a.registro().getPreCadastroId(), a.assistidoId());

        // Uma exclusão por tabela, na ordem das chaves, sem depender de cascata do banco. Presença,
        // disciplinar, desligamento e histórico de grupo já foram conferidos (zero) em conferir().
        long assistidoId = a.assistidoId();
        jdbc.update("update adra.assistido set matricula_atual_id = null where assistido_id = ?", assistidoId);
        jdbc.update("delete from adra.turma_aluno where assistido_id = ?", assistidoId);
        jdbc.update("delete from adra.assistido_programa_transferencia where assistido_id = ?", assistidoId);
        jdbc.update("delete from adra.assistido_responsavel where assistido_id = ?", assistidoId);
        jdbc.update("delete from adra.matricula where matricula_id = ?", a.matriculaId());
        jdbc.update("delete from adra.assistido where assistido_id = ?", assistidoId);
        for (Long responsavelId : responsaveis) {
            jdbc.update("delete from adra.responsavel where responsavel_id = ?", responsavelId);
        }
        return responsaveis.size();
    }

    private int contar(String sql, Object... parametros) {
        Integer total = jdbc.queryForObject(sql, Integer.class, parametros);
        return total == null ? 0 : total;
    }

    private PreCadastro buscar(Long preCadastroId) {
        return preCadastroRepository.findById(preCadastroId)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Pré-cadastro não encontrado: id " + preCadastroId));
    }
}
