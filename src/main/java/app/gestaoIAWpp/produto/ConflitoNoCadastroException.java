package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** O cadastro conflita com o que já existe ou com o que outra pessoa mudou (409). A mensagem é a que o painel mostra (D17). */
public class ConflitoNoCadastroException extends RuntimeException implements ErroDeNegocio {

    public ConflitoNoCadastroException(String mensagem) {
        super(mensagem);
    }
}
