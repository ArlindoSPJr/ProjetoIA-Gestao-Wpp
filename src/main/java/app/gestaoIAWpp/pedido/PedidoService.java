package app.gestaoIAWpp.pedido;

import app.gestaoIAWpp.carrinho.CarrinhoResumo;
import app.gestaoIAWpp.carrinho.CarrinhoService;
import app.gestaoIAWpp.carrinho.ItemCarrinhoResumo;
import app.gestaoIAWpp.cliente.ClienteResumo;
import app.gestaoIAWpp.cliente.ClienteService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pedido e formas de entrega e de pagamento. Toda leitura filtra pela empresa recebida (RN16a); os
 * ids de forma só circulam entre o sistema e o modelo, nunca são mostrados ao cliente (RN06).
 */
@Service
public class PedidoService {

    /** RN01: tamanho fixo da página da lista. */
    static final int TAMANHO_DA_PAGINA = 10;

    /** RN05: o maior frete aceito, o limite da coluna {@code numeric(12,2)} com o CHECK da V10. */
    private static final BigDecimal FRETE_MAXIMO = new BigDecimal("99999.99");

    private final FormaEntregaRepository entregas;
    private final FormaPagamentoRepository pagamentos;
    private final PedidoRepository pedidos;
    private final PedidoEnderecoRepository enderecos;
    private final CarrinhoService carrinho;
    private final ClienteService clientes;
    private final ApplicationEventPublisher eventos;

