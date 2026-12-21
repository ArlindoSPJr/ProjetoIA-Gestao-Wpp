import styles from './SearchField.module.css'

type Props = { placeholder: string; valor: string; aoMudar: (valor: string) => void }

// Campo de busca do cabeçalho da página; o placeholder também é o nome acessível.
export function SearchField({ placeholder, valor, aoMudar }: Props) {
  return (
    <input
      type="search"
      className={styles.campo}
      aria-label={placeholder}
      placeholder={placeholder}
      value={valor}
      onChange={(evento) => aoMudar(evento.target.value)}
    />
  )
}
