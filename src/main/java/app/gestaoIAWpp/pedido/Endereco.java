package app.gestaoIAWpp.pedido;

/** Endereço de entrega do pedido; {@code complemento} é o único campo opcional. */
public record Endereco(String cep, String logradouro, String numero, String complemento, String bairro,
        String cidade, String uf) {
}
