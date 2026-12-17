import { useState } from 'react'
import type { Conversa, QuadroResposta } from '../api/tipos'
import { Sidebar } from '../components/Sidebar'
import { NavItem } from '../components/NavItem'
import { PageHeader } from '../components/PageHeader'
import { KanbanColumn } from '../components/KanbanColumn'
import { PainelLateral } from '../components/PainelLateral'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'
import { useAgora } from '../hooks/useAgora'
import { useAssumir } from '../hooks/useAssumir'
import { useDetalhe } from '../hooks/useDetalhe'
import { useEventosPainel } from '../hooks/useEventosPainel'
import type { EventoPainel } from '../hooks/useEventosPainel'
import { useQuadro } from '../hooks/useQuadro'
import styles from './AtendimentosPage.module.css'

function encontrarCartao(quadro: QuadroResposta | null, conversaId: string | null): Conversa | null {
  if (quadro === null || conversaId === null) {
    return null
  }
  const todas = [...quadro.aguardandoHumano, ...quadro.humano, ...quadro.bot]
  return todas.find((cartao) => cartao.conversaId === conversaId) ?? null
}

export function AtendimentosPage() {
  const { quadro, erro: erroQuadro, recarregar: recarregarQuadro, assumirLocal, desfazerAssumir } = useQuadro()
  const agora = useAgora()
  const [selecionadaId, setSelecionadaId] = useState<string | null>(null)
  // a conversa sumiu (404): fecha o painel e o quadro mostra o que existe agora
  const fecharERecarregar = () => {
    setSelecionadaId(null)
    void recarregarQuadro()
  }
  // o painel mostra o card do quadro atual; se ele some do quadro recarregado, a seleção se desfaz
  const cartao = encontrarCartao(quadro, selecionadaId)
  if (selecionadaId !== null && quadro !== null && cartao === null) {
    setSelecionadaId(null)
  }
  const { chamado, complemento, recarregar: recarregarDetalhe } = useDetalhe(cartao, fecharERecarregar)
  const { assumir, aviso } = useAssumir({
    conversaId: selecionadaId,
    aplicar: assumirLocal,
    desfazer: desfazerAssumir,
    aposConflito: () => void recarregarQuadro(),
    // o POST pode voltar depois de o atendente abrir outra conversa: só fecha o painel se ainda é a dela
    aoNaoEncontrada: (conversaId) => {
      setSelecionadaId((atual) => (atual === conversaId ? null : atual))
      void recarregarQuadro()
    },
  })
  // todo evento recarrega o quadro; o painel só quando é do cliente da conversa aberta e não é o assumir
  // (assumir não muda chamado, pedido nem carrinho, e o painel já mostra HUMANO)
  const aoEvento = ({ tipo, clienteId }: EventoPainel) => {
    void recarregarQuadro()
    if (cartao !== null && clienteId === cartao.clienteId && tipo !== 'CONVERSA_ASSUMIDA') {
      void recarregarDetalhe()
    }
  }
  // eventos perdidos na queda só voltam pela recarga: quadro e painel aberto
  const aoReconectar = () => {
    void recarregarQuadro()
    void recarregarDetalhe()
  }
  useEventosPainel({ aoEvento, aoReconectar })
  // coluna que ainda não carregou não está "vazia": sem texto até o primeiro quadro chegar
  const vazio = (texto: string) => (quadro ? texto : '')

  return (
    <div className={styles.pagina}>
      <Sidebar>
        <NavItem ativo icone="atendimentos" label="Atendimentos" />
      </Sidebar>
      <main className={styles.principal}>
        <PageHeader titulo="Atendimentos" />
        {(erroQuadro || chamado.erro || complemento.erro) && (
          <p className={styles.erro} role="alert">
            {MENSAGEM_FALHA_CARGA}
          </p>
        )}
        <div className={styles.corpo}>
          <div className={styles.quadro}>
            <KanbanColumn
              tom="espera"
              titulo="AGUARDANDO_HUMANO"
              textoVazio={vazio("Nenhuma conversa aguardando")}
              agora={agora}
              cartoes={quadro?.aguardandoHumano ?? []}
              selecionadaId={selecionadaId}
              aoSelecionar={setSelecionadaId}
            />
            <KanbanColumn
              tom="humano"
              titulo="HUMANO"
              textoVazio={vazio("Nenhuma conversa com atendente")}
              agora={agora}
              cartoes={quadro?.humano ?? []}
              selecionadaId={selecionadaId}
              aoSelecionar={setSelecionadaId}
            />
            <KanbanColumn
              tom="bot"
              titulo="BOT"
              textoVazio={vazio("Nenhuma conversa com o bot nas últimas 24h")}
              agora={agora}
              cartoes={quadro?.bot ?? []}
              selecionadaId={selecionadaId}
              aoSelecionar={setSelecionadaId}
            />
          </div>
          <PainelLateral
            cartao={cartao}
            chamado={chamado}
            complemento={complemento}
            agora={agora}
            aviso={aviso}
            aoAssumir={assumir}
            aoFechar={() => setSelecionadaId(null)}
          />
        </div>
      </main>
    </div>
  )
}
