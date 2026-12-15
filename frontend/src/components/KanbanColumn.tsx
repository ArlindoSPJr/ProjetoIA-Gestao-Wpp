import type { CartaoConversa } from '../hooks/useQuadro'
import {
  iniciais,
  previaDaMensagem,
  resumoCarrinho,
  seloDoPedido,
  tempoRelativo,
} from '../dominio/formatacao'
import { Avatar } from './Avatar'
import { Badge } from './Badge'
import { KanbanCard } from './KanbanCard'
import styles from './KanbanColumn.module.css'

type Props = {
  tom: 'espera' | 'humano' | 'bot'
  titulo: 'AGUARDANDO_HUMANO' | 'HUMANO' | 'BOT'
  textoVazio: string
  agora: number
  cartoes: CartaoConversa[]
}

function Cartao({ cartao, agora }: { cartao: CartaoConversa; agora: number }) {
  const selo = cartao.pedido ? seloDoPedido(cartao.pedido) : null
  return (
    <KanbanCard
      nome={cartao.nome}
      telefone={cartao.telefone}
      preview={previaDaMensagem(cartao.ultimaMensagem)}
      carrinho={resumoCarrinho(cartao.carrinho)}
      tempo={cartao.ultimaMensagem ? tempoRelativo(cartao.ultimaMensagem.criadoEm, agora) : ''}
      avatar={<Avatar tom="acento" iniciais={iniciais(cartao.nome)} />}
      badge={selo && <Badge estado={selo.estado} label={selo.label} />}
    />
  )
}

export function KanbanColumn({ tom, titulo, textoVazio, agora, cartoes }: Props) {
  return (
    <section className={styles.coluna} data-tom={tom} aria-label={titulo}>
      <div className={styles.cabecalho}>
        <span className={styles.ponto} />
        <span className={styles.codigo}>{titulo}</span>
        <span className={styles.contador}>{cartoes.length}</span>
      </div>
      <div className={styles.lista}>
        {cartoes.length === 0 ? (
          textoVazio !== '' && <p className={styles.vazio}>{textoVazio}</p>
        ) : (
          cartoes.map((cartao) => <Cartao key={cartao.conversaId} cartao={cartao} agora={agora} />)
        )}
      </div>
    </section>
  )
}
