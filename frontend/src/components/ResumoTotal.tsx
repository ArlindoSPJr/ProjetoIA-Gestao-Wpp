import { formatarMoeda } from '../dominio/formatacao'
import styles from './ResumoTotal.module.css'

// `frete` só aparece na entrega; nulo ali é "a definir" (o pedido ainda não foi validado).
type Props = { subtotalItens: number; exigeFrete: boolean; frete: number | null; total: number }

export function ResumoTotal({ subtotalItens, exigeFrete, frete, total }: Props) {
  return (
    <dl className={styles.resumo}>
      <div className={styles.linha}>
        <dt>Itens</dt>
        <dd className={styles.valor}>{formatarMoeda(subtotalItens)}</dd>
      </div>
      {exigeFrete && (
        <div className={styles.linha}>
          <dt>Frete</dt>
          <dd className={styles.valor}>{frete === null ? 'A definir' : formatarMoeda(frete)}</dd>
        </div>
      )}
      <div className={styles.total}>
        <dt>Total</dt>
        <dd className={styles.valor}>{formatarMoeda(total)}</dd>
      </div>
    </dl>
  )
}
