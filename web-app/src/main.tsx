import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { registerSW } from 'virtual:pwa-register'
import { App } from './App'
import { AppModel } from './model'
import './styles.css'

const model = new AppModel()
;(window as unknown as { rcdc?: AppModel }).rcdc = model // solo para diagnostico y pruebas automatizadas

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App m={model} />
  </StrictMode>,
)

if ('serviceWorker' in navigator && import.meta.env.PROD) registerSW({ immediate: true })
