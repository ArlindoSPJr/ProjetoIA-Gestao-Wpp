import type { PedidoNaLista } from '../api/tipos'
import { dataDoPedido, formatarMoeda, iniciais } from '../dominio/formatacao'
import { Avatar } from './Avatar'
import { BadgeStatusPedido } from './BadgeStatusPedido'
import styles from './PedidoRow.module.css'

type Props = { pedido: PedidoNaLista; agora: number; selecionado: boolean; aoSelecionar: () => void }

export function PedidoRow({ pedido, agora, selecionado, aoSelecionar }: Props) {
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
      <td className={styles.numero}>{`#${pedido.numero}`}</td>
      <td>
        <span className={styles.cliente}>
          <Avatar iniciais={iniciais(pedido.cliente)} />
          <span className={styles.nome}>{pedido.cliente}</span>
        </span>
      </td>
      <td className={styles.valor}>{pedido.quantidadeItens}</td>
      <td className={styles.valor}>{formatarMoeda(pedido.total)}</td>
      <td>
        <BadgeStatusPedido status={pedido.status} />
      </td>
      <td className={styles.data}>{dataDoPedido(pedido.criadoEm, agora)}</td>
    </tr>
  )
}
