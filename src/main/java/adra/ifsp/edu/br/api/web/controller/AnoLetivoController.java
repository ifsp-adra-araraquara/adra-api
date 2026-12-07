package adra.ifsp.edu.br.api.web.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnoLetivoDTO;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnoLetivoRequestDTO;
import adra.ifsp.edu.br.api.domain.dto.anoletivo.AnosDeTrabalhoDTO;
import adra.ifsp.edu.br.api.domain.service.AnoLetivoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Ano letivo (período de atividades) e os anos do seletor do topo. */
@RestController
@RequestMapping("/api/anos-letivos")
@RequiredArgsConstructor
public class AnoLetivoController {

    private final AnoLetivoService service;

    /** Todos os perfis: o calendário e a chamada também mostram o período. */
    @GetMapping
    public ResponseEntity<AnosDeTrabalhoDTO> listar() {
        return ResponseEntity.ok(service.anosDeTrabalho());
    }

    @PreAuthorize("hasRole('COORDENADOR')")
    @PutMapping("/{ano}")
    public ResponseEntity<AnoLetivoDTO> salvar(@PathVariable int ano, @Valid @RequestBody AnoLetivoRequestDTO dto) {
        return ResponseEntity.ok(service.salvar(ano, dto));
    }

    @PreAuthorize("hasRole('COORDENADOR')")
    @DeleteMapping("/{ano}")
    public ResponseEntity<AnoLetivoDTO> remover(@PathVariable int ano) {
        return ResponseEntity.ok(service.remover(ano));
    }
}
