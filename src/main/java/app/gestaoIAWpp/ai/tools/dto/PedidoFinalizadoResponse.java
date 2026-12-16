package app.gestaoIAWpp.ai.tools.dto;

public record PedidoFinalizadoResponse(int numero, String status, String formaEntrega, String formaPagamento,
        String mensagem) {
}
