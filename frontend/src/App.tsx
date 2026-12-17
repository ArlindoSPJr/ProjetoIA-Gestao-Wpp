import { useState } from 'react'
import { NavItem } from './components/NavItem'
import { Sidebar } from './components/Sidebar'
import { AtendimentosPage } from './pages/AtendimentosPage'
import { PedidosPage } from './pages/PedidosPage'
import styles from './App.module.css'

type Tela = 'atendimentos' | 'pedidos'

// A tela atual é estado React (sem router: são duas telas). Cada página só existe montada enquanto é a atual,
// então a de Atendimentos fecha a conexão SSE ao sair e a de Pedidos nunca abre uma.
export function App() {
  const [tela, setTela] = useState<Tela>('atendimentos')

  return (
    <div className={styles.pagina}>
      <Sidebar>
        <NavItem
          ativo={tela === 'atendimentos'}
          icone="atendimentos"
          label="Atendimentos"
          aoClicar={() => setTela('atendimentos')}
        />
        <NavItem ativo={tela === 'pedidos'} icone="pedidos" label="Pedidos" aoClicar={() => setTela('pedidos')} />
      </Sidebar>
      {tela === 'atendimentos' ? <AtendimentosPage /> : <PedidosPage />}
    </div>
  )
}
