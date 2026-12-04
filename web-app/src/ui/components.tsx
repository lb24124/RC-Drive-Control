// Traduccion de android-app/.../ui/components/Common.kt (+ iconos Material, como en la app Android)
import { useEffect, useRef, useState, type CSSProperties, type ReactNode } from 'react'
import arrowBack from '@material-design-icons/svg/filled/arrow_back.svg?raw'
import bluetooth from '@material-design-icons/svg/filled/bluetooth.svg?raw'
import bluetoothSearching from '@material-design-icons/svg/filled/bluetooth_searching.svg?raw'
import build from '@material-design-icons/svg/filled/build.svg?raw'
import keyboard from '@material-design-icons/svg/filled/keyboard.svg?raw'
import linkOff from '@material-design-icons/svg/filled/link_off.svg?raw'
import science from '@material-design-icons/svg/filled/science.svg?raw'
import settings from '@material-design-icons/svg/filled/settings.svg?raw'
import motorsports from '@material-design-icons/svg/filled/sports_motorsports.svg?raw'
import touchApp from '@material-design-icons/svg/filled/touch_app.svg?raw'
import tune from '@material-design-icons/svg/filled/tune.svg?raw'
import { alpha } from './theme'

const ICONS = { arrowBack, bluetooth, bluetoothSearching, build, keyboard, linkOff, science, settings, motorsports, touchApp, tune }
export type IconName = keyof typeof ICONS

export function Icon({ name, size = 24, color = 'currentColor' }: { name: IconName; size?: number; color?: string }) {
  return (
    <span className="icon" aria-hidden="true" style={{ width: size, height: size, color }}
      dangerouslySetInnerHTML={{ __html: ICONS[name] }} />
  )
}

/** Panel con fondo oscuro, borde metalico y esquinas redondeadas. */
export function Panel({ title, padding = 12, className = '', style, children }:
  { title?: string; padding?: number; className?: string; style?: CSSProperties; children?: ReactNode }) {
  return (
    <div className={`panel ${className}`} style={{ padding, ...style }}>
      {title !== undefined && <div className="panel-title">{title.toUpperCase()}</div>}
      {children}
    </div>
  )
}

/** Indicador luminoso (LED). */
export function Led({ color, on = true, size = 12 }: { color: string; on?: boolean; size?: number }) {
  const bg = on
    ? `radial-gradient(circle, rgba(255,255,255,0.9) 0%, ${color} 50%, ${alpha(color, 0.6)} 100%)`
    : 'radial-gradient(circle, #3A3F45 0%, #1C1F23 100%)'
  return <span className="led" style={{ width: size, height: size, background: bg }} />
}

/** Etiqueta pequeña de estado. */
export function Badge({ text, color, filled = false }: { text: string; color: string; filled?: boolean }) {
  return (
    <span className="badge" style={{ background: filled ? color : alpha(color, 0.15), borderColor: color, color: filled ? '#000' : color }}>
      {text}
    </span>
  )
}

/** Boton principal con acabado metalico. */
export function RcButton({ text, onClick, icon, color, enabled = true, className = '', style }:
  { text: string; onClick: () => void; icon?: IconName; color?: string; enabled?: boolean; className?: string; style?: CSSProperties }) {
  return (
    <button type="button" className={`rc-button ${className}`} disabled={!enabled} onClick={onClick}
      style={{ ...(color && enabled ? { background: color, color: '#000' } : {}), ...style }}>
      {icon && <Icon name={icon} size={20} />}
      <span>{text}</span>
    </button>
  )
}

/**
 * Boton de "mantener pulsado": onPress al tocar, onRelease al soltar, al cancelar el gesto,
 * al perder la captura del puntero o si el boton desaparece (seguridad: nunca queda activo).
 * Cada boton gestiona su propio puntero: admite multitactil.
 */
export function HoldButton({ text, onPress, onRelease, color, enabled = true, fontSize = 14, className = '', style, testId }:
  { text: string; onPress: () => void; onRelease: () => void; color: string; enabled?: boolean; fontSize?: number; className?: string; style?: CSSProperties; testId?: string }) {
  const [pressed, setPressed] = useState(false)
  const pointer = useRef<number | null>(null)
  const cb = useRef({ onPress, onRelease })
  cb.current = { onPress, onRelease }
  const pressedRef = useRef(false)

  const release = () => {
    if (!pressedRef.current) return
    pressedRef.current = false; pointer.current = null; setPressed(false); cb.current.onRelease()
  }
  useEffect(() => () => { if (pressedRef.current) { pressedRef.current = false; cb.current.onRelease() } }, [])
  useEffect(() => { if (!enabled) release() }, [enabled]) // eslint-disable-line react-hooks/exhaustive-deps

  return (
    <div
      className={`hold-button ${pressed ? 'pressed' : ''} ${className}`}
      data-testid={testId}
      role="button"
      aria-pressed={pressed}
      aria-disabled={!enabled}
      style={{ borderColor: enabled ? color : 'var(--panel-border)', background: pressed ? color : undefined, fontSize, ...style }}
      onPointerDown={(e) => {
        if (!enabled || pressedRef.current) return
        e.preventDefault()
        try { e.currentTarget.setPointerCapture(e.pointerId) } catch { /* */ }
        pointer.current = e.pointerId; pressedRef.current = true; setPressed(true); cb.current.onPress()
      }}
      onPointerUp={(e) => { if (e.pointerId === pointer.current) release() }}
      onPointerCancel={(e) => { if (e.pointerId === pointer.current) release() }}
      onLostPointerCapture={(e) => { if (e.pointerId === pointer.current) release() }}
      onContextMenu={(e) => e.preventDefault()}
    >
      <span style={{ color: pressed ? '#000' : enabled ? 'var(--text)' : 'var(--text-dim)', whiteSpace: 'pre-line', lineHeight: 1.1 }}>{text}</span>
    </div>
  )
}

/** Aviso destacado. */
export function Banner({ text, color }: { text: string; color: string }) {
  return (
    <div className="banner" style={{ background: alpha(color, 0.16), borderColor: alpha(color, 0.8), color }}>
      <Led color={color} size={10} />
      <span>{text}</span>
    </div>
  )
}

export function Switch({ checked, onChange, enabled = true, testId }: { checked: boolean; onChange: (v: boolean) => void; enabled?: boolean; testId?: string }) {
  return (
    <button type="button" role="switch" aria-checked={checked} disabled={!enabled} data-testid={testId}
      className={`switch ${checked ? 'on' : ''}`} onClick={() => onChange(!checked)}>
      <span className="thumb" />
    </button>
  )
}

export function Slider({ value, min, max, step = 1, onChange, onCommit, enabled = true }:
  { value: number; min: number; max: number; step?: number; onChange: (v: number) => void; onCommit?: (v: number) => void; enabled?: boolean }) {
  return (
    <input type="range" className="slider" min={min} max={max} step={step} value={value} disabled={!enabled}
      onChange={(e) => onChange(Number(e.target.value))}
      onPointerUp={(e) => onCommit?.(Number((e.target as HTMLInputElement).value))}
      onKeyUp={(e) => onCommit?.(Number((e.target as HTMLInputElement).value))} />
  )
}
