// Pruebas de extremo a extremo con Playwright (Chromium) y un navigator.serial SIMULADO.
// Verifica los bytes que la app escribiria al HC-05. NO reemplaza la prueba fisica con el vehiculo.
// Uso: npm run build && node e2e/run.mjs [URL]   (sin URL levanta "vite preview" en :4173)
import { spawn } from 'node:child_process'
import { mkdirSync } from 'node:fs'
import { createRequire } from 'node:module'
const require = createRequire(import.meta.url)
let pw
try { pw = require('playwright') } catch { pw = require(`${process.env.NODE_PATH ?? '/usr/local/lib/node_modules'}/playwright`) }
const { chromium, devices } = pw

const OUT = new URL('./screenshots/', import.meta.url).pathname
mkdirSync(OUT, { recursive: true })
let base = process.argv[2]
let server
if (!base) {
  server = spawn('npx', ['vite', 'preview', '--port', '4173', '--strictPort'], { stdio: 'ignore' })
  base = 'http://localhost:4173/'
  for (let i = 0; i < 50; i++) { try { await fetch(base); break } catch { await new Promise((r) => setTimeout(r, 200)) } }
}

// ----------------------------------------------------------------- mock de Web Serial
const MOCK = () => {
  const tx = []; window.__tx = tx; window.__open = null; window.__reqOpts = null
  const listeners = {}
  const port = {
    connected: true,
    getInfo: () => ({ bluetoothServiceClassId: '00001101-0000-1000-8000-00805f9b34fb' }),
    async open(o) { window.__open = o; this.readable = new ReadableStream({ start(c) { window.__rx = c } }); this.writable = new WritableStream({ write(ch) { tx.push(new TextDecoder().decode(ch)) } }) },
    async close() { window.__closed = (window.__closed ?? 0) + 1 },
    readable: null, writable: null,
  }
  window.__port = port
  let granted = false
  Object.defineProperty(navigator, 'serial', { configurable: true, value: {
    async requestPort(o) { window.__reqOpts = o; granted = true; return port },
    async getPorts() { return granted ? [port] : [] },
    addEventListener(t, f) { (listeners[t] ??= []).push(f) },
    removeEventListener() {},
  } })
  window.__fireDisconnect = () => { port.connected = false; (listeners.disconnect ?? []).forEach((f) => f({ target: port })) }
}

let fails = 0
const results = []
const check = (name, ok, extra = '') => { results.push(`${ok ? 'OK  ' : 'FAIL'} ${name}${extra ? ' — ' + extra : ''}`); if (!ok) fails++ }
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

