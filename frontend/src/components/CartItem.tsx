import type { ItemPedido } from '../api/tipos'
import { formatarMoeda } from '../dominio/formatacao'
import { Badge } from './Badge'
import styles from './CartItem.module.css'

export function CartItem({ item }: { item: ItemPedido }) {
  return (
    <li className={styles.item}>
      <div className={styles.nome}>
        <div>{item.nome}</div>
        <div className={styles.detalhe}>{`${item.quantidade} × ${formatarMoeda(item.precoUnitario)}`}</div>
        {!item.disponivel && (
          <div className={styles.selo}>
            <Badge estado="espera" label="Indisponível · avise o cliente" />
          </div>
        )}
      </div>
      <span className={styles.subtotal}>{formatarMoeda(item.subtotal)}</span>
    </li>
  )
}
