import { PageHeader } from '../components/PageHeader'
import styles from './ProdutosPage.module.css'

// Espaço da tela de Produtos no menu; o catálogo (lista, filtros e painel) entra no ticket do catálogo.
export function ProdutosPage() {
  return (
    <main className={styles.principal}>
      <PageHeader titulo="Produtos" />
      <p className={styles.aviso}>O catálogo de produtos chega em breve.</p>
    </main>
  )
}
