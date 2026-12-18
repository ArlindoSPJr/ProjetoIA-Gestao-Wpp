import { useState } from 'react'
import { ErroApi, salvarConfiguracao } from '../api/api'
import { Aviso } from '../components/Aviso'
import { Button } from '../components/Button'
import { CampoTexto } from '../components/CampoTexto'
import { FormSection } from '../components/FormSection'
import { PageHeader } from '../components/PageHeader'
import { explicarLimite, lerLimite } from '../dominio/configuracao'
import { MENSAGEM_FALHA_CARGA_CONFIGURACAO, MENSAGEM_FALHA_SALVAR_CONFIGURACAO } from '../dominio/mensagens'
import { useConfiguracao } from '../hooks/useConfiguracao'
import styles from './ConfiguracoesPage.module.css'

type Resultado = { tipo: 'salvo' } | { tipo: 'campo' | 'geral'; mensagem: string }

export function ConfiguracoesPage() {
  const { configuracao, substituir } = useConfiguracao()
  // Nulo = o atendente ainda não mexeu: o campo mostra o valor gravado.
  const [digitado, setDigitado] = useState<string | null>(null)
  const [resultado, setResultado] = useState<Resultado | null>(null)
  const [enviando, setEnviando] = useState(false)

  const gravado = configuracao.dados
  const texto = digitado ?? (gravado === null ? '' : String(gravado.limiteEstoqueBaixo))
  const explicacao = gravado === null ? null : explicarLimite(lerLimite(texto))

  const salvar = async () => {
    setEnviando(true)
    setResultado(null)
    try {
      const salva = await salvarConfiguracao(lerLimite(texto))
      substituir(salva)
      setDigitado(null)
      setResultado({ tipo: 'salvo' })
    } catch (falha) {
      const recusado = falha instanceof ErroApi && falha.status === 400 && falha.erro !== null
      setResultado(
        recusado
          ? { tipo: 'campo', mensagem: falha.erro as string }
          : { tipo: 'geral', mensagem: MENSAGEM_FALHA_SALVAR_CONFIGURACAO },
      )
    } finally {
      setEnviando(false)
    }
  }

  const editar = (novo: string) => {
    setDigitado(novo)
    setResultado(null)
  }

  return (
    <main className={styles.principal}>
      <PageHeader
        titulo="Configurações"
        acoes={<Button label="Salvar" disabled={gravado === null || enviando} onClick={() => void salvar()} />}
      />
      <div className={styles.conteudo}>
        {configuracao.erro && gravado === null && <Aviso texto={MENSAGEM_FALHA_CARGA_CONFIGURACAO} />}
        {resultado?.tipo === 'geral' && <Aviso texto={resultado.mensagem} />}
        {resultado?.tipo === 'salvo' && <Aviso tom="info" texto="Configurações salvas." />}
        <FormSection titulo="Estoque" subtitulo="Quando o catálogo avisa que um produto está acabando.">
          <div className={styles.campo}>
            <CampoTexto
              rotulo="Limite de estoque baixo"
              valor={texto}
              aoMudar={editar}
              disabled={gravado === null || enviando}
              ajuda="Unidades por variante. 0 desliga o aviso."
              erro={resultado?.tipo === 'campo' ? resultado.mensagem : null}
            />
          </div>
          {explicacao !== null && <Aviso tom="info" texto={explicacao} />}
        </FormSection>
      </div>
    </main>
  )
}
