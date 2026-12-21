package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.comum.ErroDeNegocio;
import java.util.List;

/** Há itens que saíram de venda depois de entrar no carrinho (RN16, RN17); a mensagem diz quais são. */
public class ItensIndisponiveisException extends RuntimeException implements ErroDeNegocio {

    private ItensIndisponiveisException(String mensagem) {
        super(mensagem);
    }

    static ItensIndisponiveisException aoFinalizar(List<String> nomes) {
        String situacao = nomes.size() == 1 ? " não está mais disponível." : " não estão mais disponíveis.";
        return new ItensIndisponiveisException(
                String.join(", ", nomes) + situacao + " Remova do carrinho antes de finalizar.");
    }

    static ItensIndisponiveisException aoValidar(List<String> nomes) {
        return new ItensIndisponiveisException("Há itens que não estão mais à venda: " + String.join(", ", nomes) + ".");
    }
}
