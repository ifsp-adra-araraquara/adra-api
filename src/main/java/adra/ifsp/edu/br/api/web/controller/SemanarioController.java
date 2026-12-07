package adra.ifsp.edu.br.api.web.controller;

import adra.ifsp.edu.br.api.domain.dto.PaginaDTO;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import adra.ifsp.edu.br.api.domain.dto.semanario.SemanaDoGrupoDTO;
import adra.ifsp.edu.br.api.domain.dto.semanario.SemanarioRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.semanario.SemanarioResponseDTO;
import adra.ifsp.edu.br.api.domain.service.AnoTrabalhoResolver;
import adra.ifsp.edu.br.api.domain.service.SemanarioService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/semanarios")
@RequiredArgsConstructor
public class SemanarioController {

    private final SemanarioService semanarioService;
    private final AnoTrabalhoResolver anoTrabalho;

    /** O oficineiro envia (ou atualiza) o semanário da semana de um grupo da sua oficina. */
    @PreAuthorize("hasRole('OFICINEIRO') and @acessoTurma.ehOficineiroDaOficina(#dto.oficinaId())")
    @PostMapping
    public ResponseEntity<SemanarioResponseDTO> enviar(@Valid @RequestBody SemanarioRequestDTO dto) {
        return ResponseEntity.ok(semanarioService.enviar(dto));
    }

    @PreAuthorize("hasRole('COORDENADOR') or (hasRole('OFICINEIRO') and @acessoTurma.podeAcessarSemanario(#id))")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> remover(@PathVariable Long id) {
        semanarioService.remover(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Tela Semanários: a coordenação vê os semanários de todas as oficinas, paginados.
     * {@code semana}: qualquer dia da semana (vale a segunda); sem ela, todas as semanas.
     */
    @PreAuthorize("hasRole('COORDENADOR')")
    @GetMapping
    public ResponseEntity<PaginaDTO<SemanarioResponseDTO>> listar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
            @RequestParam(required = false) Long turmaId,
            @RequestParam(required = false) Long oficinaId,
            @RequestParam(required = false) String busca,
            @RequestParam(required = false) Integer ano,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamanho
    ) {
        return ResponseEntity.ok(semanarioService.listar(semana, turmaId, oficinaId, busca, anoTrabalho.resolver(ano),
                Math.max(pagina, 0), Math.min(Math.max(tamanho, 1), 100)));
    }

    /** Tela Semanários, modo "Por semana": grupos com o semanário de cada oficina (ou pendente). */
    @PreAuthorize("hasRole('COORDENADOR')")
    @GetMapping("/semana")
    public ResponseEntity<List<SemanaDoGrupoDTO>> daSemana(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana
    ) {
        return ResponseEntity.ok(semanarioService.daSemana(semana));
    }

    /** Um semanário para imprimir: coordenação, Assistente Social ou o oficineiro da oficina. */
    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL') or (hasRole('OFICINEIRO') and @acessoTurma.podeAcessarSemanario(#id))")
    @GetMapping("/{id:\\d+}")
    public ResponseEntity<SemanarioResponseDTO> buscar(@PathVariable Long id) {
        return ResponseEntity.ok(semanarioService.buscar(id));
    }

    @PreAuthorize("hasRole('OFICINEIRO')")
    @GetMapping("/meus")
    public ResponseEntity<List<SemanarioResponseDTO>> meus() {
        return ResponseEntity.ok(semanarioService.listarDoOficineiroAtual());
    }

    @PreAuthorize("hasAnyRole('ASSISTENTE_SOCIAL', 'COORDENADOR')")
    @GetMapping("/oficina/{oficinaId}")
    public ResponseEntity<List<SemanarioResponseDTO>> listarPorOficina(@PathVariable Long oficinaId) {
        return ResponseEntity.ok(semanarioService.listarPorOficina(oficinaId));
    }
}
