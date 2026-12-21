package adra.ifsp.edu.br.api.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

import adra.ifsp.edu.br.api.ContainerPostgresAdra;
import adra.ifsp.edu.br.api.domain.dto.oficina.OficinaRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.turma.TurmaComAlunosResponseDTO;
import adra.ifsp.edu.br.api.domain.enums.NomeNivelPermissao;
import adra.ifsp.edu.br.api.domain.enums.Turno;
import adra.ifsp.edu.br.api.domain.model.NivelPermissao;
import adra.ifsp.edu.br.api.domain.model.Turma;
import adra.ifsp.edu.br.api.domain.model.Usuario;
import adra.ifsp.edu.br.api.domain.repository.NivelPermissaoRepository;
import adra.ifsp.edu.br.api.domain.repository.TurmaRepository;
import adra.ifsp.edu.br.api.domain.repository.UsuarioRepository;

@SpringBootTest
@Testcontainers
@Import(ContainerPostgresAdra.class)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.jpa.properties.hibernate.default_schema=adra",
        "adra.frontend.url=http://localhost:4200",
        "spring.datasource.hikari.data-source-properties.stringtype=unspecified"
})
@Transactional
class MinhasTurmasIT {

    @Autowired private TurmaService turmaService;
    @Autowired private OficinaService oficinaService;
    @Autowired private TurmaRepository turmaRepository;
    @Autowired private NivelPermissaoRepository nivelPermissaoRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("Oficineiro não vê os grupos inativos das oficinas dele")
    void listaSoGruposAtivos() {
        jdbcTemplate.execute("alter table adra.usuario alter column criado_em set default now()");
        jdbcTemplate.execute("alter table adra.usuario alter column atualizado_em set default now()");
        jdbcTemplate.execute("alter table adra.log_auditoria alter column data_hora set default now()");
        Usuario oficineiro = usuarioRepository.save(Usuario.builder()
                .nivelPermissao(nivelPermissaoRepository.save(NivelPermissao.builder().nome(NomeNivelPermissao.OFICINEIRO).build()))
                .nomeCompleto("Oficineiro Grupos")
                .email("oficineiro-grupos@teste.local")
                .build());
        Long ativo = salvarGrupo("Grupo Ativo", true);
        Long inativo = salvarGrupo("Grupo Inativo", false);
        oficinaService.cadastrar(new OficinaRequestDTO(
                "Oficina Grupos", oficineiro.getUsuarioId(), null, List.of(ativo, inativo), null));

        assertThat(turmaService.minhasTurmas(oficineiro.getUsuarioId()))
                .extracting(TurmaComAlunosResponseDTO::nomeTurma)
                .containsExactly("Grupo Ativo");
    }

    private Long salvarGrupo(String nome, boolean ativo) {
        Turma turma = new Turma();
        turma.setNomeTurma(nome);
        turma.setTurno(Turno.MANHA);
        turma.setCapacidade(20);
        turma.setDiasDaSemana(new ArrayList<>());
        turma.setAtivo(ativo);
        return turmaRepository.save(turma).getTurmaId();
    }
}
