import type { PedidoResposta } from '../api/tipos'
import { MENSAGEM_FALHA_CARGA_PEDIDOS } from '../dominio/mensagens'
import { dataDoPedido, formatarEndereco, iniciais, tempoRelativo } from '../dominio/formatacao'
import type { Secao } from '../hooks/useSecao'
import { Avatar } from './Avatar'
import { BadgeStatusPedido } from './BadgeStatusPedido'
import { CartItem } from './CartItem'
import { InfoRow } from './InfoRow'
import { ResumoTotal } from './ResumoTotal'
import styles from './PainelPedido.module.css'

type Props = {
  selecionado: boolean
  pedido: Secao<PedidoResposta>
  agora: number
  aoFechar: () => void
}

type PropsDetalhe = { pedido: PedidoResposta; agora: number }

function Detalhe({ pedido, agora }: PropsDetalhe) {
  return (
    <>
      <header className={styles.cabecalho}>
        <Avatar tom="acento" iniciais={iniciais(pedido.cliente)} />
        <div className={styles.quem}>
          <div className={styles.titulo}>{`Pedido #${pedido.numero}`}</div>
          <div className={styles.subtitulo}>{`${pedido.cliente} · ${dataDoPedido(pedido.criadoEm, agora)}`}</div>
        </div>
      </header>
      <div className={styles.status}>
        <BadgeStatusPedido status={pedido.status} />
        <span className={styles.finalizado}>{`finalizado ${tempoRelativo(pedido.criadoEm, agora)}`}</span>
      </div>
      <dl className={styles.infos}>
        <InfoRow rotulo="Entrega" valor={pedido.formaEntrega} />
        <InfoRow rotulo="Pagamento" valor={pedido.formaPagamento} />
        {pedido.endereco !== null && <InfoRow rotulo="Endereço" valor={formatarEndereco(pedido.endereco)} />}
      </dl>
      <ul className={styles.itens}>
        {pedido.itens.map((item) => (
          <CartItem key={item.varianteId} item={item} />
        ))}
      </ul>
      <ResumoTotal
        subtotalItens={pedido.subtotalItens}
        exigeFrete={pedido.exigeEndereco}
        frete={pedido.frete}
        total={pedido.total}
      />
    </>
  )
}

// Sempre montado, como o `PainelLateral`: a tabela não muda de largura com a seleção.
export function PainelPedido({ selecionado, pedido, agora, aoFechar }: Props) {
  if (!selecionado) {
    return (
      <aside className={styles.painel} aria-label="Detalhe do pedido">
        <p className={styles.vazio}>Selecione um pedido para ver os detalhes</p>
      </aside>
    )
  }
  return (
    <aside className={styles.painel} aria-label="Detalhe do pedido">
      <div className={styles.barra}>
        <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
          ×
        </button>
      </div>
      <div className={styles.conteudo}>
        {pedido.dados !== null ? (
          <Detalhe pedido={pedido.dados} agora={agora} />
        ) : (
          <p className={styles.texto}>{pedido.erro ? MENSAGEM_FALHA_CARGA_PEDIDOS : 'Carregando…'}</p>
        )}
      </div>
    </aside>
  )
}
