package app.gestaoIAWpp.produto;

import app.gestaoIAWpp.comum.ErroDeNegocio;

/** Dado do cadastro recusado por uma regra de formato ou de faixa (400). A mensagem é a que o painel mostra (D17). */
public class CadastroInvalidoException extends RuntimeException implements ErroDeNegocio {

    public CadastroInvalidoException(String mensagem) {
        super(mensagem);
    }
}
