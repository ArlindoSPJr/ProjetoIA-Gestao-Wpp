import type { DadosEdicao, DadosProduto, ProdutoDetalhe } from '../api/tipos'
import { lerEstoque } from './estoque'
import { parsearFrete } from './formatacao'

// O que o modal de produto guarda das opções. `chave` identifica o valor na tela (o texto muda enquanto se digita) e
// compõe a chave de cada combinação.
// Na edição, o valor e a opção que já existem trazem o `id` (e a chave é o próprio id); os novos não têm id.
// `padraoExistentes` é, numa opção nova, a chave do valor que as variantes existentes recebem (RN07).
export type ValorEstado = { chave: string; texto: string; id?: string }
export type OpcaoEstado = { chave: string; nome: string; valores: ValorEstado[]; id?: string; padraoExistentes?: string }

// Uma variante que já existe, como o modal a viu ao abrir: o estoque dela (o `estoqueAnterior` do PUT) e o valor que ela
// tem em cada opção existente (id da opção -> id do valor).
export type Existente = { id: string; estoque: number; valorPorOpcao: Record<string, string> }

// O que o atendente digitou numa linha de variante; texto como digitado, convertido só ao enviar.
export type DadosLinha = { sku: string; preco: string; estoque: string; ativa: boolean }

// Uma combinação possível de valores. Produto sem opções tem a linha única, de chave vazia.
// A linha de uma variante existente tem o id dela como chave e traz `existente`; a nova não.
export type LinhaVariante = { chave: string; nome: string; valores: string[]; existente?: Existente }

const NOME_DA_LINHA_UNICA = 'Única'
const PADRAO_DA_LINHA: DadosLinha = { sku: '', preco: '', estoque: '0', ativa: true }

// A linha ainda intocada (sem preço) é enviada e o backend recusa com a mensagem do preço.
export function dadosDeLinha(linhas: Record<string, DadosLinha>, chave: string): DadosLinha {
  return linhas[chave] ?? PADRAO_DA_LINHA
}

const textosPreenchidos = (opcao: OpcaoEstado) => opcao.valores.filter((valor) => valor.texto.trim() !== '')

/** O valor que a variante existente tem na opção da tela: o que já tinha, ou o escolhido para a opção nova (RN07). */
function chaveDaExistente(opcao: OpcaoEstado, existente: Existente): string | undefined {
  if (opcao.id !== undefined) {
    return existente.valorPorOpcao[opcao.id]
  }
  const preenchidos = textosPreenchidos(opcao)
  return preenchidos.some((valor) => valor.chave === opcao.padraoExistentes) ? opcao.padraoExistentes : preenchidos[0]?.chave
}

// Sem opção nenhuma na tela, a única variante existente (se é uma só) continua sendo ela.
function acharExistente(opcoes: OpcaoEstado[], combinacao: ValorEstado[], existentes: Existente[]): Existente | undefined {
  if (opcoes.length === 0) {
    return existentes.length === 1 ? existentes[0] : undefined
  }
  return existentes.find((existente) => opcoes.every((opcao, i) => chaveDaExistente(opcao, existente) === combinacao[i].chave))
}

/**
 * As variantes que nascem das opções (D15: cada combinação de um valor por opção, menos as `removidas`). Opção sem
 * nenhum valor preenchido e valor em branco não geram linha; o backend recusa o que sobrar de errado. Na edição,
 * `existentes` diz quais combinações já são variantes: a linha delas tem o id como chave e as demais são novas.
 */
export function gerarLinhas(opcoes: OpcaoEstado[], removidas: ReadonlySet<string>, existentes: Existente[] = []): LinhaVariante[] {
  const comValores = opcoes.filter((opcao) => textosPreenchidos(opcao).length > 0)
  if (comValores.length === 0) {
    const unica = acharExistente([], [], existentes)
    const chave = unica?.id ?? ''
    return removidas.has(chave) ? [] : [{ chave, nome: NOME_DA_LINHA_UNICA, valores: [], existente: unica }]
  }
  const combinacoes = comValores.map(textosPreenchidos).reduce<ValorEstado[][]>(
    (ate, valores) => ate.flatMap((parcial) => valores.map((valor) => [...parcial, valor])),
    [[]],
  )
  return combinacoes.flatMap((valores) => {
    const existente = acharExistente(comValores, valores, existentes)
    const chave = valores.map((valor) => valor.chave).join('|')
    // Opção nova não traz de volta a combinação que o produto já não tinha: vale a chave só das opções que já existem.
    const chaveDasExistentes = valores.filter((_, i) => comValores[i].id !== undefined).map((valor) => valor.chave).join('|')
    const linha = { chave: existente?.id ?? chave, nome: valores.map((valor) => valor.texto).join(' · '), valores: valores.map((valor) => valor.texto), existente }
    return removidas.has(linha.chave) || (existente === undefined && removidas.has(chaveDasExistentes)) ? [] : [linha]
  })
}

