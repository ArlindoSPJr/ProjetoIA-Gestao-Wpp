import { describe, expect, it } from 'vitest'

const fontes = import.meta.glob('/src/**/*.css', {
  query: '?raw',
  import: 'default',
  eager: true,
}) as Record<string, string>

const TOKENS = [
  '--color-ground',
  '--color-surface',
  '--color-sunken',
  '--color-line',
  '--color-ink',
  '--color-ink-soft',
  '--color-ink-faint',
  '--color-accent',
  '--color-accent-soft',
  '--color-warn',
  '--color-warn-soft',
  '--color-ok',
  '--color-ok-soft',
  '--color-tile',
  '--color-status-humano-bg',
  '--color-status-humano-fg',
  '--color-status-bot-bg',
  '--color-status-bot-fg',
  '--color-selected',
  '--radius-sm',
  '--radius-md',
  '--radius-lg',
  '--radius-full',
  '--spacing-1',
  '--spacing-2',
  '--spacing-3',
  '--spacing-4',
  '--spacing-5',
  '--spacing-6',
  '--spacing-8',
  '--font-sans',
  '--font-mono',
  '--font-weight-regular',
  '--font-weight-medium',
  '--font-weight-semibold',
  '--text-xs',
  '--text-sm',
  '--text-base',
  '--text-lg',
  '--text-xl',
  '--text-2xl',
]

const HEX = /#[0-9a-fA-F]{3,8}\b/
const COR_FUNCIONAL = /\b(rgba?|hsla?)\(/i
const PROPRIEDADES_DE_ESPACO = /(?:^|[;{\s])(padding|margin|gap|font-size|border-radius)(?:-[a-z-]+)?\s*:([^;}]*)/gi
const PX_LITERAL = /(?<![\w-])-?\d*\.?\d+px\b/

const semComentarios = (css: string) => css.replace(/\/\*[\s\S]*?\*\//g, '')

const foraDoTokens = () =>
  Object.entries(fontes).filter(([caminho]) => !caminho.endsWith('/tokens.css'))

describe('tokens do Doop', () => {
  it('deveExporTodosOsTokensDoDoop_quandoLerTokensCss', () => {
    const caminho = Object.keys(fontes).find((c) => c.endsWith('/tokens.css'))
    const css = caminho ? fontes[caminho] : ''

    const ausentes = TOKENS.filter((t) => !new RegExp(`${t}\\s*:`).test(css))

    expect(ausentes).toEqual([])
  })

  it('deveNaoTerHexForaDoTokens_quandoVarrerCss', () => {
    const comHex = foraDoTokens()
      .filter(([, conteudo]) => HEX.test(semComentarios(conteudo)))
      .map(([caminho]) => caminho)

    expect(comHex).toEqual([])
  })

  it('deveNaoTerCorFuncionalForaDoTokens_quandoVarrerCss', () => {
    const comCor = foraDoTokens()
      .filter(([, conteudo]) => COR_FUNCIONAL.test(semComentarios(conteudo)))
      .map(([caminho]) => caminho)

    expect(comCor).toEqual([])
  })

  it('deveNaoTerPxLiteralEmEspacamentoForaDoTokens_quandoVarrerCss', () => {
    const violacoes = foraDoTokens().flatMap(([caminho, conteudo]) =>
      [...semComentarios(conteudo).matchAll(PROPRIEDADES_DE_ESPACO)]
        .filter(([, , valor]) => PX_LITERAL.test(valor))
        .map(([declaracao]) => `${caminho}: ${declaracao.trim()}`),
    )

    expect(violacoes).toEqual([])
  })

  it('deveTerRegraHoverEmCardMenuEBotoes_quandoLerCssModules', () => {
    const modulos = ['ProdutoRow', 'KanbanCard', 'NavItem', 'Button', 'PainelLateral', 'PedidoRow', 'PainelPedido', 'Segmented', 'CategoriaRow', 'Modal']

    const semHover = modulos.filter((modulo) => {
      const caminho = Object.keys(fontes).find((c) => c.endsWith(`/${modulo}.module.css`))
      return !caminho || !semComentarios(fontes[caminho]).includes(':hover')
    })

    expect(semHover).toEqual([])
  })
})
