package app.gestaoIAWpp.comum;

/**
 * Marca uma exceção de domínio como erro de negócio: o pedido é recusado por uma regra, o sistema está
 * saudável e a mensagem da exceção é segura para quem pediu ler (ver ADR 0001). Exceção sem este marcador
 * é falha técnica.
 */
public interface ErroDeNegocio {
}
