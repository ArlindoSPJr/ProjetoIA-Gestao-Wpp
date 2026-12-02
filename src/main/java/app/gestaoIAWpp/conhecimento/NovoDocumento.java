package app.gestaoIAWpp.conhecimento;

/** Documento a cadastrar na base de conhecimento de uma loja. */
public record NovoDocumento(String titulo, String texto, OrigemDocumento origem) {
}
