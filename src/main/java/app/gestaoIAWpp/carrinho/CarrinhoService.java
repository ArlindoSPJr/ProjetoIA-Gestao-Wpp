package app.gestaoIAWpp.carrinho;

import app.gestaoIAWpp.produto.ProdutoService;
import app.gestaoIAWpp.produto.VarianteResumo;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Carrinho no banco, um ABERTO por cliente. Cada operação que escreve roda numa única transação:
 * estoque e carrinho mudam juntos ou nada muda (RN02).
 *
 * <p>O estoque e os dados da variante vêm do {@link ProdutoService}; o carrinho guarda só o id da
 * variante. As queries nativas de escrita ({@code baixarEstoque} e {@code devolverEstoque}, no
 * {@code produto}, e {@code somarItem}) limpam o contexto de persistência ao terminar. Por isso o
 * resumo é sempre montado com o carrinho lido de novo depois delas: entidades carregadas antes ficam
 * destacadas.
 *
 * <p>Concorrência: quem mexe nos itens ({@code adicionar}, {@code remover}) e o reset travam o carrinho
 * ({@code SELECT ... FOR UPDATE}) antes de ler ou alterar itens, então não se intercalam no mesmo
 * carrinho (RN14). A ordem das travas é sempre carrinho e depois variante, para não haver deadlock.
 */
@Service
public class CarrinhoService {

    private static final CarrinhoResumo VAZIO = new CarrinhoResumo(List.of(), BigDecimal.ZERO.setScale(2));

    private final ProdutoService produtos;
    private final CarrinhoRepository carrinhos;

    CarrinhoService(ProdutoService produtos, CarrinhoRepository carrinhos) {
        this.produtos = produtos;
        this.carrinhos = carrinhos;
    }

    @Transactional
    public CarrinhoResumo adicionar(UUID empresaId, UUID clienteId, UUID varianteId, Integer quantidade) {
        if (quantidade == null || quantidade < 1) {
            throw new QuantidadeInvalidaException();
        }
        // Só valida que a variante existe, está ativa e é da empresa; falha com VarianteNaoEncontradaException.
        produtos.consultarDisponibilidade(empresaId, varianteId);
        // Trava o carrinho que já existe antes de baixar o estoque (ordem carrinho, depois variante).
        Optional<Carrinho> existente = carrinhoAbertoTravado(empresaId, clienteId);
        produtos.baixarEstoque(varianteId, quantidade);
        // Sem carrinho, só cria depois de saber que há estoque: assim a falha não deixa carrinho vazio.
        Carrinho carrinho = existente.orElseGet(() -> criarETravar(empresaId, clienteId));
        carrinhos.somarItem(carrinho.getId(), varianteId, quantidade);
        return resumoDoAberto(empresaId, clienteId);
    }

    /** RN03: sem quantidade, ou com quantidade maior ou igual à do item, remove o item inteiro. */
    @Transactional
    public CarrinhoResumo remover(UUID empresaId, UUID clienteId, UUID varianteId, Integer quantidade) {
        if (quantidade != null && quantidade < 1) {
            throw new QuantidadeInvalidaException();
        }
        Carrinho carrinho = carrinhoAbertoTravado(empresaId, clienteId)
                .orElseThrow(ItemNaoEstaNoCarrinhoException::new);
        ItemCarrinho item = carrinho.item(varianteId)
                .orElseThrow(ItemNaoEstaNoCarrinhoException::new);
        int removida = (quantidade == null || quantidade >= item.getQuantidade()) ? item.getQuantidade() : quantidade;
        if (removida == item.getQuantidade()) {
            carrinho.tirar(item);
        } else {
            item.diminuir(removida);
        }
        // O UPDATE do estoque (flushAutomatically, no produto) grava a mudança do item antes; depois o contexto é limpo.
        produtos.devolverEstoque(varianteId, removida);
        return resumoDoAberto(empresaId, clienteId);
    }

    /**
     * RN16: tira do carrinho ABERTO do cliente os itens fora de venda, devolvendo o estoque, e devolve os nomes deles, na
     * ordem do carrinho. Sem carrinho ou sem item indisponível, não muda nada e devolve a lista vazia.
     */
    @Transactional
    public List<String> removerIndisponiveis(UUID empresaId, UUID clienteId) {
        return carrinhoAbertoTravado(empresaId, clienteId).map(this::tirarIndisponiveis).orElse(List.of());
    }

