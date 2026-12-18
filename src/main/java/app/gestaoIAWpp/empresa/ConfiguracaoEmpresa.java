package app.gestaoIAWpp.empresa;

/** A configuração da empresa. {@code limiteEstoqueBaixo}: unidades por variante a partir das quais o catálogo avisa; 0 desliga o aviso. */
public record ConfiguracaoEmpresa(int limiteEstoqueBaixo) {
}
