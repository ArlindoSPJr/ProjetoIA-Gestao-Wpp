import type { ProdutoDetalhe } from '../api/tipos'
import { formatarFaixaDePreco } from '../dominio/formatacao'
import { MENSAGEM_FALHA_CARGA_PRODUTO } from '../dominio/mensagens'
import type { Secao } from '../hooks/useSecao'
import { BadgeSituacao } from './BadgeSituacao'
import { IconeProduto } from './IconeProduto'
import { InfoRow } from './InfoRow'
import { VarianteRow } from './VarianteRow'
import styles from './PainelProduto.module.css'

type Props = { selecionado: boolean; produto: Secao<ProdutoDetalhe>; aoFechar: () => void }

const textoDeVariantes = (quantidade: number) => `${quantidade} ${quantidade === 1 ? 'variante' : 'variantes'}`

function Detalhe({ produto }: { produto: ProdutoDetalhe }) {
  const opcoes = produto.opcoes.map((opcao) => opcao.nome)
  return (
    <>
      <div className={styles.conteudo}>
        <header className={styles.cabecalho}>
          <IconeProduto />
          <div className={styles.quem}>
            <div className={styles.titulo}>{produto.nome}</div>
            <div className={styles.subtitulo}>{[textoDeVariantes(produto.variantes.length), ...opcoes].join(' · ')}</div>
          </div>
        </header>
        <div>
          <BadgeSituacao situacao={produto.situacao} />
        </div>
        <dl className={styles.infos}>
          <InfoRow rotulo="Categoria" valor={produto.categoria ?? 'Sem categoria'} />
          <InfoRow rotulo="Preço" valor={formatarFaixaDePreco(produto.precoMinimo, produto.precoMaximo)} />
          <InfoRow rotulo="Situação" valor={produto.ativo ? 'Ativo, o bot oferece' : 'Inativo, o bot não oferece'} />
        </dl>
        {produto.descricao !== null && <p className={styles.descricao}>{produto.descricao}</p>}
        <div className={styles.secao}>
          <h2 className={styles.secaoTitulo}>Variantes</h2>
          <span className={styles.secaoDica}>preço · estoque</span>
        </div>
        <ul className={styles.variantes}>
          {produto.variantes.map((variante) => (
            <VarianteRow key={variante.id} variante={variante} />
          ))}
        </ul>
      </div>
      <footer className={styles.rodape}>
        <span>Estoque total</span>
        <span className={styles.total}>{`${produto.unidades} un.`}</span>
      </footer>
    </>
  )
}

// Só leitura. Sempre montado, como o `PainelPedido`: a tabela não muda de largura com a seleção.
export function PainelProduto({ selecionado, produto, aoFechar }: Props) {
  if (!selecionado) {
    return (
      <aside className={styles.painel} aria-label="Detalhe do produto">
        <p className={styles.vazio}>Selecione um produto para ver os detalhes</p>
      </aside>
    )
  }
  return (
    <aside className={styles.painel} aria-label="Detalhe do produto">
      <div className={styles.barra}>
        <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
          ×
        </button>
      </div>
      {produto.dados !== null ? (
        <Detalhe produto={produto.dados} />
      ) : (
        <div className={styles.conteudo}>
          <p className={styles.texto}>{produto.erro ? MENSAGEM_FALHA_CARGA_PRODUTO : 'Carregando…'}</p>
        </div>
      )}
    </aside>
  )
}
