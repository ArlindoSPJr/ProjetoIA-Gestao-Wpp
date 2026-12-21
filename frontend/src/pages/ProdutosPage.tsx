import { useState } from 'react'
import type { FiltroProdutos, SituacaoProduto } from '../api/tipos'
import { Button } from '../components/Button'
import { FiltroSelect } from '../components/FiltroSelect'
import { ModalProduto } from '../components/ModalProduto'
import { PageHeader } from '../components/PageHeader'
import { PainelProduto } from '../components/PainelProduto'
import { ProdutoRow } from '../components/ProdutoRow'
import { SearchField } from '../components/SearchField'
import { Segmented } from '../components/Segmented'
import { textoDoRodape } from '../dominio/formatacao'
import { MENSAGEM_FALHA_CARGA_PRODUTOS } from '../dominio/mensagens'
import { useAjusteEstoque } from '../hooks/useAjusteEstoque'
import { useCategorias } from '../hooks/useCategorias'
import { useProdutoSelecionado } from '../hooks/useProdutoSelecionado'
import { useProdutos } from '../hooks/useProdutos'
import { useValorAtrasado } from '../hooks/useValorAtrasado'
import styles from './ProdutosPage.module.css'

const TAMANHO_PAGINA = 10
const ESPERA_DA_BUSCA_MS = 300

type Aba = 'TODOS' | NonNullable<FiltroProdutos['situacao']>

const ABAS: { valor: Aba; label: string }[] = [
  { valor: 'TODOS', label: 'Todos' },
  { valor: 'ESTOQUE_BAIXO', label: 'Estoque baixo' },
  { valor: 'ESGOTADO', label: 'Esgotados' },
]

const COLUNAS = ['Produto', 'Variantes', 'Preço', 'Unidades', 'Estoque']

// A situação das abas é a mesma do selo, mas o catálogo só filtra por estas duas (RN12).
const situacaoDaAba = (aba: Aba): FiltroProdutos['situacao'] => (aba === 'TODOS' ? null : (aba satisfies SituacaoProduto))

