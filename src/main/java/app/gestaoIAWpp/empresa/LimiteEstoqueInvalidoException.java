package app.gestaoIAWpp.empresa;

/** Limite de estoque baixo ausente, não inteiro ou fora de 0 a 9.999 (400). A mensagem é a que o painel mostra. */
public class LimiteEstoqueInvalidoException extends IllegalArgumentException {

	public LimiteEstoqueInvalidoException() {
		super("O limite de estoque baixo deve ser um número inteiro de 0 a 9.999.");
	}

}
