package app.gestaoIAWpp.ai;

import java.util.List;

/**
 * Os campos fixos das notas da memória do agente. Todos são opcionais. Preço, estoque, carrinho, situação do
 * pedido e ids não têm campo: quem responde por eles são as tools.
 *
 * @param procura              o que o cliente procura, com tamanho e cor
 * @param descartados          itens que o cliente descartou e o motivo
 * @param formaEntrega         nome da forma de entrega
 * @param formaPagamento       nome da forma de pagamento
 * @param endereco             trechos literais do endereço, como o cliente escreveu
 * @param perguntasSemResposta perguntas que o bot ainda não respondeu
 */
public record Notas(String procura, List<String> descartados, String formaEntrega, String formaPagamento,
                    List<String> endereco, List<String> perguntasSemResposta) {

    /** Nada anotado: a memória antes da primeira extração que deu certo. */
    static final Notas VAZIAS = new Notas(null, null, null, null, null, null);
}