export function ProdutosPage() {
  const [buscaDigitada, setBuscaDigitada] = useState('')
  const busca = useValorAtrasado(buscaDigitada, ESPERA_DA_BUSCA_MS)
  const [categoria, setCategoria] = useState('todas')
  const [aba, setAba] = useState<Aba>('TODOS')
  const [pagina, setPagina] = useState(0)
  // Outro filtro, outra lista: a página volta à 0 quando o filtro muda (a busca muda atrasada, junto com a requisição).
  const chaveDoFiltro = JSON.stringify([busca.trim(), categoria, aba])
  const [chaveAnterior, setChaveAnterior] = useState(chaveDoFiltro)
  if (chaveAnterior !== chaveDoFiltro) {
    setChaveAnterior(chaveDoFiltro)
    setPagina(0)
  }
  const [selecionadoId, setSelecionadoId] = useState<string | null>(null)
  const [criando, setCriando] = useState(false)
  const [editando, setEditando] = useState(false)
  const { lista: categorias, recarregar: recarregarCategorias } = useCategorias()
  const { lista, recarregar: recarregarLista } = useProdutos({ busca, categoria, situacao: situacaoDaAba(aba) }, pagina)
  // o produto sumiu (404): fecha o painel e a lista mostra o que existe agora
  const {
    produto,
    recarregar: recarregarDetalhe,
    substituir,
  } = useProdutoSelecionado(selecionadoId, () => {
    setSelecionadoId(null)
    setEditando(false)
    void recarregarLista()
  })
  const acaoEstoque = useAjusteEstoque({
    produtoId: selecionadoId,
    // o corpo da resposta já é o detalhe novo: não busca de novo; só a lista (unidades e situação) recarrega
    aoSucesso: (novo) => {
      substituir(novo)
      void recarregarLista()
    },
    // 409: o painel mostra os valores atuais e continua em edição; só recarrega o detalhe se ainda é o do produto
    aoConflito: (id) => {
      if (id === selecionadoId) {
        void recarregarDetalhe()
      }
      void recarregarLista()
    },
    // o PUT pode voltar depois de o atendente abrir outro produto: só fecha o painel se ainda é o dele
    aoNaoEncontrado: (id) => {
      setSelecionadoId((atual) => (atual === id ? null : atual))
      void recarregarLista()
    },
  })

  const produtos = lista.dados?.produtos ?? []
  const total = lista.dados?.totalProdutos ?? 0
  const naUltima = (pagina + 1) * TAMANHO_PAGINA >= total
  const opcoesDeCategoria = [
    { valor: 'todas', label: 'Todas' },
    { valor: 'sem', label: 'Sem categoria' },
    ...(categorias.dados ?? []).map((c) => ({ valor: c.id, label: c.nome })),
  ]

  return (
    <main className={styles.principal}>
      <PageHeader
        titulo="Produtos"
        acoes={
          <div className={styles.acoes}>
            <SearchField placeholder="Buscar produto, SKU ou valor" valor={buscaDigitada} aoMudar={setBuscaDigitada} />
            <FiltroSelect rotulo="Categoria" valor={categoria} opcoes={opcoesDeCategoria} aoMudar={setCategoria} />
            <Button tone="ghost" label="Novo produto" onClick={() => setCriando(true)} />
          </div>
        }
      />
      {lista.erro && (
        <p className={styles.erro} role="alert">
          {MENSAGEM_FALHA_CARGA_PRODUTOS}
        </p>
      )}
      <div className={styles.corpo}>
        <section className={styles.lista} aria-label="Catálogo de produtos">
          <div className={styles.titulos}>
            <div>
              <h2 className={styles.titulo}>Catálogo</h2>
              <p className={styles.subtitulo}>
                Estoque baixo: alguma variante ativa com poucas unidades (o limite fica em Configurações).
              </p>
            </div>
            <Segmented rotulo="Filtro por situação" opcoes={ABAS} valor={aba} aoMudar={setAba} />
          </div>
          <div className={styles.tabela}>
            <table>
              <thead>
                <tr>
                  {COLUNAS.map((coluna) => (
                    <th key={coluna} scope="col">
                      {coluna}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {produtos.map((linha) => (
                  <ProdutoRow
                    key={linha.id}
                    produto={linha}
                    selecionado={linha.id === selecionadoId}
                    aoSelecionar={() => setSelecionadoId(linha.id)}
                  />
                ))}
              </tbody>
            </table>
            {lista.dados !== null && produtos.length === 0 && <p className={styles.vazio}>Nenhum produto</p>}
            {lista.dados === null && !lista.erro && <p className={styles.vazio}>Carregando…</p>}
          </div>
          <footer className={styles.rodape}>
            <span>{lista.dados === null ? '' : textoDoRodape(pagina, produtos.length, total, TAMANHO_PAGINA)}</span>
            <div className={styles.paginacao}>
              <Button tone="ghost" label="Anterior" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)} />
              <Button tone="ghost" label="Próxima" disabled={naUltima} onClick={() => setPagina(pagina + 1)} />
            </div>
          </footer>
        </section>
        <PainelProduto
          selecionado={selecionadoId !== null}
          produto={produto}
          acao={acaoEstoque}
          aoFechar={() => setSelecionadoId(null)}
          aoEditar={() => setEditando(true)}
        />
      </div>
      {editando && produto.dados !== null && (
        <ModalProduto
          categorias={categorias.dados ?? []}
          produto={produto.dados}
          aoFechar={() => setEditando(false)}
          // 200: o corpo já é o produto novo; o painel o mostra sem buscar de novo e a lista (preço, unidades) recarrega
          aoEditado={(novo) => {
            setEditando(false)
            substituir(novo)
            void recarregarLista()
          }}
          // 409: o modal fica aberto com o aviso; o painel e a lista passam a mostrar o que está no banco
          aoConflito={() => {
            void recarregarDetalhe()
            void recarregarLista()
          }}
          // o produto sumiu: fecha o modal e o painel
          aoNaoEncontrado={() => {
            setEditando(false)
            setSelecionadoId(null)
            void recarregarLista()
          }}
          aoCategoriaCriada={() => void recarregarCategorias()}
        />
      )}
      {criando && (
        <ModalProduto
          categorias={categorias.dados ?? []}
          aoFechar={() => setCriando(false)}
          // 201: o modal fecha e a lista mostra o produto novo
          aoCriado={() => {
            setCriando(false)
            void recarregarLista()
          }}
          aoCategoriaCriada={() => void recarregarCategorias()}
        />
      )}
    </main>
  )
}
