import { useMemo, useRef, useState } from 'react'
import { ErroApi, criarProduto } from '../api/api'
import type { Categoria, ProdutoDetalhe } from '../api/tipos'
import { MENSAGEM_FALHA_CRIAR_PRODUTO } from '../dominio/mensagens'
import { dadosDeLinha, gerarLinhas, montarDados } from '../dominio/produtoForm'
import type { DadosLinha, OpcaoEstado } from '../dominio/produtoForm'
import { Aviso } from './Aviso'
import { Button } from './Button'
import { CampoSelect } from './CampoSelect'
import { CampoTexto } from './CampoTexto'
import { FormSection } from './FormSection'
import { Modal } from './Modal'
import { ModalCategoria } from './ModalCategoria'
import styles from './ModalProduto.module.css'
import { OpcaoEditor } from './OpcaoEditor'
import { VarianteEditCabecalho, VarianteEditRow } from './VarianteEditRow'

type Props = {
  // As categorias da empresa, para o campo Categoria.
  categorias: Categoria[]
  aoFechar: () => void
  // 201: o produto foi criado (o chamador fecha o modal e recarrega a lista).
  aoCriado: (produto: ProdutoDetalhe) => void
  // Uma categoria nova foi criada por aqui: o chamador recarrega a lista de categorias.
  aoCategoriaCriada: () => void
}

// 400 e 409 trazem a mensagem que o atendente deve ler; qualquer outra falha é genérica.
function textoDaFalha(falha: unknown): string {
  const recusado = falha instanceof ErroApi && (falha.status === 400 || falha.status === 409)
  return recusado && falha.erro !== null ? falha.erro : MENSAGEM_FALHA_CRIAR_PRODUTO
}

// Criar produto (CA05): dados, opções e variantes. As variantes nascem das opções; "+ Nova categoria" abre o modal de
// categoria por cima e deixa a criada selecionada (CA04).
export function ModalProduto({ categorias, aoFechar, aoCriado, aoCategoriaCriada }: Props) {
  const [nome, setNome] = useState('')
  const [descricao, setDescricao] = useState('')
  const [categoriaId, setCategoriaId] = useState('')
  const [criadas, setCriadas] = useState<Categoria[]>([])
  const [novaCategoria, setNovaCategoria] = useState(false)
  const [opcoes, setOpcoes] = useState<OpcaoEstado[]>([])
  const [linhas, setLinhas] = useState<Record<string, DadosLinha>>({})
  const [removidas, setRemovidas] = useState<ReadonlySet<string>>(new Set())
  const [aviso, setAviso] = useState<string | null>(null)
  const [enviando, setEnviando] = useState(false)
  const contador = useRef(0)
  const novaChave = () => `k${(contador.current += 1)}`

  const variantes = useMemo(() => gerarLinhas(opcoes, removidas), [opcoes, removidas])
  const todasAsCategorias = [...categorias, ...criadas.filter((nova) => !categorias.some((c) => c.id === nova.id))]

  const mudarOpcao = (chave: string, mudar: (opcao: OpcaoEstado) => OpcaoEstado) =>
    setOpcoes((atuais) => atuais.map((opcao) => (opcao.chave === chave ? mudar(opcao) : opcao)))

  const criar = async () => {
    setEnviando(true)
    setAviso(null)
    let criado: ProdutoDetalhe
    try {
      criado = await criarProduto(montarDados({ nome, descricao, categoriaId, opcoes, linhas, removidas }))
    } catch (falha) {
      setAviso(textoDaFalha(falha))
      setEnviando(false)
      return
    }
    aoCriado(criado)
  }

  // com o envio em andamento o modal não fecha: a resposta fecharia outro modal aberto depois
  const fechar = () => {
    if (!enviando) {
      aoFechar()
    }
  }

  return (
    <>
      <Modal
        titulo="Novo produto"
        subtitulo="Comece pelos dados; as variantes nascem das opções."
        tamanho="grande"
        aoFechar={fechar}
        acoes={
          <>
            <Button tone="ghost" label="Cancelar" disabled={enviando} onClick={fechar} />
            <Button label="Criar produto" disabled={enviando} onClick={() => void criar()} />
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
          {opcoes.map((opcao, indice) => (
            <OpcaoEditor
              key={opcao.chave}
              posicao={indice + 1}
              opcao={opcao}
              disabled={enviando}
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
                  aoRemover={linha.chave === '' ? undefined : () => setRemovidas(new Set([...removidas, linha.chave]))}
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
