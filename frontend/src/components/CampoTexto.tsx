import { useId } from 'react'
import styles from './CampoTexto.module.css'

type Props = {
  rotulo: string
  valor: string
  aoMudar: (valor: string) => void
  // Várias linhas (descrição) em vez de uma (nome).
  multilinha?: boolean
  disabled?: boolean
  // Texto de apoio abaixo do campo (ex.: a unidade e o que o zero faz).
  ajuda?: string
  // Mensagem de erro abaixo do campo (lida como alerta); troca a ajuda enquanto existir.
  erro?: string | null
}

export function CampoTexto({ rotulo, valor, aoMudar, multilinha = false, disabled = false, ajuda, erro = null }: Props) {
  const id = useId()
  const idNota = `${id}-nota`
  const comNota = erro !== null || ajuda !== undefined
  const atributos = {
    id,
    className: styles.entrada,
    value: valor,
    disabled,
    'aria-invalid': erro !== null,
    'aria-describedby': comNota ? idNota : undefined,
    onChange: (evento: { target: { value: string } }) => aoMudar(evento.target.value),
  }
  return (
    <div className={styles.campo}>
      <label className={styles.rotulo} htmlFor={id}>
        {rotulo}
      </label>
      {multilinha ? <textarea {...atributos} rows={4} /> : <input {...atributos} type="text" />}
      {erro !== null ? (
        <p id={idNota} className={styles.erro} role="alert">
          {erro}
        </p>
      ) : (
        ajuda !== undefined && (
          <p id={idNota} className={styles.ajuda}>
            {ajuda}
          </p>
        )
      )}
    </div>
  )
}
