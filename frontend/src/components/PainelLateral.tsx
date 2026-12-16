import type { CarrinhoResposta, MotivoChamado, PedidoResposta, UltimaMensagem } from '../api/tipos'
import { MENSAGEM_FALHA_CARGA } from '../dominio/mensagens'
import { formatarMoeda, tempoRelativo, textoMotivo, textoStatusPedido } from '../dominio/formatacao'
import type { Detalhe } from '../hooks/useDetalhe'
import { Button } from './Button'
import { PanelHeader } from './PanelHeader'
import styles from './PainelLateral.module.css'

type Props = {
  detalhe: Detalhe | null
  selecionada: boolean
  carregando: boolean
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

function SecaoUltimaMensagem({ mensagem }: { mensagem: UltimaMensagem }) {
  return (
    <section className={styles.secao}>
      <h3 className={styles.titulo}>Última mensagem do cliente</h3>
      <p className={styles.texto}>{mensagem.texto}</p>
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

function Conteudo({ detalhe, agora, aviso }: Pick<Props, 'agora' | 'aviso'> & { detalhe: Detalhe }) {
  const { conversa, complemento } = detalhe
  return (
    <div className={styles.conteudo}>
      <PanelHeader nome={conversa.nome} telefone={conversa.telefone} estado={conversa.estado} />
      {conversa.chamadoCriadoEm !== null && (
        <SecaoChamado motivos={conversa.motivos} criadoEm={conversa.chamadoCriadoEm} agora={agora} />
      )}
      {conversa.ultimaMensagemDoCliente !== null && (
        <SecaoUltimaMensagem mensagem={conversa.ultimaMensagemDoCliente} />
      )}
      {complemento.tipo === 'pedido' ? (
        <SecaoPedido pedido={complemento.pedido} />
      ) : (
        <SecaoCarrinho carrinho={complemento.carrinho} />
      )}
      {aviso !== null && (
        <p className={styles.aviso} role="alert">
          {aviso}
        </p>
      )}
    </div>
  )
}

function textoSemDetalhe(selecionada: boolean, carregando: boolean) {
  if (!selecionada) {
    return 'Selecione um atendimento para ver os detalhes'
  }
  return carregando ? 'Carregando…' : MENSAGEM_FALHA_CARGA
}

// Sempre montado: o quadro não muda de largura com a seleção. O × existe com qualquer seleção.
export function PainelLateral({
  detalhe,
  selecionada,
  carregando,
  agora,
  aviso,
  aoAssumir,
  aoFechar,
}: Props) {
  return (
    <aside className={styles.painel} aria-label="Detalhe da conversa">
      {selecionada && (
        <div className={styles.barra}>
          <button type="button" className={styles.fechar} aria-label="Fechar" onClick={aoFechar}>
            ×
          </button>
        </div>
      )}
      {detalhe === null ? (
        <p className={styles.vazio}>{textoSemDetalhe(selecionada, carregando)}</p>
      ) : (
        <>
          <Conteudo detalhe={detalhe} agora={agora} aviso={aviso} />
          {detalhe.conversa.estado === 'AGUARDANDO_HUMANO' && (
            <footer className={styles.rodape}>
              <Button label="Assumir atendimento" onClick={aoAssumir} />
            </footer>
          )}
        </>
      )}
    </aside>
  )
}
