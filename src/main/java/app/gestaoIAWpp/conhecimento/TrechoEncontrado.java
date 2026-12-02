package app.gestaoIAWpp.conhecimento;

/** Um trecho devolvido pela busca: o título do documento, a seção em que está e o texto. */
public record TrechoEncontrado(String titulo, String secao, String texto) {
}
