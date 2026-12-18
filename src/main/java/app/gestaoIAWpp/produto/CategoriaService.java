package app.gestaoIAWpp.produto;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRUD da categoria por empresa (RN01-RN03). A unicidade do nome é da coluna {@code nome_normalizado} (D14): o serviço
 * a calcula e o banco a garante, então duas criações simultâneas não passam as duas. A ordem das checagens de
 * {@code editar} segue o fluxo da spec: formato (400), nome repetido (409), existência (404).
 */
@Service
@Transactional(readOnly = true)
public class CategoriaService {

    static final int MAXIMO_NOME = 60;
    static final int MAXIMO_DESCRICAO = 300;

    private static final Comparator<CategoriaResumo> POR_NOME = Comparator
            .comparing((CategoriaResumo c) -> Normalizacao.chave(c.nome()))
            .thenComparing(CategoriaResumo::id);

    private final CategoriaRepository categorias;

    CategoriaService(CategoriaRepository categorias) {
        this.categorias = categorias;
    }

    /** As categorias da empresa em ordem alfabética (sem acento nem caixa), com a quantidade de produtos de cada uma. */
    public List<CategoriaResumo> listar(UUID empresaId) {
        return categorias.resumos(empresaId).stream().sorted(POR_NOME).toList();
    }

    @Transactional
    public CategoriaResumo criar(UUID empresaId, String nome, String descricao) {
        Dados dados = validar(nome, descricao);
        UUID id = UUID.randomUUID();
        if (categorias.inserir(id, empresaId, dados.nome(), dados.chave(), dados.descricao()) == 0) {
            throw nomeJaExiste(empresaId, dados);
        }
        return new CategoriaResumo(id, dados.nome(), dados.descricao(), 0);
    }

    @Transactional
    public CategoriaResumo editar(UUID empresaId, UUID id, String nome, String descricao) {
        Dados dados = validar(nome, descricao);
        boolean outraComEsseNome = categorias.findByEmpresaIdAndNomeNormalizado(empresaId, dados.chave())
                .filter(existente -> !existente.getId().equals(id))
                .isPresent();
        if (outraComEsseNome) {
            throw nomeJaExiste(empresaId, dados);
        }
        if (atualizar(empresaId, id, dados) == 0) {
            throw new CategoriaNaoEncontradaException();
        }
        return new CategoriaResumo(id, dados.nome(), dados.descricao(), categorias.contarProdutos(empresaId, id));
    }

    @Transactional
    public void apagar(UUID empresaId, UUID id) {
        if (categorias.apagar(empresaId, id) == 0) {
            throw new CategoriaNaoEncontradaException();
        }
    }

    private int atualizar(UUID empresaId, UUID id, Dados dados) {
        try {
            return categorias.atualizar(id, empresaId, dados.nome(), dados.chave(), dados.descricao());
        } catch (DataIntegrityViolationException corrida) {
            // outra pessoa gravou o mesmo nome entre a checagem e o UPDATE; a transação já está abortada, sem como reler o nome
            throw new ConflitoNoCadastroException("Já existe uma categoria com esse nome.");
        }
    }

    private ConflitoNoCadastroException nomeJaExiste(UUID empresaId, Dados dados) {
        String existente = categorias.findByEmpresaIdAndNomeNormalizado(empresaId, dados.chave())
                .map(Categoria::getNome)
                .orElse(dados.nome());
        return new ConflitoNoCadastroException("Já existe a categoria “" + existente + "”.");
    }

    private static Dados validar(String nome, String descricao) {
        String nomeAparado = nome == null ? "" : nome.strip();
        if (nomeAparado.isEmpty()) {
            throw new CadastroInvalidoException("Informe o nome da categoria.");
        }
        if (nomeAparado.length() > MAXIMO_NOME) {
            throw new CadastroInvalidoException("O nome da categoria pode ter até " + MAXIMO_NOME + " caracteres.");
        }
        String descricaoAparada = descricao == null || descricao.isBlank() ? null : descricao.strip();
        if (descricaoAparada != null && descricaoAparada.length() > MAXIMO_DESCRICAO) {
            throw new CadastroInvalidoException("A descrição pode ter até " + MAXIMO_DESCRICAO + " caracteres.");
        }
        return new Dados(nomeAparado, Normalizacao.chave(nomeAparado), descricaoAparada);
    }

    private record Dados(String nome, String chave, String descricao) {
    }
}
