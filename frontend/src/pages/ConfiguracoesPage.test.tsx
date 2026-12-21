import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { fakeFetch } from '../../test/fakes'
import type { Rotas } from '../../test/fakes'
import { ConfiguracoesPage } from './ConfiguracoesPage'

function rotas(extras: Rotas = {}) {
  return fakeFetch({ 'GET /api/empresa/configuracao': { corpo: { limiteEstoqueBaixo: 3 } }, ...extras })
}

const puts = (mock: ReturnType<typeof fakeFetch>['mock']) =>
  mock.mock.calls.filter(([, init]) => init?.method === 'PUT')

const corpoDoPut = (mock: ReturnType<typeof fakeFetch>['mock']) => JSON.parse(String(puts(mock)[0][1]?.body))

async function campoCarregado() {
  const campo = await screen.findByLabelText('Limite de estoque baixo')
  await waitFor(() => expect(campo).toHaveValue('3'))
  return campo
}

const salvar = () => userEvent.click(screen.getByRole('button', { name: 'Salvar' }))

describe('ConfiguracoesPage', () => {
  it('deveMostrarOLimiteGravadoEAExplicacao_quandoCarregada', async () => {
    rotas()

    render(<ConfiguracoesPage />)

    expect(await campoCarregado()).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Configurações')
    expect(screen.getByText('Estoque')).toBeInTheDocument()
    expect(screen.getByText('Unidades por variante. 0 desliga o aviso.')).toBeInTheDocument()
    expect(
      screen.getByText('Com 3, um produto entra em “Estoque baixo” quando alguma variante ativa tem de 1 a 3 unidades.'),
    ).toBeInTheDocument()
  })

  it('deveAcompanharOQueFoiDigitado_quandoAExplicacaoMuda', async () => {
    rotas()
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()

    await userEvent.clear(campo)
    await userEvent.type(campo, '5')
    expect(screen.getByText(/de 1 a 5 unidades/)).toBeInTheDocument()

    await userEvent.clear(campo)
    await userEvent.type(campo, 'abc')
    expect(screen.queryByText(/Com /)).not.toBeInTheDocument()
  })

  it('T72 deveGravarEMostrarOValorSalvo_quandoPutResponde200', async () => {
    const { mock } = rotas({ 'PUT /api/empresa/configuracao': { corpo: { limiteEstoqueBaixo: 5 } } })
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()

    await userEvent.clear(campo)
    await userEvent.type(campo, '5')
    await salvar()

    expect(await screen.findByText('Configurações salvas.')).toBeInTheDocument()
    expect(corpoDoPut(mock)).toEqual({ limiteEstoqueBaixo: 5 })
    expect(campo).toHaveValue('5')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('T72 deveMostrarAMensagemNoCampo_quandoPutResponde400', async () => {
    rotas({
      'PUT /api/empresa/configuracao': {
        status: 400,
        corpo: { erro: 'O limite de estoque baixo deve ser um número inteiro de 0 a 9.999.' },
      },
    })
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()

    await userEvent.clear(campo)
    await userEvent.type(campo, '10000')
    await salvar()

    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('O limite de estoque baixo deve ser um número inteiro de 0 a 9.999.')
    expect(campo).toHaveAccessibleDescription(/O limite de estoque baixo deve ser/)
    expect(campo).toBeInvalid()
    expect(campo).toHaveValue('10000')
    expect(screen.queryByText('Configurações salvas.')).not.toBeInTheDocument()
  })

  it('T72 deveEnviarNulo_quandoOTextoNaoEUmInteiro', async () => {
    const { mock } = rotas({
      'PUT /api/empresa/configuracao': { status: 400, corpo: { erro: 'Limite inválido.' } },
    })
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()

    await userEvent.clear(campo)
    await userEvent.type(campo, '3,5')
    await salvar()

    expect(await screen.findByRole('alert')).toHaveTextContent('Limite inválido.')
    expect(corpoDoPut(mock)).toEqual({ limiteEstoqueBaixo: null })
  })

  it('T72 deveMostrarMensagemGenericaForaDoCampo_quandoPutFalhaSemCorpo', async () => {
    rotas({ 'PUT /api/empresa/configuracao': { status: 500 } })
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()

    await salvar()

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível salvar as configurações. Tente de novo.')
    expect(campo).toBeValid()
  })

  it('T72 deveMostrarMensagemGenericaForaDoCampo_quandoPutResponde400SemCorpo', async () => {
    rotas({ 'PUT /api/empresa/configuracao': { status: 400 } })
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()

    await salvar()

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível salvar as configurações. Tente de novo.')
    expect(campo).toBeValid()
  })

  it('deveEnviarUmaVezSo_quandoSalvarClicadoComEnvioEmAndamento', async () => {
    let liberar: () => void = () => {}
    const espera = new Promise<void>((resolve) => {
      liberar = resolve
    })
    const { mock } = rotas({
      'PUT /api/empresa/configuracao': async () => {
        await espera
        return { corpo: { limiteEstoqueBaixo: 3 } }
      },
    })
    render(<ConfiguracoesPage />)
    await campoCarregado()

    await salvar()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Salvar' })).toBeDisabled())
    await salvar()
    liberar()

    expect(await screen.findByText('Configurações salvas.')).toBeInTheDocument()
    expect(puts(mock)).toHaveLength(1)
  })

  it('deveEsconderOAvisoDeSalvo_quandoOUsuarioVoltaAEditar', async () => {
    rotas({ 'PUT /api/empresa/configuracao': { corpo: { limiteEstoqueBaixo: 3 } } })
    render(<ConfiguracoesPage />)
    const campo = await campoCarregado()
    await salvar()
    await screen.findByText('Configurações salvas.')

    await userEvent.type(campo, '1')

    expect(screen.queryByText('Configurações salvas.')).not.toBeInTheDocument()
  })

  it('deveMostrarMensagemEDesabilitarSalvar_quandoCargaFalha', async () => {
    fakeFetch({ 'GET /api/empresa/configuracao': { status: 500 } })

    render(<ConfiguracoesPage />)

    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível carregar as configurações.')
    expect(screen.getByRole('button', { name: 'Salvar' })).toBeDisabled()
  })

  it('deveDesabilitarCampoESalvar_quandoAindaCarregando', async () => {
    rotas()

    render(<ConfiguracoesPage />)

    expect(screen.getByLabelText('Limite de estoque baixo')).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Salvar' })).toBeDisabled()
    await campoCarregado()
  })
})
