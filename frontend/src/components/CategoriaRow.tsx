import type { Categoria } from '../api/tipos'
import styles from './CategoriaRow.module.css'

type Props = { categoria: Categoria; aoEditar: () => void; aoApagar: () => void }

// Linha da tabela de categorias; descrição vazia aparece como "—".
export function CategoriaRow({ categoria, aoEditar, aoApagar }: Props) {
  return (
    <tr className={styles.linha}>
      <td className={styles.nome}>{categoria.nome}</td>
      <td className={styles.descricao}>{categoria.descricao ?? '—'}</td>
      <td className={styles.quantidade}>{categoria.quantidadeProdutos}</td>
      <td>
        <span className={styles.acoes}>
          <button type="button" className={styles.acao} aria-label={`Editar ${categoria.nome}`} onClick={aoEditar}>
            Editar
          </button>
          <button
            type="button"
            className={styles.acao}
            data-perigo="sim"
            aria-label={`Apagar ${categoria.nome}`}
            onClick={aoApagar}
          >
            Apagar
          </button>
        </span>
      </td>
    </tr>
  )
}
