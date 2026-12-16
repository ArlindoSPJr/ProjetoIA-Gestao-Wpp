package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.carrinho.CarrinhoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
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
    private final PedidoRepository pedidos;
    private final PedidoEnderecoRepository enderecos;
    private final CarrinhoService carrinho;
    private final ApplicationEventPublisher eventos;

    PedidoService(FormaEntregaRepository entregas, FormaPagamentoRepository pagamentos, PedidoRepository pedidos,
            PedidoEnderecoRepository enderecos, CarrinhoService carrinho, ApplicationEventPublisher eventos) {
        this.entregas = entregas;
        this.pagamentos = pagamentos;
        this.pedidos = pedidos;
        this.enderecos = enderecos;
        this.carrinho = carrinho;
        this.eventos = eventos;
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

    /**
     * Finaliza o pedido do cliente: só grava se estiver completo (RN01/RN02) e se o cliente não tiver outro
     * aguardando validação (RN04). As formas são buscadas na empresa (RN16d): id de outra empresa vira pendência
     * e não revela nada. O carrinho continua {@code ABERTO}; o evento {@link PedidoFinalizado} avisa quem
     * depende do pedido.
     */
    @Transactional
    public PedidoResumo finalizar(UUID empresaId, UUID clienteId, NovoPedido novo) {
        if (pedidos.existsByEmpresaIdAndClienteIdAndStatus(empresaId, clienteId, StatusPedido.AGUARDANDO_VALIDACAO)) {
            throw new PedidoJaAguardandoValidacaoException();
        }
        Optional<UUID> carrinhoId = carrinho.idDoAberto(empresaId, clienteId);
        FormaEntrega entrega = buscarEntrega(empresaId, novo.formaEntregaId());
        FormaPagamento pagamento = buscarPagamento(empresaId, novo.formaPagamentoId());
        Endereco endereco = novo.endereco();

        List<String> pendencias = validarPedido(temItens(carrinhoId, empresaId, clienteId), entrega, endereco, pagamento);
        if (!pendencias.isEmpty()) {
            throw new PedidoIncompletoException(pendencias);
        }
        return gravar(empresaId, clienteId, carrinhoId.orElseThrow(), entrega, pagamento, endereco);
    }

    private boolean temItens(Optional<UUID> carrinhoId, UUID empresaId, UUID clienteId) {
        return carrinhoId.isPresent() && !carrinho.ver(empresaId, clienteId).itens().isEmpty();
    }

    private FormaEntrega buscarEntrega(UUID empresaId, UUID formaEntregaId) {
        if (formaEntregaId == null) {
            return null;
        }
        return entregas.findByIdAndEmpresaIdAndAtivoTrue(formaEntregaId, empresaId).orElse(null);
    }

    private FormaPagamento buscarPagamento(UUID empresaId, UUID formaPagamentoId) {
        if (formaPagamentoId == null) {
            return null;
        }
        return pagamentos.findByIdAndEmpresaIdAndAtivoTrue(formaPagamentoId, empresaId).orElse(null);
    }

    /**
     * RN02: o que falta, na ordem itens, entrega, endereço e pagamento. {@code entrega} e {@code pagamento}
     * nulos significam "não encontrada". O endereço só é conferido se a entrega existe e exige endereço (RN03).
     */
    private List<String> validarPedido(boolean temItens, FormaEntrega entrega, Endereco endereco,
            FormaPagamento pagamento) {
        List<String> pendencias = new ArrayList<>();
        if (!temItens) {
            pendencias.add("itens no carrinho");
        }
        if (entrega == null) {
            pendencias.add("forma de entrega");
        } else if (entrega.isExigeEndereco()) {
            pendencias.addAll(pendenciasDoEndereco(endereco));
        }
        if (pagamento == null) {
            pendencias.add("forma de pagamento");
        }
        return pendencias;
    }

    private List<String> pendenciasDoEndereco(Endereco endereco) {
        if (endereco == null) {
            return List.of("endereço de entrega");
        }
        return endereco.pendencias();
    }

    private PedidoResumo gravar(UUID empresaId, UUID clienteId, UUID carrinhoId, FormaEntrega entrega,
            FormaPagamento pagamento, Endereco endereco) {
        int numero = pedidos.proximoNumero(empresaId);
        Pedido pedido = pedidos.save(
                new Pedido(empresaId, clienteId, carrinhoId, entrega.getId(), pagamento.getId(), numero));
        Endereco gravado = null;
        if (entrega.isExigeEndereco()) {
            enderecos.save(new PedidoEndereco(pedido.getId(), endereco));
            gravado = endereco;
        }
        eventos.publishEvent(new PedidoFinalizado(pedido.getId(), empresaId, clienteId));
        return new PedidoResumo(pedido.getId(), pedido.getNumero(), pedido.getStatus(), entrega.getNome(),
                pagamento.getNome(), gravado);
    }

    /**
     * Resumo de um pedido da empresa (RN04b, RN12), sem endereço (o detalhe do painel não o mostra). Pedido de outra
     * empresa ou inexistente é vazio, sem distinguir os dois. As formas incluem as inativas, que o pedido antigo
     * continua mostrando.
     */
    @Transactional(readOnly = true)
    public Optional<PedidoResumo> resumo(UUID empresaId, UUID id) {
        return pedidos.findByIdAndEmpresaId(id, empresaId).map(p -> new PedidoResumo(p.getId(), p.getNumero(),
                p.getStatus(), entregas.findByIdAndEmpresaId(p.getFormaEntregaId(), empresaId).orElseThrow().getNome(),
                pagamentos.findByIdAndEmpresaId(p.getFormaPagamentoId(), empresaId).orElseThrow().getNome(), null));
    }

    /**
     * Reset da demo (RN12): apaga os pedidos da empresa e, em cascata, os endereços; não zera o contador de números (RN11).
     * Precisa rodar antes do reset do carrinho, porque o pedido referencia o carrinho por chave estrangeira sem cascata.
     */
    @Transactional
    public void reiniciarDemo(UUID empresaId) {
        pedidos.apagarDaEmpresa(empresaId);
    }
}
