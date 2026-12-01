package app.gestaoIAWpp.conhecimento;

/**
 * Pedaço de um documento pronto para ser embutido: {@code secao} é o caminho dos títulos (vazio sem título) e
 * {@code texto} já leva o prefixo {@code <título> > <caminho>} (RN08).
 */
record TrechoDividido(int ordem, String secao, String texto) {
}
