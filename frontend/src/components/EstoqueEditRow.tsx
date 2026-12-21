import type { VarianteProduto } from '../api/tipos'
import styles from './EstoqueEditRow.module.css'

type Props = {
  variante: VarianteProduto
  valor: string
  alterado: boolean
  invalido: boolean
  disabled: boolean
  aoMudar: (valor: string) => void
}

// Uma variante no modo Ajustar estoque: o nome, o valor visto ("antes: N", só se mudou) e o campo com o valor novo.
export function EstoqueEditRow({ variante, valor, alterado, invalido, disabled, aoMudar }: Props) {
  const nome = variante.ativo ? variante.nome : `${variante.nome} (inativa)`
  return (
    <li className={styles.linha} data-alterado={alterado} data-inativa={!variante.ativo}>
      <span className={styles.nome}>
        <span>{nome}</span>
        {alterado && <span className={styles.antes}>{`antes: ${variante.estoque}`}</span>}
      </span>
      <input
        className={styles.campo}
        type="text"
        inputMode="numeric"
        aria-label={`Estoque de ${nome}`}
        aria-invalid={invalido}
        value={valor}
        disabled={disabled}
        onChange={(evento) => aoMudar(evento.target.value)}
      />
    </li>
  )
}
