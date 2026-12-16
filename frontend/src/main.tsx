import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { AtendimentosPage } from './pages/AtendimentosPage'
import './styles/tokens.css'
import './styles/global.css'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AtendimentosPage />
  </StrictMode>,
)
