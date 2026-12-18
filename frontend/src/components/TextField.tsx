import { useId } from 'react'
import styles from './TextField.module.css'

type Props = {
  rotulo: string
  valor: string
  aoMudar: (valor: string) => void
  erro: string | null
  disabled?: boolean
}

// Campo de preço: prefixo "R$", teclado decimal e o erro, se houver, logo abaixo (ligado ao campo por aria).
export function TextField({ rotulo, valor, aoMudar, erro, disabled = false }: Props) {
  const id = useId()
  const idErro = `${id}-erro`
  return (
    <div className={styles.campo}>
      <label className={styles.rotulo} htmlFor={id}>
        {rotulo}
      </label>
      <div className={styles.entrada} data-invalido={erro !== null}>
        <span className={styles.prefixo}>R$</span>
        <input
          id={id}
          className={styles.input}
          type="text"
          inputMode="decimal"
          placeholder="0,00"
          value={valor}
          disabled={disabled}
          aria-invalid={erro !== null}
          aria-describedby={erro === null ? undefined : idErro}
          onChange={(evento) => aoMudar(evento.target.value)}
        />
      </div>
      {erro !== null && (
        <p id={idErro} className={styles.erro} role="alert">
          {erro}
        </p>
      )}
    </div>
  )
}
