import type { ProdutoNaLista } from '../api/tipos'
import { formatarFaixaDePreco } from '../dominio/formatacao'
import { BadgeSituacao } from './BadgeSituacao'
import { IconeProduto } from './IconeProduto'
import styles from './ProdutoRow.module.css'

type Props = { produto: ProdutoNaLista; selecionado: boolean; aoSelecionar: () => void }

// Linha da tabela do catálogo; o subtítulo é a categoria (ou "Sem categoria") e os nomes das opções.
export function ProdutoRow({ produto, selecionado, aoSelecionar }: Props) {
  const subtitulo = [produto.categoria ?? 'Sem categoria', ...produto.opcoes].join(' · ')
  return (
    <tr
      className={styles.linha}
      data-selecionado={selecionado ? 'sim' : 'nao'}
      aria-current={selecionado ? 'true' : undefined}
      tabIndex={0}
      onClick={aoSelecionar}
      onKeyDown={(evento) => {
        if (evento.key === 'Enter' || evento.key === ' ') {
          evento.preventDefault()
          aoSelecionar()
        }
      }}
    >
      <td>
        <span className={styles.produto}>
          <IconeProduto />
          <span className={styles.textos}>
            <span className={styles.nome}>{produto.nome}</span>
            <span className={styles.subtitulo}>{subtitulo}</span>
          </span>
        </span>
      </td>
      <td className={styles.numero}>{produto.variantesAtivas}</td>
      <td className={styles.numero}>{formatarFaixaDePreco(produto.precoMinimo, produto.precoMaximo)}</td>
      <td className={styles.numero}>{`${produto.unidades} un.`}</td>
      <td>
        <BadgeSituacao situacao={produto.situacao} />
      </td>
    </tr>
  )
}
