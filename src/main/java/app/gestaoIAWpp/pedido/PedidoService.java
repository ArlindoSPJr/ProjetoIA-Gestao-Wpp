package app.gestaoIAWpp.pedido;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pedido e formas de entrega e de pagamento. Toda leitura filtra pela empresa recebida (RN16a); os
 * ids de forma só circulam entre o sistema e o modelo, nunca são mostrados ao cliente (RN06).
 */
@Service
public class PedidoService {

    private final FormaEntregaRepository entregas;
    private final FormaPagamentoRepository pagamentos;

    PedidoService(FormaEntregaRepository entregas, FormaPagamentoRepository pagamentos) {
        this.entregas = entregas;
        this.pagamentos = pagamentos;
    }

    /** RN06: só as formas ativas da empresa, cada lista ordenada por nome. */
    @Transactional(readOnly = true)
    public FormasDisponiveis consultarFormas(UUID empresaId) {
        return new FormasDisponiveis(
                entregas.findByEmpresaIdAndAtivoTrueOrderByNomeAsc(empresaId).stream()
                        .map(e -> new FormaEntregaResumo(e.getId(), e.getNome(), e.isExigeEndereco()))
                        .toList(),
                pagamentos.findByEmpresaIdAndAtivoTrueOrderByNomeAsc(empresaId).stream()
                        .map(p -> new FormaPagamentoResumo(p.getId(), p.getNome()))
                        .toList());
    }
}
