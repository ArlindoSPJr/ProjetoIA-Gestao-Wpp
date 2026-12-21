import { useMemo, useRef, useState } from 'react'
import { ErroApi, criarProduto, editarProduto } from '../api/api'
import type { Categoria, ProdutoDetalhe } from '../api/tipos'
import { MENSAGEM_FALHA_CRIAR_PRODUTO, MENSAGEM_FALHA_EDITAR_PRODUTO } from '../dominio/mensagens'
import { dadosDeLinha, estadoDoDetalhe, gerarLinhas, montarDados, montarEdicao } from '../dominio/produtoForm'
import type { DadosLinha, Existente, OpcaoEstado } from '../dominio/produtoForm'
import { Aviso } from './Aviso'
import { Button } from './Button'
import { CampoSelect } from './CampoSelect'
import { CampoTexto } from './CampoTexto'
import { FormSection } from './FormSection'
import { Modal } from './Modal'
import { ModalCategoria } from './ModalCategoria'
import styles from './ModalProduto.module.css'
import { OpcaoEditor } from './OpcaoEditor'
import { Toggle } from './Toggle'
import { VarianteEditCabecalho, VarianteEditRow } from './VarianteEditRow'

type Comuns = {
  // As categorias da empresa, para o campo Categoria.
  categorias: Categoria[]
  aoFechar: () => void
  // Uma categoria nova foi criada por aqui: o chamador recarrega a lista de categorias.
  aoCategoriaCriada: () => void
}

type Criar = Comuns & {
  produto?: undefined
  // 201: o produto foi criado (o chamador fecha o modal e recarrega a lista).
  aoCriado: (produto: ProdutoDetalhe) => void
}

type Editar = Comuns & {
  // O produto como o painel o mostrava ao abrir: o modal parte dele e dele vêm a versão e o estoque que ele "viu".
  produto: ProdutoDetalhe
  // 200: o produto foi salvo (o chamador fecha o modal, põe o corpo no painel e recarrega a lista).
  aoEditado: (produto: ProdutoDetalhe) => void
  // 409: o modal continua aberto com o aviso; o chamador recarrega o produto e a lista.
  aoConflito: () => void
  // 404: o produto sumiu; o chamador fecha o modal e o painel.
  aoNaoEncontrado: () => void
}

type Props = Criar | Editar

const SEM_EXISTENTES: Existente[] = []

// 400 e 409 trazem a mensagem que o atendente deve ler; qualquer outra falha é genérica.
function textoDaFalha(falha: unknown, generica: string): string {
  const recusado = falha instanceof ErroApi && (falha.status === 400 || falha.status === 409)
  return recusado && falha.erro !== null ? falha.erro : generica
}

const textoDeVariantes = (quantidade: number) => `${quantidade} ${quantidade === 1 ? 'variante' : 'variantes'}`

