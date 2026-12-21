import { useState } from 'react'
import type { StatusPedido } from '../api/tipos'
import { PageHeader } from '../components/PageHeader'
import { PainelPedido } from '../components/PainelPedido'
import { PedidoRow } from '../components/PedidoRow'
import { Button } from '../components/Button'
import { Segmented } from '../components/Segmented'
import { textoDoRodape } from '../dominio/formatacao'
import { MENSAGEM_FALHA_CARGA_PEDIDOS } from '../dominio/mensagens'
import { useAcaoPedido } from '../hooks/useAcaoPedido'
import { useAgora } from '../hooks/useAgora'
import { usePedidoSelecionado } from '../hooks/usePedidoSelecionado'
import { usePedidos } from '../hooks/usePedidos'
import styles from './PedidosPage.module.css'

const TAMANHO_PAGINA = 10

type Filtro = 'TODOS' | StatusPedido

const ABAS: { valor: Filtro; label: string }[] = [
  { valor: 'TODOS', label: 'Todos' },
  { valor: 'AGUARDANDO_VALIDACAO', label: 'A validar' },
  { valor: 'AGUARDANDO_PAGAMENTO', label: 'A pagar' },
  { valor: 'CONCLUIDO', label: 'Concluídos' },
  { valor: 'CANCELADO', label: 'Cancelados' },
]

const COLUNAS = ['Pedido', 'Cliente', 'Itens', 'Total', 'Estado', 'Criado']

export function PedidosPage() {
  const agora = useAgora()
  const [filtro, setFiltro] = useState<Filtro>('TODOS')
  const [pagina, setPagina] = useState(0)
  const [selecionadoId, setSelecionadoId] = useState<string | null>(null)
  const { lista, recarregar: recarregarLista } = usePedidos(filtro === 'TODOS' ? null : filtro, pagina)
  // o pedido sumiu (404): fecha o painel e a lista mostra o que existe agora
  const {
    pedido,
    recarregar: recarregarDetalhe,
    substituir,
  } = usePedidoSelecionado(selecionadoId, () => {
    setSelecionadoId(null)
    void recarregarLista()
  })
  const acao = useAcaoPedido({
    pedidoId: selecionadoId,
    // o corpo da resposta já é o detalhe novo: não busca de novo; só a lista recarrega, uma vez (RN16)
    aoSucesso: (novo) => {
      substituir(novo)
      void recarregarLista()
    },
    // o detalhe só recarrega se ainda é o do pedido que deu conflito (o atendente pode ter aberto outro)
    aoConflito: (id) => {
      if (id === selecionadoId) {
        void recarregarDetalhe()
      }
      void recarregarLista()
    },
    // o POST pode voltar depois de o atendente abrir outro pedido: só fecha o painel se ainda é o dele
    aoNaoEncontrado: (id) => {
      setSelecionadoId((atual) => (atual === id ? null : atual))
      void recarregarLista()
    },
  })
  // a página antiga pode não existir no filtro novo; o painel continua aberto
  const trocarAba = (novo: Filtro) => {
    setFiltro(novo)
    setPagina(0)
  }
  const pedidos = lista.dados?.pedidos ?? []
  const total = lista.dados?.totalPedidos ?? 0
  const naUltima = (pagina + 1) * TAMANHO_PAGINA >= total

  return (
    <main className={styles.principal}>
      <PageHeader titulo="Pedidos" />
      {lista.erro && (
        <p className={styles.erro} role="alert">
          {MENSAGEM_FALHA_CARGA_PEDIDOS}
        </p>
      )}
      <div className={styles.corpo}>
        <section className={styles.lista} aria-label="Lista de pedidos">
          <Segmented rotulo="Filtro por status" opcoes={ABAS} valor={filtro} aoMudar={trocarAba} />
          <div className={styles.tabela}>
            <table>
              <thead>
                <tr>
                  {COLUNAS.map((coluna) => (
                    <th key={coluna} scope="col">
                      {coluna}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {pedidos.map((linha) => (
                  <PedidoRow
                    key={linha.id}
                    pedido={linha}
                    agora={agora}
                    selecionado={linha.id === selecionadoId}
                    aoSelecionar={() => setSelecionadoId(linha.id)}
                  />
                ))}
              </tbody>
            </table>
            {lista.dados !== null && pedidos.length === 0 && <p className={styles.vazio}>Nenhum pedido</p>}
            {lista.dados === null && !lista.erro && <p className={styles.vazio}>Carregando…</p>}
          </div>
          <footer className={styles.rodape}>
            <span>{lista.dados === null ? '' : textoDoRodape(pagina, pedidos.length, total, TAMANHO_PAGINA)}</span>
            <div className={styles.paginacao}>
              <Button tone="ghost" label="Anterior" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)} />
              <Button
                tone="ghost"
                label="Próxima"
                disabled={naUltima}
                onClick={() => setPagina(pagina + 1)}
              />
            </div>
          </footer>
        </section>
        <PainelPedido
          selecionado={selecionadoId !== null}
          pedido={pedido}
          agora={agora}
          acao={acao}
          aoFechar={() => setSelecionadoId(null)}
        />
      </div>
    </main>
  )
}
