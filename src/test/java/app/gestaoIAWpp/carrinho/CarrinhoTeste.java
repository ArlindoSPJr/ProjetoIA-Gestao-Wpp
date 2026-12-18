package app.gestaoIAWpp.carrinho;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.gestaoIAWpp.produto.ProdutoService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * {@link CarrinhoRepository} mockado com estado em memória, para os testes unitários (sem banco).
 * Imita o que o SQL faz: um carrinho ABERTO por cliente, upsert que soma a quantidade do item e
 * exclusão por empresa, conversão e abandono condicionais e leitura em lote. Os itens guardam só o id da variante,
 * então o repositório não precisa conhecer o catálogo.
 */
public final class CarrinhoTeste {

    private final List<Carrinho> carrinhos = new ArrayList<>();

    private CarrinhoTeste(List<Carrinho> iniciais) {
        carrinhos.addAll(iniciais);
    }

    /** O {@link CarrinhoService} sobre um repositório em memória novo, com o {@link ProdutoService} dado. */
    public static CarrinhoService servico(ProdutoService produtos) {
        return new CarrinhoService(produtos, repositorio());
    }

    static CarrinhoRepository repositorio() {
        return new CarrinhoTeste(List.of()).criarMock();
    }

    /** O repositório em memória já com estes carrinhos (qualquer status), para os testes de reset e de leitura em lote. */
    static CarrinhoRepository repositorioCom(List<Carrinho> iniciais) {
        return new CarrinhoTeste(iniciais).criarMock();
    }

    private CarrinhoRepository criarMock() {
        CarrinhoRepository repo = mock(CarrinhoRepository.class);
        when(repo.criarAbertoSeNaoExiste(any(), any())).thenAnswer(inv -> criarAberto(inv.getArgument(0),
                inv.getArgument(1)));
        when(repo.findByClienteIdAndStatus(any(), any())).thenAnswer(inv -> doCliente(inv.getArgument(0),
                inv.getArgument(1)));
        // Sem concorrência na memória, travar é o mesmo que buscar.
        when(repo.travarDoCliente(any(), any())).thenAnswer(inv -> doCliente(inv.getArgument(0),
                inv.getArgument(1)));
        when(repo.travarDaEmpresa(any(), any())).thenAnswer(inv -> carrinhos.stream()
                .filter(c -> c.getEmpresaId().equals(inv.getArgument(0))
                        && ((Collection<StatusCarrinho>) inv.getArgument(1)).contains(c.getStatus()))
                .toList());
        when(repo.findByEmpresaIdAndIdIn(any(), any())).thenAnswer(inv -> carrinhos.stream()
                .filter(c -> c.getEmpresaId().equals(inv.getArgument(0))
                        && ((Collection<UUID>) inv.getArgument(1)).contains(c.getId()))
                .toList());
        when(repo.converter(any(), any())).thenAnswer(inv -> converter(inv.getArgument(0), inv.getArgument(1)));
        when(repo.abandonar(any(), any())).thenAnswer(inv -> abandonar(inv.getArgument(0), inv.getArgument(1)));
        doAnswer(inv -> {
            carrinhos.removeIf(c -> c.getEmpresaId().equals(inv.getArgument(0)));
            return null;
        }).when(repo).apagarDaEmpresa(any());
        when(repo.somarItem(any(), any(), anyInt())).thenAnswer(inv -> somarItem(inv.getArgument(0),
                inv.getArgument(1), inv.getArgument(2)));
        return repo;
    }

    /** O UPDATE condicional do banco: só um carrinho ABERTO da empresa muda; senão 0 linhas. */
    private int converter(UUID empresaId, UUID carrinhoId) {
        return carrinhos.stream()
                .filter(c -> c.getId().equals(carrinhoId) && c.getEmpresaId().equals(empresaId)
                        && c.getStatus() == StatusCarrinho.ABERTO)
                .findFirst()
                .map(c -> {
                    ReflectionTestUtils.setField(c, "status", StatusCarrinho.CONVERTIDO);
                    return 1;
                })
                .orElse(0);
    }

    /** O UPDATE condicional do banco: só um carrinho CONVERTIDO da empresa muda; senão 0 linhas. */
    private int abandonar(UUID empresaId, UUID carrinhoId) {
        return carrinhos.stream()
                .filter(c -> c.getId().equals(carrinhoId) && c.getEmpresaId().equals(empresaId)
                        && c.getStatus() == StatusCarrinho.CONVERTIDO)
                .findFirst()
                .map(c -> {
                    ReflectionTestUtils.setField(c, "status", StatusCarrinho.ABANDONADO);
                    return 1;
                })
                .orElse(0);
    }

    private Optional<Carrinho> doCliente(UUID clienteId, StatusCarrinho status) {
        return carrinhos.stream()
                .filter(c -> c.getClienteId().equals(clienteId) && c.getStatus() == status)
                .findFirst();
    }

    private int criarAberto(UUID empresaId, UUID clienteId) {
        boolean existe = carrinhos.stream()
                .anyMatch(c -> c.getClienteId().equals(clienteId) && c.getStatus() == StatusCarrinho.ABERTO);
        if (existe) {
            return 0;
        }
        carrinhos.add(new Carrinho(UUID.randomUUID(), empresaId, clienteId, StatusCarrinho.ABERTO));
        return 1;
    }

    private int somarItem(UUID carrinhoId, UUID varianteId, int quantidade) {
        Carrinho carrinho = carrinhos.stream().filter(c -> c.getId().equals(carrinhoId)).findFirst().orElseThrow();
        Optional<ItemCarrinho> item = carrinho.item(varianteId);
        if (item.isPresent()) {
            item.get().somar(quantidade);
        } else {
            carrinho.incluir(new ItemCarrinho(UUID.randomUUID(), carrinho, varianteId, quantidade));
        }
        return 1;
    }
}
