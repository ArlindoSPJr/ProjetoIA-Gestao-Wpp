import { describe, expect, it } from 'vitest'

const fontes = import.meta.glob(['/src/**/*.css', '/src/**/*.ts', '/src/**/*.tsx'], {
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

describe('tokens do Doop', () => {
  it('deveExporTodosOsTokensDoDoop_quandoLerTokensCss', () => {
    const caminho = Object.keys(fontes).find((c) => c.endsWith('/tokens.css'))
    const css = caminho ? fontes[caminho] : ''

    const ausentes = TOKENS.filter((t) => !new RegExp(`${t}\\s*:`).test(css))

    expect(ausentes).toEqual([])
  })

  it('deveNaoTerHexForaDoTokens_quandoVarrerCssETs', () => {
    const comHex = Object.entries(fontes)
      .filter(([caminho]) => !caminho.endsWith('/tokens.css'))
      .filter(([caminho]) => !/\.test\.tsx?$/.test(caminho))
      .filter(([, conteudo]) => HEX.test(conteudo))
      .map(([caminho]) => caminho)

    expect(comHex).toEqual([])
  })
})
