package adra.ifsp.edu.br.api.web.controller;

import adra.ifsp.edu.br.api.domain.dto.responsavel.AssistidoVinculadoDTO;
import adra.ifsp.edu.br.api.domain.dto.responsavel.ResponsavelRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.responsavel.ResponsavelResponseDTO;
import adra.ifsp.edu.br.api.domain.service.AnoTrabalhoResolver;
import adra.ifsp.edu.br.api.domain.service.ResponsavelService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/responsaveis")
@RequiredArgsConstructor
public class ResponsavelController {

    private final ResponsavelService responsavelService;
    private final AnoTrabalhoResolver anoTrabalho;

    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL')")
    @PostMapping
    public ResponseEntity<ResponsavelResponseDTO> cadastrar(@Valid @RequestBody ResponsavelRequestDTO dto) {
        ResponsavelResponseDTO criado = responsavelService.cadastrar(dto);
        return ResponseEntity.created(URI.create("/api/responsaveis/" + criado.responsavelId())).body(criado);
    }

    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL')")
    @GetMapping
    public ResponseEntity<List<ResponsavelResponseDTO>> listar(@RequestParam(required = false) Integer ano) {
        return ResponseEntity.ok(responsavelService.listar(anoTrabalho.resolver(ano)));
    }

    /** Assistidos ligados a este responsável (ficha do responsável). */
    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL')")
    @GetMapping("/{id}/assistidos")
    public ResponseEntity<List<AssistidoVinculadoDTO>> listarAssistidos(@PathVariable Long id,
                                                                       @RequestParam(required = false) Integer ano) {
        return ResponseEntity.ok(responsavelService.listarAssistidos(id, anoTrabalho.resolver(ano)));
    }

    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL')")
    @GetMapping("/{id}")
    public ResponseEntity<ResponsavelResponseDTO> buscarPorId(@PathVariable Long id) {
        return ResponseEntity.ok(responsavelService.buscarPorId(id));
    }

    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL')")
    @GetMapping("/cpf/{cpf}")
    public ResponseEntity<ResponsavelResponseDTO> buscarPorCpf(@PathVariable String cpf) {
        return ResponseEntity.ok(responsavelService.buscarPorCpf(cpf));
    }

    @PreAuthorize("hasAnyRole('COORDENADOR', 'ASSISTENTE_SOCIAL')")
    @PutMapping("/{id}")
    public ResponseEntity<ResponsavelResponseDTO> atualizar(@PathVariable Long id,
                                                              @Valid @RequestBody ResponsavelRequestDTO dto) {
        return ResponseEntity.ok(responsavelService.atualizar(id, dto));
    }
}