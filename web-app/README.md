# RC Drive Control — versión web

**URL pública:** https://rc-drive-control.vercel.app

Conversión de la app Android v1.1.0 (cruceta) a una app web (React + TypeScript + Vite, PWA).
Comunicación directa navegador ↔ HC-05 con **Web Serial** (Bluetooth clásico SPP/RFCOMM), 9600 baudios, sin servidor.
No modifica el firmware: con el protocolo **Compatible (original)** envía las mismas letras F/B/L/R/S/X/D/1–8.

## Conectar con Chrome
1. Emparejar el HC-05 en la configuración Bluetooth del sistema (PIN 1234 o 0000).
2. Abrir la URL en **Chrome** (Windows 117+ / Android 138+) o Edge (Windows).
3. Elegir protocolo **Compatible (original)** → **Buscar** → elegir el HC-05 en la lista del navegador.
4. Ir a *Conducción táctil* o *Conducción con teclado*.

Controles: W/↑ = F, S/↓ = B, A/← = L, D/→ = R, Espacio = X (frenar, prioridad), Esc = emergencia.
Mantener para mover; soltar = S. Perder el foco, cambiar de pestaña o bloquear la pantalla = S.

## Limitaciones reales
- El firmware original **no se detiene solo si se pierde la conexión** (no tiene watchdog): si el enlace cae mientras se mueve, el auto sigue con la última orden. La app intenta enviar S, pero si el enlace ya cayó no llega.
- Sin el TX del Arduino cableado no hay datos de sensores en la app (no se inventan).
- Web Serial no muestra el nombre Bluetooth del dispositivo ("Bluetooth SPP (HC-05)").
- No funciona en iPhone/iPad, Firefox ni Safari (no tienen Web Serial). El modo simulación sí funciona.

## Desarrollo
```bash
npm install
npm run dev        # desarrollo
npm test           # 37 pruebas unitarias (lógica portada de Android)
npm run build
node e2e/run.mjs   # 40 verificaciones E2E con Web Serial simulado (requiere Playwright)
```
Publicación: `npx vercel deploy --prod` desde esta carpeta.
