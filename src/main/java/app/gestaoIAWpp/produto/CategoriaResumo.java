package app.gestaoIAWpp.produto;

import java.util.UUID;

/** Categoria como o painel a vê; {@code quantidadeProdutos} conta produtos ativos e inativos (RN02). */
public record CategoriaResumo(UUID id, String nome, String descricao, long quantidadeProdutos) {
}