type Estado = {
  nome: string
  descricao: string
  categoriaId: string
  opcoes: OpcaoEstado[]
  linhas: Record<string, DadosLinha>
  removidas: ReadonlySet<string>
}

// Preço em pt-BR e estoque inteiro; o que não é número vai como nulo e o backend recusa com a mensagem do campo.
export function montarDados({ nome, descricao, categoriaId, opcoes, linhas, removidas }: Estado): DadosProduto {
  return {
    nome,
    descricao,
    categoriaId: categoriaId === '' ? null : categoriaId,
    ativo: true,
    opcoes: opcoes.map((opcao) => ({ nome: opcao.nome, valores: textosPreenchidos(opcao).map((valor) => valor.texto) })),
    variantes: gerarLinhas(opcoes, removidas).map((linha) => dadosDaVariante(linha, linhas)),
  }
}

const dadosDaVariante = (linha: LinhaVariante, linhas: Record<string, DadosLinha>) => {
  const dados = dadosDeLinha(linhas, linha.chave)
  return {
    sku: dados.sku,
    preco: parsearFrete(dados.preco),
    estoque: lerEstoque(dados.estoque),
    ativo: dados.ativa,
    valores: linha.valores,
  }
}

type EstadoEdicao = Estado & { versao: number; ativo: boolean; existentes: Existente[] }

/**
 * O corpo do PUT /api/produtos/{id} (RN07 a RN10): como `montarDados`, mais a versão que o modal viu, os ids do que já
 * existe (nulo no que é novo) e o estoque que o modal viu de cada variante existente. A variante que o atendente
 * excluiu na lixeira, ou que perdeu o valor, não vai: o backend a apaga.
 */
export function montarEdicao({ versao, nome, descricao, categoriaId, ativo, opcoes, linhas, removidas, existentes }: EstadoEdicao): DadosEdicao {
  return {
    versao,
    nome,
    descricao,
    categoriaId: categoriaId === '' ? null : categoriaId,
    ativo,
    opcoes: opcoes.map((opcao) => ({
      id: opcao.id ?? null,
      nome: opcao.nome,
      valores: textosPreenchidos(opcao).map((valor) => ({ id: valor.id ?? null, valor: valor.texto })),
    })),
    variantes: gerarLinhas(opcoes, removidas, existentes).map((linha) => ({
      ...dadosDaVariante(linha, linhas),
      id: linha.existente?.id ?? null,
      estoqueAnterior: linha.existente?.estoque ?? null,
    })),
  }
}

/** Preço como o atendente digita em pt-BR ("59,90"). */
const textoDoPreco = (preco: number) => preco.toFixed(2).replace('.', ',')

/**
 * O estado inicial do modal no modo editar, a partir do detalhe: opções e valores com o id como chave, uma linha de dados
 * por variante (a chave é o id dela) e as combinações que o produto não tem como `removidas`, para não virarem variantes
 * novas (D15: nem toda combinação precisa existir).
 */
export function estadoDoDetalhe(produto: ProdutoDetalhe) {
  const opcoes: OpcaoEstado[] = produto.opcoes.map((opcao) => ({
    chave: opcao.id,
    id: opcao.id,
    nome: opcao.nome,
    valores: opcao.valores.map((valor) => ({ chave: valor.id, id: valor.id, texto: valor.valor })),
  }))
  const existentes: Existente[] = produto.variantes.map((variante) => ({
    id: variante.id,
    estoque: variante.estoque,
    valorPorOpcao: Object.fromEntries(produto.opcoes.map((opcao, i) => [opcao.id, variante.valorIds[i]])),
  }))
  const linhas: Record<string, DadosLinha> = Object.fromEntries(
    produto.variantes.map((variante) => [
      variante.id,
      { sku: variante.sku ?? '', preco: textoDoPreco(variante.preco), estoque: String(variante.estoque), ativa: variante.ativo },
    ]),
  )
  const removidas = new Set(
    gerarLinhas(opcoes, new Set(), existentes)
      .filter((linha) => linha.existente === undefined)
      .map((linha) => linha.chave),
  )
  return { opcoes, existentes, linhas, removidas }
}
