import type { ReactNode } from 'react'
import type { CarrinhoResposta, Conversa, ConversaDetalhe, MotivoChamado, PedidoResposta } from '../api/tipos'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'
import { formatarMoeda, tempoRelativo, textoMotivo, textoStatusPedido } from '../dominio/formatacao'
import type { Complemento } from '../hooks/useDetalhe'
import type { Secao } from '../hooks/useSecao'
import { Button } from './Button'
import { PanelHeader } from './PanelHeader'
import styles from './PainelLateral.module.css'

type Props = {
  cartao: Conversa | null
  chamado: Secao<ConversaDetalhe>
  complemento: Secao<Complemento>
  agora: number
  aviso: string | null
  aoAssumir: () => void
  aoFechar: () => void
}

type PropsChamado = { motivos: MotivoChamado[]; criadoEm: string; agora: number }

function SecaoChamado({ motivos, criadoEm, agora }: PropsChamado) {
  return (
    <section className={styles.secao}>
      <h3 className={styles.titulo}>{`Chamado ${tempoRelativo(criadoEm, agora)}`}</h3>
      <ul className={styles.lista}>
        {motivos.map((motivo) => (
          <li key={motivo}>{textoMotivo(motivo)}</li>
        ))}
      </ul>
    </section>
  )
}

function SecaoPedido({ pedido }: { pedido: PedidoResposta }) {
  return (
    <section className={styles.secao}>
      <h3 className={styles.titulo}>Pedido</h3>
      <p className={styles.destaque}>{`Pedido #${pedido.numero}`}</p>
      <p className={styles.texto}>{textoStatusPedido(pedido.status)}</p>
      <p className={styles.texto}>{`Entrega: ${pedido.formaEntrega}`}</p>
      <p className={styles.texto}>{`Pagamento: ${pedido.formaPagamento}`}</p>
    </section>
  )
}

function SecaoCarrinho({ carrinho }: { carrinho: CarrinhoResposta }) {
  return (
    <section className={styles.secao}>
      <h3 className={styles.titulo}>Carrinho</h3>
      {carrinho.itens.length === 0 ? (
        <p className={styles.texto}>Carrinho vazio</p>
      ) : (
        <>
          <ul className={styles.itens}>
            {carrinho.itens.map((item) => (
              <li key={item.varianteId} className={styles.item}>
                <span className={styles.nomeItem}>{item.nome}</span>
                <span className={styles.quantidade}>{`${item.quantidade}×`}</span>
                <span className={styles.valor}>{formatarMoeda(item.subtotal)}</span>
              </li>
            ))}
          </ul>
          <p className={styles.total}>
            <span>Total</span>
            <span className={styles.valor}>{formatarMoeda(carrinho.total)}</span>
          </p>
        </>
      )}
    </section>
  )
}

type PropsCarga<T> = { titulo: string; secao: Secao<T>; mostrar: (dados: T) => ReactNode }

// Cada seção tem a sua carga: com dados mostra o conteúdo; sem dados, a falha ou "Carregando…" sob o título.
function Carga<T>({ titulo, secao, mostrar }: PropsCarga<T>) {
  if (secao.dados !== null) {
    return <>{mostrar(secao.dados)}</>
  }
  return (
    <section className={styles.secao}>
      <h3 className={styles.titulo}>{titulo}</h3>
      <p className={styles.texto}>{secao.erro ? MENSAGEM_FALHA_CARGA : 'Carregando…'}</p>
    </section>
  )
}

function mostrarChamado(chamado: ConversaDetalhe, agora: number) {
  return chamado.chamadoCriadoEm === null ? null : (
    <SecaoChamado motivos={chamado.motivos} criadoEm={chamado.chamadoCriadoEm} agora={agora} />
  )
}

function mostrarComplemento(complemento: Complemento) {
  return complemento.tipo === 'pedido' ? (
    <SecaoPedido pedido={complemento.pedido} />
  ) : (
    <SecaoCarrinho carrinho={complemento.carrinho} />
  )
}

// O topo (nome, telefone, estado) é do card e aparece no clique; o resto carrega por seção.
type PropsConteudo = Pick<Props, 'chamado' | 'complemento' | 'agora' | 'aviso'> & { cartao: Conversa }

function Conteudo({ cartao, chamado, complemento, agora, aviso }: PropsConteudo) {
  return (
    <div className={styles.conteudo}>
      <PanelHeader nome={cartao.nome} telefone={cartao.telefone} estado={cartao.estado} />
      <Carga titulo="Chamado" secao={chamado} mostrar={(dados) => mostrarChamado(dados, agora)} />
      <Carga
        titulo={cartao.pedidoId === null ? 'Carrinho' : 'Pedido'}
        secao={complemento}
        mostrar={mostrarComplemento}
      />
      {aviso !== null && (
        <p className={styles.aviso} role="alert">
          {aviso}
        </p>
      )}
    </div>
  )
}

// Sempre montado: o quadro não muda de largura com a seleção. O × existe com qualquer seleção.
export function PainelLateral({ cartao, chamado, complemento, agora, aviso, aoAssumir, aoFechar }: Props) {
  return (
    <aside className={styles.painel} aria-label="Detalhe da conversa">
      {cartao === null ? (
        <p className={styles.vazio}>Selecione um atendimento para ver os detalhes</p>
      ) : (
        <>
          <div className={styles.barra}>
            <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
              ×
            </button>
          </div>
          <Conteudo
            cartao={cartao}
            chamado={chamado}
            complemento={complemento}
            agora={agora}
            aviso={aviso}
          />
          {cartao.estado === 'AGUARDANDO_HUMANO' && (
            <footer className={styles.rodape}>
              <Button label="Assumir atendimento" onClick={aoAssumir} />
            </footer>
          )}
        </>
      )}
    </aside>
  )
}