    private List<String> tirarIndisponiveis(Carrinho carrinho) {
        List<ItemCarrinhoResumo> fora = resumirComVariantes(carrinho).itens().stream()
                .filter(i -> !i.disponivel())
                .toList();
        // Todos saem da lista antes do primeiro UPDATE de estoque, que grava as remoções e limpa o contexto.
        fora.forEach(i -> carrinho.tirar(carrinho.item(i.varianteId()).orElseThrow()));
        // Variantes travadas em ordem de id, como no abandonar.
        fora.stream()
                .sorted(Comparator.comparing(ItemCarrinhoResumo::varianteId))
                .forEach(i -> produtos.devolverEstoque(i.varianteId(), i.quantidade()));
        return fora.stream().map(ItemCarrinhoResumo::nome).toList();
    }

    @Transactional(readOnly = true)
    public CarrinhoResumo ver(UUID empresaId, UUID clienteId) {
        return resumoDoAberto(empresaId, clienteId);
    }

    /** O id do carrinho ABERTO do cliente, só se for da empresa informada (isolamento por empresa). */
    @Transactional(readOnly = true)
    public Optional<UUID> idDoAberto(UUID empresaId, UUID clienteId) {
        return carrinhoAberto(empresaId, clienteId).map(Carrinho::getId);
    }

    /**
     * RN10: passa o carrinho do pedido de ABERTO a CONVERTIDO, na transação de quem finaliza o pedido. Carrinho que
     * não está ABERTO na empresa (ou não existe) é estado inconsistente: falha técnica, que desfaz o finalizar.
     */
    @Transactional
    public void converter(UUID empresaId, UUID carrinhoId) {
        if (carrinhos.converter(empresaId, carrinhoId) == 0) {
            throw new IllegalStateException("Carrinho " + carrinhoId + " não está ABERTO na empresa " + empresaId + ".");
        }
    }

    /**
     * RN06: passa o carrinho do pedido cancelado de CONVERTIDO a ABANDONADO e devolve ao estoque os itens, na
     * transação de quem cancela. O {@code UPDATE} condicional trava o carrinho antes das variantes (a ordem de
     * trava do resto da classe). Carrinho que não está CONVERTIDO na empresa (ou não existe) é estado inconsistente:
     * falha técnica, que desfaz o cancelamento sem devolver estoque.
     */
    @Transactional
    public void abandonar(UUID empresaId, UUID carrinhoId) {
        if (carrinhos.abandonar(empresaId, carrinhoId) == 0) {
            throw new IllegalStateException(
                    "Carrinho " + carrinhoId + " não está CONVERTIDO na empresa " + empresaId + ".");
        }
        // O UPDATE limpou o contexto de persistência: os itens vêm do banco, de uma vez. As variantes são travadas
        // em ordem de id, para dois cancelamentos com variantes em comum não se travarem em ordem cruzada.
        carrinhos.findByEmpresaIdAndIdIn(empresaId, List.of(carrinhoId)).stream()
                .flatMap(c -> c.getItens().stream())
                .sorted(Comparator.comparing(ItemCarrinho::getVarianteId))
                .forEach(i -> produtos.devolverEstoque(i.getVarianteId(), i.getQuantidade()));
    }

    /**
     * Resumos em lote por id de carrinho, de qualquer status, só da empresa informada (id de outra empresa ou
     * inexistente fica fora do mapa). Lê os carrinhos com os itens e as variantes numa consulta cada, com o preço
     * atual (RN08).
     */
    @Transactional(readOnly = true)
    public Map<UUID, CarrinhoResumo> resumos(UUID empresaId, Collection<UUID> carrinhoIds) {
        List<Carrinho> doLote = carrinhos.findByEmpresaIdAndIdIn(empresaId, carrinhoIds);
        List<UUID> varianteIds = doLote.stream()
                .flatMap(c -> c.getItens().stream())
                .map(ItemCarrinho::getVarianteId)
                .distinct()
                .toList();
        Map<UUID, VarianteResumo> variantes = produtos.resumirVariantes(varianteIds);
        return doLote.stream().collect(Collectors.toMap(Carrinho::getId, c -> resumir(c, variantes)));
    }

