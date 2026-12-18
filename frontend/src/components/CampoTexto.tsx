import { useId } from 'react'
import styles from './CampoTexto.module.css'

type Props = {
  rotulo: string
  valor: string
  aoMudar: (valor: string) => void
  // Várias linhas (descrição) em vez de uma (nome).
  multilinha?: boolean
  disabled?: boolean
}

export function CampoTexto({ rotulo, valor, aoMudar, multilinha = false, disabled = false }: Props) {
  const id = useId()
  return (
    <div className={styles.campo}>
      <label className={styles.rotulo} htmlFor={id}>
        {rotulo}
      </label>
      {multilinha ? (
        <textarea
          id={id}
          className={styles.entrada}
          rows={4}
          value={valor}
          disabled={disabled}
          onChange={(evento) => aoMudar(evento.target.value)}
        />
      ) : (
        <input
          id={id}
          className={styles.entrada}
          type="text"
          value={valor}
          disabled={disabled}
          onChange={(evento) => aoMudar(evento.target.value)}
        />
      )}
    </div>
  )
}
