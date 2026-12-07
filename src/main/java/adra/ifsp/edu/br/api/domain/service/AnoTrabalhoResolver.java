package adra.ifsp.edu.br.api.domain.service;

import java.util.List;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import adra.ifsp.edu.br.api.domain.repository.MatriculaRepository;
import adra.ifsp.edu.br.api.exception.RegraNegocioException;
import lombok.RequiredArgsConstructor;

/**
 * "Ano de trabalho" escolhido no topo do sistema. Só o Coordenador e a Assistente Social trocam
 * o ano: para os demais perfis o ano pedido é ignorado e tudo segue como antes (o ano em curso).
 * null = sem ano: o endpoint usa o comportamento de sempre. O ano corrente também devolve
 * null — o dia a dia continua exatamente como antes; só os outros anos usam a visão por ano.
 */
@Component
@RequiredArgsConstructor
public class AnoTrabalhoResolver {

    private static final List<String> PODEM_TROCAR = List.of("ROLE_COORDENADOR", "ROLE_ASSISTENTE_SOCIAL");

    private final MatriculaRepository matriculaRepository;
    private final MatriculaService matriculaService;

    public Integer resolver(Integer anoPedido) {
        if (anoPedido == null || !podeTrocar()) {
            return null;
        }
        int corrente = matriculaService.anoCorrente();
        List<Integer> comMatricula = matriculaRepository.anosComMatricula();
        int menor = comMatricula.stream().min(Integer::compare).orElse(corrente);
        int maior = comMatricula.stream().max(Integer::compare).orElse(corrente);
        if (anoPedido < Math.min(menor, corrente) || anoPedido > Math.max(maior, corrente + 1)) {
            throw new RegraNegocioException("Ano " + anoPedido + " fora dos anos do sistema.");
        }
        return anoPedido == corrente ? null : anoPedido;
    }

    private static boolean podeTrocar() {
        var autenticacao = SecurityContextHolder.getContext().getAuthentication();
        return autenticacao != null && autenticacao.getAuthorities().stream()
                .anyMatch(autoridade -> PODEM_TROCAR.contains(autoridade.getAuthority()));
    }
}