const browser = await chromium.launch()
try {
  // ======================================================= escritorio + Web Serial simulado
  {
    const ctx = await browser.newContext({ viewport: { width: 1366, height: 768 } })
    const page = await ctx.newPage()
    const errors = []
    page.on('pageerror', (e) => errors.push(e.message))
    page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text()) })
    await page.addInitScript(MOCK)
    await page.goto(base)
    await page.getByText('RC Drive Control').first().waitFor()
    check('Inicio carga', true)
    await page.screenshot({ path: OUT + 'desktop-inicio.png' })
    await page.getByRole('button', { name: 'Buscar' }).click()
    await page.getByTestId('home-link-status').filter({ hasText: /^Conectado/ }).waitFor({ timeout: 3000 })
    const open = await page.evaluate(() => window.__open)
    const req = await page.evaluate(() => window.__reqOpts)
    check('Abre a 9600 baudios', open?.baudRate === 9600, JSON.stringify(open))
    check('Selector pide UUID SPP', JSON.stringify(req).includes('00001101-0000-1000-8000-00805f9b34fb'))
    const tx = async () => page.evaluate(() => window.__tx.join(''))
    const clear = () => page.evaluate(() => { window.__tx.length = 0 })

    // ---- tactil (con mouse = puntero)
    await page.getByTestId('mode-touch').click()
    await sleep(400); await clear()
    const hold = async (id, ms = 300) => {
      const b = await page.getByTestId(id).boundingBox()
      await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2); await page.mouse.down(); await sleep(ms)
      const during = await tx(); await page.mouse.up(); await sleep(300); return [during, await tx()]
    }
    for (const [id, ch] of [['pad-F', 'F'], ['pad-B', 'B'], ['pad-L', 'L'], ['pad-R', 'R']]) {
      await clear(); const [during, after] = await hold(id)
      check(`Cruceta ${ch}: envia ${ch} una vez y S al soltar`, during === ch && after === ch + 'SSS', JSON.stringify(after))
    }
    await clear(); const [dx, ax] = await hold('pad-X')
    check('FRENAR envia X (prioridad, x3) y S al soltar', dx === 'XXX' && ax.startsWith('XXX'), JSON.stringify(ax))
    await page.screenshot({ path: OUT + 'desktop-tactil.png' })

    // ---- perdida de foco mientras se mantiene F
    await clear()
    const bf = await page.getByTestId('pad-F').boundingBox()
    await page.mouse.move(bf.x + 20, bf.y + 20); await page.mouse.down(); await sleep(200)
    await page.evaluate(() => window.dispatchEvent(new Event('blur'))); await sleep(300)
    let t = await tx(); check('Perder el foco con F pulsado envia S', t.startsWith('F') && t.endsWith('S'), JSON.stringify(t))
    await page.mouse.up(); await sleep(200)
    await clear(); await page.evaluate(() => { Object.defineProperty(document, 'visibilityState', { value: 'hidden', configurable: true }); document.dispatchEvent(new Event('visibilitychange')) })
    await sleep(200); await page.evaluate(() => { Object.defineProperty(document, 'visibilityState', { value: 'visible', configurable: true }) })

    // ---- teclado
    await page.getByRole('button', { name: 'Volver al inicio' }).click()
    await page.getByTestId('mode-keyboard').click(); await sleep(400)
    for (const [key, ch] of [['w', 'F'], ['s', 'B'], ['a', 'L'], ['d', 'R'], ['ArrowUp', 'F'], ['ArrowDown', 'B'], ['ArrowLeft', 'L'], ['ArrowRight', 'R']]) {
      await clear(); await page.keyboard.down(key); await sleep(400); const d = await tx(); await page.keyboard.up(key); await sleep(300)
      check(`Tecla ${key} → ${ch}, soltar → S`, d === ch && (await tx()) === ch + 'SSS', JSON.stringify(await tx()))
    }
    await clear(); await page.keyboard.down('w'); await sleep(200); await page.keyboard.down('Space'); await sleep(200)
    await page.keyboard.up('Space'); await sleep(300)
    t = await tx(); check('Espacio = X con prioridad; al soltar no reanuda F', t.startsWith('FXXX') && !t.slice(4).includes('F'), JSON.stringify(t))
    await page.keyboard.up('w'); await sleep(200)
    await clear(); await page.keyboard.down('w'); await sleep(200); await page.keyboard.down('d'); await sleep(300)
    t = await tx(); check('Dos direcciones a la vez = S', t.startsWith('F') && t.endsWith('SSS') && !t.includes('R'), JSON.stringify(t))
    await page.keyboard.up('d'); await sleep(300)
    t = await tx(); check('Soltar una de las dos no reanuda', !t.slice(1).includes('F'), JSON.stringify(t))
    await page.keyboard.up('w'); await sleep(200)
    await clear(); await page.keyboard.press('Escape'); await sleep(300)
    t = await tx(); check('Escape = emergencia (X x3)', t === 'XXX', JSON.stringify(t))
    await page.getByTestId('rearm').waitFor({ timeout: 1000 })
    await page.keyboard.down('w'); await sleep(300); t = await tx(); check('En emergencia W no mueve', !t.includes('F'), JSON.stringify(t))
    await page.keyboard.up('w')
    await page.getByTestId('rearm').click(); await sleep(200)
    await page.screenshot({ path: OUT + 'desktop-teclado.png' })

    // ---- desconexion del dispositivo con W pulsada y reconexion sin movimiento
    await clear(); await page.keyboard.down('w'); await sleep(300)
    await page.evaluate(() => { window.__port.connected = false }); await sleep(900)
    const st = await page.getByTestId('link-status').textContent()
    check('Detecta perdida del enlace (sondeo, sin depender del evento)', !/^Conectado/.test(st), st)
    t = await tx(); check('Tras el error intenta enviar S', t.endsWith('S'), JSON.stringify(t))
    await page.evaluate(() => { window.__port.connected = true })
    await page.getByRole('button', { name: 'Volver al inicio' }).click()
    await page.keyboard.up('w'); await page.keyboard.down('w') // tecla mantenida al reconectar
    await clear(); await page.getByRole('button', { name: 'Conectar', exact: true }).click(); await sleep(800)
    t = await tx(); check('Reconectar con W mantenida no mueve', !t.includes('F'), JSON.stringify(t))
    await page.keyboard.up('w')

    // ---- diagnostico: prueba de motores
    await page.getByRole('button', { name: 'Diagnóstico' }).click(); await page.getByTestId('test-C-back').waitFor(); await sleep(300); await clear()
    const tb = await page.getByTestId('test-C-back').boundingBox()
    await page.mouse.move(tb.x + 10, tb.y + 10); await page.mouse.down(); await sleep(300); await page.mouse.up(); await sleep(300)
    t = await tx(); check('Prueba motor C atras = "7" y S al soltar', t === '7SSS', JSON.stringify(t))
    await clear(); await page.getByRole('button', { name: 'D distancias' }).click(); await sleep(100)
    check('Boton D distancias envia D', (await tx()) === 'D')
    await page.evaluate(() => window.__rx.enqueue(new TextEncoder().encode('Distancia delantera: 23 cm\r\n'))); await sleep(200)
    check('Muestra texto recibido del Arduino en el registro', (await page.getByTestId('log').textContent()).includes('Distancia delantera: 23 cm'))
    await page.screenshot({ path: OUT + 'desktop-diagnostico.png' })

    // ---- desconexion segura
    await page.getByRole('button', { name: 'Volver al inicio' }).click(); await clear()
    await page.getByRole('button', { name: 'Desconectar' }).click(); await sleep(700)
    t = await tx(); check('Desconectar envia S antes de cerrar', t.includes('S') && (await page.evaluate(() => window.__closed)) >= 1, JSON.stringify(t))
    await page.getByRole('button', { name: 'Configuración' }).click(); await sleep(200)
    await page.screenshot({ path: OUT + 'desktop-configuracion.png' })
    check('Sin errores de consola', errors.length === 0, errors.join(' | '))
    await ctx.close()
  }

  // ======================================================= navegador sin Web Serial
  {
    const ctx = await browser.newContext({ viewport: { width: 1280, height: 720 } })
    const page = await ctx.newPage()
    await page.addInitScript(() => { delete Navigator.prototype.serial })
    await page.goto(base)
    const txt = await page.textContent('body')
    check('Navegador sin Web Serial muestra aviso', /no (es compatible|admite)|Web Serial/i.test(txt))
    await page.screenshot({ path: OUT + 'sin-webserial.png' })
    await ctx.close()
  }

  // ======================================================= telefono horizontal, tactil real (CDP) + simulacion
  for (const [name, dev] of [['telefono', devices['Pixel 7 landscape']], ['tablet', devices['Galaxy Tab S4 landscape']]]) {
    const ctx = await browser.newContext({ ...dev })
    const page = await ctx.newPage()
    await page.goto(base)
    await page.getByText('RC Drive Control').first().waitFor()
    const over = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)
    check(`${name}: sin desplazamiento horizontal`, !over)
    await page.screenshot({ path: OUT + `${name}-inicio.png` })
    await page.getByTestId('sim-switch').tap()
    await page.getByTestId('mode-touch').tap(); await sleep(400)
    const cdp = await ctx.newCDPSession(page)
    const b = await page.getByTestId('pad-F').boundingBox()
    const pt = [{ x: b.x + b.width / 2, y: b.y + b.height / 2, id: 1 }]
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: pt }); await sleep(700)
    const pct = await page.getByTestId('wheel-A').getAttribute('data-pct')
    check(`${name}: tactil mantiene F (simulacion, ruedas giran)`, Number(pct) > 0, `wheel-A=${pct}`)
    await page.screenshot({ path: OUT + `${name}-tactil-simulacion.png` })
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] }); await sleep(500)
    const pct2 = await page.getByTestId('wheel-A').getAttribute('data-pct')
    check(`${name}: al soltar se detiene`, Number(pct2) === 0, `wheel-A=${pct2}`)
    const over2 = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth || document.documentElement.scrollHeight > window.innerHeight + 1)
    check(`${name}: pantalla de conduccion entra sin desplazamiento`, !over2)
    await ctx.close()
  }
  // ======================================================= telefono vertical
  {
    const ctx = await browser.newContext({ ...devices['Pixel 7'] })
    const page = await ctx.newPage(); await page.goto(base); await sleep(300)
    check('telefono vertical: sin desplazamiento horizontal', !(await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth)))
    await page.screenshot({ path: OUT + 'telefono-vertical.png', fullPage: true })
    await ctx.close()
  }
} catch (e) {
  check('Excepcion en la prueba', false, e.stack)
} finally {
  await browser.close()
  server?.kill()
}
console.log(results.join('\n'))
console.log(`\n${results.length - fails}/${results.length} verificaciones OK`)
process.exit(fails ? 1 : 0)