    PedidoService(FormaEntregaRepository entregas, FormaPagamentoRepository pagamentos, PedidoRepository pedidos,
            PedidoEnderecoRepository enderecos, CarrinhoService carrinho, ClienteService clientes,
            ApplicationEventPublisher eventos) {
        this.entregas = entregas;
        this.pagamentos = pagamentos;
        this.pedidos = pedidos;
        this.enderecos = enderecos;
        this.carrinho = carrinho;
        this.clientes = clientes;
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
     * e não revela nada. Item que saiu de venda é removido do carrinho e recusa o pedido antes das pendências (RN16); a
     * recusa não desfaz a remoção ({@code noRollbackFor}), e nenhum pedido nem evento sai nesse caminho. O carrinho passa
     * de {@code ABERTO} a {@code CONVERTIDO} na mesma transação (RN10): o próximo item do cliente cria um carrinho novo. O
     * evento {@link PedidoFinalizado} avisa quem depende do pedido.
     */
    @Transactional(noRollbackFor = ItensIndisponiveisException.class)
    public PedidoResumo finalizar(UUID empresaId, UUID clienteId, NovoPedido novo) {
        if (pedidos.existsByEmpresaIdAndClienteIdAndStatus(empresaId, clienteId, StatusPedido.AGUARDANDO_VALIDACAO)) {
            throw new PedidoJaAguardandoValidacaoException();
        }
        List<String> removidos = carrinho.removerIndisponiveis(empresaId, clienteId);
        if (!removidos.isEmpty()) {
            throw ItensIndisponiveisException.aoFinalizar(removidos);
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
        carrinho.converter(empresaId, carrinhoId);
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
     * A página da lista de pedidos da empresa (RN01, RN02), com o total do filtro; {@code status} nulo traz todos.
     * Carrinhos e clientes da página vêm em lote, uma consulta cada. Página além do fim, mesmo a que
     * estoura o {@code OFFSET}, é lista vazia com o total (D10). Quem chama garante {@code pagina >= 0}.
     */
    @Transactional(readOnly = true)
    public PaginaPedidos listar(UUID empresaId, StatusPedido status, int pagina) {
        long total = pedidos.contar(empresaId, status);
        List<Pedido> daPagina = offsetCabeNoInt(pagina)
                ? pedidos.pagina(empresaId, status, PageRequest.of(pagina, TAMANHO_DA_PAGINA))
                : List.of();
        if (daPagina.isEmpty()) {
            return new PaginaPedidos(List.of(), pagina, total);
        }
        Map<UUID, CarrinhoResumo> itens = carrinho.resumos(empresaId,
                daPagina.stream().map(Pedido::getCarrinhoId).toList());
        Map<UUID, ClienteResumo> doClientes = clientes.resumos(empresaId,
                daPagina.stream().map(Pedido::getClienteId).distinct().toList());
        List<PedidoNaLista> linhas = daPagina.stream()
                .map(p -> linha(p, daConsulta(itens, p.getCarrinhoId()), daConsulta(doClientes, p.getClienteId())))
                .toList();
        return new PaginaPedidos(linhas, pagina, total);
    }

    /** O {@code OFFSET} da consulta é um {@code int}: página maior que isso está além do fim, sem ir ao banco. */
    private static boolean offsetCabeNoInt(int pagina) {
        return (long) pagina * TAMANHO_DA_PAGINA <= Integer.MAX_VALUE;
    }

    private static PedidoNaLista linha(Pedido pedido, CarrinhoResumo itens, ClienteResumo cliente) {
        return new PedidoNaLista(pedido.getId(), pedido.getNumero(), cliente.nomeExibido(), quantidade(itens),
                totalDe(pedido, itens), pedido.getStatus(), pedido.getCriadoEm());
    }

    /**
     * O pedido da empresa para o painel (RN03), com itens a preço atual (D03). Pedido de outra empresa ou
     * inexistente é vazio, sem distinguir os dois. As formas incluem as inativas, que o pedido antigo continua
     * mostrando.
     */
    @Transactional(readOnly = true)
    public Optional<PedidoDetalhe> detalhe(UUID empresaId, UUID id) {
        return pedidos.findByIdAndEmpresaId(id, empresaId).map(p -> detalhar(empresaId, p));
    }

    private PedidoDetalhe detalhar(UUID empresaId, Pedido pedido) {
        FormaEntrega entrega = entregas.findByIdAndEmpresaId(pedido.getFormaEntregaId(), empresaId).orElseThrow();
        FormaPagamento pagamento = pagamentos.findByIdAndEmpresaId(pedido.getFormaPagamentoId(), empresaId)
                .orElseThrow();
        CarrinhoResumo itens = daConsulta(
                carrinho.resumos(empresaId, List.of(pedido.getCarrinhoId())), pedido.getCarrinhoId());
        ClienteResumo cliente = daConsulta(
                clientes.resumos(empresaId, List.of(pedido.getClienteId())), pedido.getClienteId());
        Endereco endereco = entrega.isExigeEndereco()
                ? enderecos.findByPedidoId(pedido.getId()).map(PedidoEndereco::paraEndereco).orElse(null)
                : null;
        return new PedidoDetalhe(pedido.getId(), pedido.getNumero(), pedido.getStatus(), entrega.getNome(),
                pagamento.getNome(), entrega.isExigeEndereco(), endereco, cliente.nomeExibido(),
                pedido.getCriadoEm(), itens.itens().stream().map(PedidoService::item).toList(), quantidade(itens),
                subtotalDe(pedido, itens), pedido.getFrete(), totalDe(pedido, itens));
    }

    private static ItemPedido item(ItemCarrinhoResumo item) {
        return new ItemPedido(item.varianteId(), item.nome(), item.precoUnitario(), item.quantidade(), item.subtotal(),
                item.disponivel());
    }

    private static int quantidade(CarrinhoResumo itens) {
        return itens.itens().stream().mapToInt(ItemCarrinhoResumo::quantidade).sum();
    }

    /** RN02/RN03: o total gravado na validação; antes dela, o subtotal dos itens. */
    private static BigDecimal totalDe(Pedido pedido, CarrinhoResumo itens) {
        return pedido.getValorTotal() != null ? pedido.getValorTotal() : subtotalDe(pedido, itens);
    }

    /**
     * Soma dos itens a preço atual. Item fora de venda só sai da soma enquanto o pedido aguarda validação (RN15); depois
     * disso ele é apenas marcado e os valores não mudam (RN17).
     */
    private static BigDecimal subtotalDe(Pedido pedido, CarrinhoResumo itens) {
        if (pedido.getStatus() == StatusPedido.AGUARDANDO_VALIDACAO) {
            return itens.total();
        }
        return CarrinhoResumo.soma(itens.itens().stream());
    }

    /** O pedido referencia carrinho e cliente por chave estrangeira: se a consulta em lote não os trouxe, é inconsistência. */
    private static <T> T daConsulta(Map<UUID, T> consulta, UUID id) {
        T valor = consulta.get(id);
        if (valor == null) {
            throw new IllegalStateException("Dado do pedido não encontrado: " + id);
        }
        return valor;
    }

    /**
     * Valida o pedido (RN04): de {@code AGUARDANDO_VALIDACAO} a {@code AGUARDANDO_PAGAMENTO}, gravando o frete e o
     * total (soma dos itens a preço atual mais o frete; frete nulo conta 0). A ordem das checagens é 404, 409 (status
     * lido), 409 (item fora de venda, RN17), 400 (frete) e o {@code UPDATE} condicional, que dá 409 se outro atendente
     * mudou o pedido no meio. Não mexe na conversa nem no chamado e não publica evento (RN12).
     */
    @Transactional
    public PedidoDetalhe validar(UUID empresaId, UUID id, BigDecimal frete) {
        Pedido pedido = pedidos.findByIdAndEmpresaId(id, empresaId).orElseThrow(PedidoNaoEncontradoException::new);
        if (pedido.getStatus() != StatusPedido.AGUARDANDO_VALIDACAO) {
            throw naoAguardaValidacao();
        }
        CarrinhoResumo itens = daConsulta(
                carrinho.resumos(empresaId, List.of(pedido.getCarrinhoId())), pedido.getCarrinhoId());
        List<String> indisponiveis = itens.itens().stream()
                .filter(i -> !i.disponivel())
                .map(ItemCarrinhoResumo::nome)
                .toList();
        if (!indisponiveis.isEmpty()) {
            throw ItensIndisponiveisException.aoValidar(indisponiveis);
        }
        FormaEntrega entrega = entregas.findByIdAndEmpresaId(pedido.getFormaEntregaId(), empresaId).orElseThrow();
        validarFrete(entrega, frete);
        BigDecimal total = frete == null ? itens.total() : itens.total().add(frete);
        if (pedidos.validar(empresaId, id, frete, total) == 0) {
            throw naoAguardaValidacao();
        }
        return detalhe(empresaId, id).orElseThrow();
    }

    private static StatusPedidoNaoPermiteException naoAguardaValidacao() {
        return new StatusPedidoNaoPermiteException("Este pedido não está aguardando validação.");
    }

    private static StatusPedidoNaoPermiteException naoAguardaPagamento() {
        return new StatusPedidoNaoPermiteException("Este pedido não está aguardando pagamento.");
    }

    /**
     * Cancela o pedido (RN06, RN08): de {@code AGUARDANDO_VALIDACAO} a {@code CANCELADO}, abandona o carrinho (que
     * devolve o estoque) e publica {@link PedidoCancelado}, tudo na mesma transação; o {@code conversa} ouve o evento
     * de forma síncrona e, se falhar, o cancelamento inteiro é desfeito. O pedido não é lido antes do UPDATE
     * condicional (D01): sem linha, uma consulta separa 404 de 409.
     */
    @Transactional
    public PedidoDetalhe cancelar(UUID empresaId, UUID id) {
        PedidoRepository.DoCancelamento cancelado = pedidos.cancelar(empresaId, id)
                .orElseThrow(() -> recusaDaAcao(empresaId, id, naoAguardaValidacao()));
        carrinho.abandonar(empresaId, cancelado.getCarrinhoId());
        eventos.publishEvent(new PedidoCancelado(id, empresaId, cancelado.getClienteId()));
        return detalhe(empresaId, id).orElseThrow();
    }

    /**
     * Conclui o pedido (RN07, RN08): de {@code AGUARDANDO_PAGAMENTO} a {@code CONCLUIDO}, publicando
     * {@link PedidoConcluido}. Não mexe no carrinho nem no estoque.
     */
    @Transactional
    public PedidoDetalhe concluir(UUID empresaId, UUID id) {
        UUID clienteId = pedidos.concluir(empresaId, id)
                .orElseThrow(() -> recusaDaAcao(empresaId, id, naoAguardaPagamento()));
        eventos.publishEvent(new PedidoConcluido(id, empresaId, clienteId));
        return detalhe(empresaId, id).orElseThrow();
    }

    /** RN08: o UPDATE condicional não afetou linha; 404 se o pedido não existe na empresa, senão o 409 recebido. */
    private RuntimeException recusaDaAcao(UUID empresaId, UUID id, StatusPedidoNaoPermiteException statusNaoPermite) {
        return pedidos.existsByIdAndEmpresaId(id, empresaId) ? statusNaoPermite : new PedidoNaoEncontradoException();
    }

    /** RN05: obrigatório se a entrega exige endereço, proibido se não exige; de 0,00 a 99.999,99, até 2 casas. */
    private static void validarFrete(FormaEntrega entrega, BigDecimal frete) {
        if (!entrega.isExigeEndereco()) {
            if (frete != null) {
                throw new FreteInvalidoException("Esta forma de entrega não tem frete.");
            }
            return;
        }
        if (frete == null) {
            throw new FreteInvalidoException("Informe o frete da entrega.");
        }
        if (frete.compareTo(BigDecimal.ZERO) < 0 || frete.compareTo(FRETE_MAXIMO) > 0) {
            throw new FreteInvalidoException("O frete deve estar entre 0,00 e 99.999,99.");
        }
        if (frete.stripTrailingZeros().scale() > 2) {
            throw new FreteInvalidoException("O frete deve ter no máximo 2 casas decimais.");
        }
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
