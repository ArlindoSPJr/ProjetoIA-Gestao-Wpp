package app.gestaoIAWpp.pedido;

import java.util.List;

/** Formas de entrega e de pagamento ativas da empresa, cada lista ordenada por nome. */
public record FormasDisponiveis(List<FormaEntregaResumo> entregas, List<FormaPagamentoResumo> pagamentos) {
}
