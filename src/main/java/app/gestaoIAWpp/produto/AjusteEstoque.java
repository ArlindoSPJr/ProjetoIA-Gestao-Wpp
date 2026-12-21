package app.gestaoIAWpp.produto;

import java.util.UUID;

/**
 * Um ajuste de estoque (RN11): o valor que o atendente viu ({@code estoqueAnterior}) e o que digitou
 * ({@code estoqueNovo}). Os campos são objetos para o serviço poder recusar o que faltou com 400, em vez de assumir 0.
 */
public record AjusteEstoque(UUID varianteId, Integer estoqueAnterior, Integer estoqueNovo) {
}
