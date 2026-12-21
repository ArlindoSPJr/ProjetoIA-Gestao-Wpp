import type { VarianteProduto } from '../api/tipos'
import { formatarMoeda } from '../dominio/formatacao'
import styles from './VarianteRow.module.css'

type Nivel = 'ok' | 'baixo' | 'zerado' | 'inativa'

// Variante inativa fica apagada (o estoque dela não conta); senão zerado, baixo (limite da empresa, decidido pelo backend) ou ok.
function nivelDe(variante: VarianteProduto): Nivel {
  if (!variante.ativo) {
    return 'inativa'
  }
  if (variante.estoque === 0) {
    return 'zerado'
  }
  return variante.estoqueBaixo ? 'baixo' : 'ok'
}

export function VarianteRow({ variante }: { variante: VarianteProduto }) {
  return (
    <li className={styles.linha} data-nivel={nivelDe(variante)}>
      <span className={styles.nome}>{variante.ativo ? variante.nome : `${variante.nome} (inativa)`}</span>
      <span className={styles.preco}>{formatarMoeda(variante.preco)}</span>
      <span className={styles.estoque}>{`${variante.estoque} un.`}</span>
    </li>
  )
}
