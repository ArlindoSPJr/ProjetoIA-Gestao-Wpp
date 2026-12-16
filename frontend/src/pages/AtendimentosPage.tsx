import { Sidebar } from '../components/Sidebar'
import { NavItem } from '../components/NavItem'
import { PageHeader } from '../components/PageHeader'
import { KanbanColumn } from '../components/KanbanColumn'
import { useAgora } from '../hooks/useAgora'
import { useEventosPainel } from '../hooks/useEventosPainel'
import { useQuadro } from '../hooks/useQuadro'
import styles from './AtendimentosPage.module.css'

export function AtendimentosPage() {
  const { quadro, erro, recarregar } = useQuadro()
  const agora = useAgora()
  useEventosPainel({ aoEvento: recarregar, aoReconectar: recarregar })
  // coluna que ainda não carregou não está "vazia": sem texto até o primeiro quadro chegar
  const vazio = (texto: string) => (quadro ? texto : '')

  return (
    <div className={styles.pagina}>
      <Sidebar>
        <NavItem ativo icone="atendimentos" label="Atendimentos" />
      </Sidebar>
      <main className={styles.principal}>
        <PageHeader titulo="Atendimentos" />
        {erro && (
          <p className={styles.erro} role="alert">
            Não foi possível carregar os atendimentos.
          </p>
        )}
        <div className={styles.quadro}>
          <KanbanColumn
            tom="espera"
            titulo="AGUARDANDO_HUMANO"
            textoVazio={vazio("Nenhuma conversa aguardando")}
            agora={agora}
            cartoes={quadro?.aguardandoHumano ?? []}
          />
          <KanbanColumn
            tom="humano"
            titulo="HUMANO"
            textoVazio={vazio("Nenhuma conversa com atendente")}
            agora={agora}
            cartoes={quadro?.humano ?? []}
          />
          <KanbanColumn
            tom="bot"
            titulo="BOT"
            textoVazio={vazio("Nenhuma conversa com o bot nas últimas 24h")}
            agora={agora}
            cartoes={quadro?.bot ?? []}
          />
        </div>
      </main>
    </div>
  )
}