// Criar (CA05) e editar (CA06 a CA11) produto: dados, opções e variantes. As variantes nascem das opções; "+ Nova
// categoria" abre o modal de categoria por cima e deixa a criada selecionada (CA04). Ao editar, o estado parte do
// detalhe e o que já existe leva o id (e o estoque visto), para o backend saber o que é novo, o que mudou e o que saiu.
export function ModalProduto(props: Props) {
  const { categorias, produto, aoFechar, aoCategoriaCriada } = props
  const [inicial] = useState(() => (produto === undefined ? null : { ...estadoDoDetalhe(produto), versao: produto.versao }))
  const existentes = inicial?.existentes ?? SEM_EXISTENTES
  const [nome, setNome] = useState(produto?.nome ?? '')
  const [descricao, setDescricao] = useState(produto?.descricao ?? '')
  const [categoriaId, setCategoriaId] = useState(produto?.categoriaId ?? '')
  const [ativo, setAtivo] = useState(produto?.ativo ?? true)
  const [criadas, setCriadas] = useState<Categoria[]>([])
  const [novaCategoria, setNovaCategoria] = useState(false)
  const [opcoes, setOpcoes] = useState<OpcaoEstado[]>(inicial?.opcoes ?? [])
  const [linhas, setLinhas] = useState<Record<string, DadosLinha>>(inicial?.linhas ?? {})
  const [removidas, setRemovidas] = useState<ReadonlySet<string>>(inicial?.removidas ?? new Set())
  const [aviso, setAviso] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)
  const contador = useRef(0)
  const novaChave = () => `k${(contador.current += 1)}`

  const variantes = useMemo(() => gerarLinhas(opcoes, removidas, existentes), [opcoes, removidas, existentes])
  const todasAsCategorias = [...categorias, ...criadas.filter((nova) => !categorias.some((c) => c.id === nova.id))]

  const mudarOpcao = (chave: string, mudar: (opcao: OpcaoEstado) => OpcaoEstado) =>
    setOpcoes((atuais) => atuais.map((opcao) => (opcao.chave === chave ? mudar(opcao) : opcao)))

  const estado = { nome, descricao, categoriaId, opcoes, linhas, removidas }

  // 404 e 409 do editar avisam o chamador; 400 e 409 mostram a mensagem do backend no modal, que continua aberto.
  const tratarFalhaDaEdicao = (falha: unknown, editando: Editar) => {
    if (falha instanceof ErroApi && falha.status === 404) {
      editando.aoNaoEncontrado()
      return
    }
    if (falha instanceof ErroApi && falha.status === 409) {
      editando.aoConflito()
    }
    setAviso(textoDaFalha(falha, MENSAGEM_FALHA_EDITAR_PRODUTO))
    setEnviando(false)
  }

  const salvar = async () => {
    setEnviando(true)
    setAviso(null)
    if (props.produto !== undefined) {
      const editando: Editar = props
      try {
        editando.aoEditado(await editarProduto(editando.produto.id, montarEdicao({ ...estado, versao: inicial?.versao ?? editando.produto.versao, ativo, existentes })))
      } catch (falha) {
        tratarFalhaDaEdicao(falha, editando)
      }
      return
    }
    try {
      props.aoCriado(await criarProduto(montarDados(estado)))
    } catch (falha) {
      setAviso(textoDaFalha(falha, MENSAGEM_FALHA_CRIAR_PRODUTO))
      setEnviando(false)
    }
  }

  // com o envio em andamento o modal não fecha: a resposta fecharia outro modal aberto depois
  const fechar = () => {
    if (!enviando) {
      aoFechar()
    }
  }

  // RN07: opção nova num produto que já tem variantes pergunta o valor que elas recebem (o primeiro, por padrão).
  const valorDasExistentes = (opcao: OpcaoEstado) => {
    const preenchidos = opcao.valores.filter((valor) => valor.texto.trim() !== '')
    if (opcao.id !== undefined || existentes.length === 0 || preenchidos.length === 0) {
      return undefined
    }
    const escolhido = preenchidos.some((valor) => valor.chave === opcao.padraoExistentes) ? opcao.padraoExistentes : preenchidos[0].chave
    return {
      valor: escolhido as string,
      aoMudar: (chave: string) => mudarOpcao(opcao.chave, (o) => ({ ...o, padraoExistentes: chave })),
    }
  }

  return (
    <>
      <Modal
        titulo={produto === undefined ? 'Novo produto' : 'Editar produto'}
        subtitulo={
          produto === undefined
            ? 'Comece pelos dados; as variantes nascem das opções.'
            : `${produto.nome} · ${textoDeVariantes(produto.variantes.length)}`
        }
        tamanho="grande"
        aoFechar={fechar}
        acoes={
          <>
            <Button tone="ghost" label={produto === undefined ? 'Cancelar' : 'Descartar'} disabled={enviando} onClick={fechar} />
            <Button label={produto === undefined ? 'Criar produto' : 'Salvar alterações'} disabled={enviando} onClick={() => void salvar()} />
          </>
        }
      >
        {aviso !== null && <Aviso texto={aviso} />}
        <FormSection titulo="Dados do produto" subtitulo="Como o produto aparece no catálogo e na conversa com o cliente.">
          <div className={styles.dados}>
            <CampoTexto rotulo="Nome" valor={nome} aoMudar={setNome} disabled={enviando} ajuda="É o nome que o bot usa na conversa." />
            <div className={styles.categoria}>
              <CampoSelect
                rotulo="Categoria (opcional)"
                valor={categoriaId}
                disabled={enviando}
                aoMudar={setCategoriaId}
                opcoes={[
                  { valor: '', label: 'Sem categoria' },
                  ...todasAsCategorias.map((categoria) => ({ valor: categoria.id, label: categoria.nome })),
                ]}
              />
              <button type="button" className={styles.link} disabled={enviando} onClick={() => setNovaCategoria(true)}>
                + Nova categoria
              </button>
            </div>
          </div>
          <CampoTexto
            rotulo="Descrição"
            valor={descricao}
            aoMudar={setDescricao}
            multilinha
            disabled={enviando}
            ajuda="O bot usa este texto para responder dúvidas sobre o produto."
          />
          {produto !== undefined && (
            <div className={styles.ativo}>
              <Toggle rotulo="Produto ativo" ligado={ativo} disabled={enviando} aoMudar={setAtivo} />
              <div>
                <div className={styles.ativoTitulo}>Produto ativo</div>
                <div className={styles.ativoAjuda}>
                  Desligado, o bot deixa de oferecer e quem já tem no carrinho não consegue finalizar.
                </div>
              </div>
            </div>
          )}
        </FormSection>
        <FormSection
          titulo="Opções"
          subtitulo="Sem opções, o produto tem uma única variante."
          acoes={
            <Button
              tone="ghost"
              label="Adicionar opção"
              disabled={enviando}
              onClick={() => setOpcoes([...opcoes, { chave: novaChave(), nome: '', valores: [] }])}
            />
          }
        >
          {opcoes.length === 0 && <Aviso tom="info" texto="Nenhuma opção. Adicione Cor, Tamanho… se o cliente precisar escolher." />}
          {produto !== undefined && (
            <Aviso
              tom="info"
              texto="Excluir um valor apaga as variantes dele. Se alguma já foi a um carrinho, o salvamento recusa: desative a variante em vez de excluir."
            />
          )}
          {opcoes.map((opcao, indice) => (
            <OpcaoEditor
              key={opcao.chave}
              posicao={indice + 1}
              opcao={opcao}
              disabled={enviando}
              destacarNovos={produto !== undefined}
              valorDasExistentes={valorDasExistentes(opcao)}
              aoMudarNome={(novo) => mudarOpcao(opcao.chave, (o) => ({ ...o, nome: novo }))}
              aoAdicionarValor={(texto) =>
                mudarOpcao(opcao.chave, (o) => ({ ...o, valores: [...o.valores, { chave: novaChave(), texto }] }))
              }
              aoRemoverValor={(chave) =>
                mudarOpcao(opcao.chave, (o) => ({ ...o, valores: o.valores.filter((valor) => valor.chave !== chave) }))
              }
              aoRemover={() => setOpcoes(opcoes.filter((o) => o.chave !== opcao.chave))}
            />
          ))}
        </FormSection>
        <FormSection titulo="Variantes" subtitulo="O que se vende: SKU, preço e estoque inicial.">
          <div className={styles.variantes}>
            <VarianteEditCabecalho />
            <ul className={styles.lista}>
              {variantes.map((linha) => (
                <VarianteEditRow
                  key={linha.chave}
                  linha={linha}
                  dados={dadosDeLinha(linhas, linha.chave)}
                  disabled={enviando}
                  aoMudar={(parcial) =>
                    setLinhas((atuais) => ({ ...atuais, [linha.chave]: { ...dadosDeLinha(atuais, linha.chave), ...parcial } }))
                  }
                  nova={produto !== undefined && linha.existente === undefined}
                  aoRemover={linha.chave === '' || (produto !== undefined && opcoes.length === 0) ? undefined : () => setRemovidas(new Set([...removidas, linha.chave]))}
                />
              ))}
            </ul>
          </div>
        </FormSection>
      </Modal>
      {novaCategoria && (
        <ModalCategoria
          categoria={null}
          aoFechar={() => setNovaCategoria(false)}
          aoSalvar={(criada) => {
            setCriadas((atuais) => [...atuais, criada])
            setCategoriaId(criada.id)
            setNovaCategoria(false)
            aoCategoriaCriada()
          }}
          aoNaoEncontrado={() => setNovaCategoria(false)}
        />
      )}
    </>
  )
}
