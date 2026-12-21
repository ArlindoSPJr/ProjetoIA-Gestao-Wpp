package app.gestaoIAWpp.produto;

import java.util.List;
import java.util.UUID;

/**
 * O produto que o atendente quer criar (RN03 a RN06). Os campos são objetos e as listas podem vir nulas para o serviço
 * recusar o que faltou com 400, em vez de assumir um valor. {@code ativo} ausente vale {@code true}; {@code categoriaId}
 * ausente é produto sem categoria.
 */
public record ProdutoForm(String nome, String descricao, UUID categoriaId, Boolean ativo, List<OpcaoForm> opcoes,
        List<VarianteForm> variantes) {
}