    /**
     * RN14: devolve ao estoque os itens dos carrinhos ABERTO e CONVERTIDO da empresa (o estoque de um pedido não
     * cancelado fica preso no carrinho convertido) e apaga todos os carrinhos dela, inclusive os ABANDONADO (os itens
     * vão junto pelo ON DELETE CASCADE). Os carrinhos são travados antes de ler os itens: um {@code adicionar} em
     * andamento termina antes, e o reset devolve a quantidade já somada. As devoluções são lidas antes do primeiro
     * UPDATE, que destaca as entidades e impediria carregar os itens ainda não lidos.
     */
    @Transactional
    public void reiniciarDemo(UUID empresaId) {
        List<Carrinho> comEstoque = carrinhos.travarDaEmpresa(empresaId,
                List.of(StatusCarrinho.ABERTO, StatusCarrinho.CONVERTIDO));
        List<Devolucao> devolucoes = comEstoque.stream()
                .flatMap(c -> c.getItens().stream())
                .map(i -> new Devolucao(i.getVarianteId(), i.getQuantidade()))
                .toList();
        devolucoes.forEach(d -> produtos.devolverEstoque(d.varianteId(), d.quantidade()));
        carrinhos.apagarDaEmpresa(empresaId);
    }

    /** O carrinho ABERTO do cliente, só se for da empresa informada. */
    private Optional<Carrinho> carrinhoAberto(UUID empresaId, UUID clienteId) {
        return carrinhos.findByClienteIdAndStatus(clienteId, StatusCarrinho.ABERTO)
                .filter(c -> c.getEmpresaId().equals(empresaId));
    }

    /** Como {@link #carrinhoAberto}, mas travado até o fim da transação. */
    private Optional<Carrinho> carrinhoAbertoTravado(UUID empresaId, UUID clienteId) {
        return carrinhos.travarDoCliente(clienteId, StatusCarrinho.ABERTO)
                .filter(c -> c.getEmpresaId().equals(empresaId));
    }

    /**
     * Cria (se preciso) e trava o carrinho ABERTO. Se um reset apagou o carrinho entre o INSERT e a
     * trava (o INSERT não criou porque o carrinho existia e o reset o segurava), cria de novo, uma vez.
     */
    private Carrinho criarETravar(UUID empresaId, UUID clienteId) {
        carrinhos.criarAbertoSeNaoExiste(empresaId, clienteId);
        return carrinhoAbertoTravado(empresaId, clienteId).orElseGet(() -> {
            carrinhos.criarAbertoSeNaoExiste(empresaId, clienteId);
            return carrinhoAbertoTravado(empresaId, clienteId).orElseThrow();
        });
    }

    private CarrinhoResumo resumoDoAberto(UUID empresaId, UUID clienteId) {
        return carrinhoAberto(empresaId, clienteId).map(this::resumirComVariantes).orElse(VAZIO);
    }

    /**
     * RN08: preço atual da variante, lido agora no {@code produto}; o item não guarda preço. RN09: item
     * cuja variante não volta do resumo é estado inconsistente.
     */
    private CarrinhoResumo resumirComVariantes(Carrinho carrinho) {
        List<UUID> ids = carrinho.getItens().stream().map(ItemCarrinho::getVarianteId).toList();
        return resumir(carrinho, produtos.resumirVariantes(ids));
    }

    private static CarrinhoResumo resumir(Carrinho carrinho, Map<UUID, VarianteResumo> variantes) {
        List<ItemCarrinhoResumo> itens = carrinho.getItens().stream()
                .map(i -> {
                    VarianteResumo v = variantes.get(i.getVarianteId());
                    if (v == null) {
                        throw new IllegalStateException("Variante " + i.getVarianteId() + " do carrinho não existe.");
                    }
                    return new ItemCarrinhoResumo(i.getVarianteId(), v.nome(), v.preco(), i.getQuantidade(), v.vendavel());
                })
                .toList();
        return new CarrinhoResumo(itens,
                CarrinhoResumo.soma(itens.stream().filter(ItemCarrinhoResumo::disponivel)));
    }

    private record Devolucao(UUID varianteId, int quantidade) {
    }
}
