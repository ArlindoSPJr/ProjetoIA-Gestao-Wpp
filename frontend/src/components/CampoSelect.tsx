import { useId } from 'react'
import styles from './CampoTexto.module.css'

type Props = {
  rotulo: string
  valor: string
  opcoes: { valor: string; label: string }[]
  aoMudar: (valor: string) => void
  disabled?: boolean
}

// Lista de escolha com rótulo, no mesmo visual do CampoTexto.
export function CampoSelect({ rotulo, valor, opcoes, aoMudar, disabled = false }: Props) {
  const id = useId()
  return (
    <div className={styles.campo}>
      <label className={styles.rotulo} htmlFor={id}>
        {rotulo}
      </label>
      <select id={id} className={styles.entrada} value={valor} disabled={disabled} onChange={(evento) => aoMudar(evento.target.value)}>
        {opcoes.map((opcao) => (
          <option key={opcao.valor} value={opcao.valor}>
            {opcao.label}
          </option>
        ))}
      </select>
    </div>
  )
}
