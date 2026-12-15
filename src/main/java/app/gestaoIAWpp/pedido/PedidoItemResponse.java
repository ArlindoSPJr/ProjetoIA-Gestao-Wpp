package app.gestaoIAWpp.pedido;

import java.util.UUID;

/** Item de {@code GET /api/pedidos}: o contrato do painel, sem o endereço (que o lote nunca carrega). */
record PedidoItemResponse(UUID id, int numero, StatusPedido status, String formaEntrega, String formaPagamento) {

    static PedidoItemResponse de(PedidoResumo resumo) {
        return new PedidoItemResponse(resumo.id(), resumo.numero(), resumo.status(), resumo.formaEntrega(),
                resumo.formaPagamento());
    }
}
