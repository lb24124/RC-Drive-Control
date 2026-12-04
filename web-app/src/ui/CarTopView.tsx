// Traduccion de android-app/.../ui/components/CarTopView.kt (Canvas -> SVG)
// Vehiculo visto desde arriba. Motores A y B: lado derecho; C y D: lado izquierdo.
// (Se dibuja A y C adelante; la posicion real de cada motor se verifica en el vehiculo.)
import { useEffect, useRef, useState } from 'react'
import { alpha, ORANGE, Safety, type RcPalette } from './theme'
import { obstacleColor, SOURCE_LABEL, type DataSource, type ObstacleView } from './vehicleView'

interface Props {
  motors: number[] | null; source: DataSource; braking: boolean
  front: ObstacleView; rear: ObstacleView; palette: RcPalette
}

export function CarTopView({ motors, source, braking, front, rear, palette: p }: Props) {
  const ref = useRef<HTMLDivElement>(null)
  const [size, setSize] = useState({ w: 300, h: 300 })
  useEffect(() => {
    const el = ref.current
    if (!el) return
    const ro = new ResizeObserver(() => setSize({ w: el.clientWidth, h: el.clientHeight }))
    ro.observe(el)
    setSize({ w: el.clientWidth, h: el.clientHeight })
    return () => ro.disconnect()
  }, [])

  const { w, h } = size
  const carW = Math.min(w * 0.42, h * 0.36)
  const carH = carW * 1.75
  const cx = w / 2, cy = h / 2
  const left = cx - carW / 2, top = cy - carH / 2
  const ww = carW * 0.22, wh = carH * 0.24
  const pos: [number, number][] = [
    [left + carW - ww * 0.35, top + carH * 0.12],
    [left + carW - ww * 0.35, top + carH * 0.64],
    [left - ww * 0.65, top + carH * 0.12],
    [left - ww * 0.65, top + carH * 0.64],
  ]
  const rr = carW * 0.3
  const gid = `body-${p.accent.replace('#', '')}`
  const [srcLabel, srcColor] = SOURCE_LABEL[source]

  return (
    <div ref={ref} className="car-view" data-testid="car-view">
      {w > 0 && h > 0 && (
        <svg width={w} height={h} viewBox={`0 0 ${w} ${h}`} role="img" aria-label="Vehículo visto desde arriba">
          <defs>
            <linearGradient id={gid} x1="0" x2="1" y1="0" y2="0">
              <stop offset="0" stopColor={p.metalDark} />
              <stop offset="0.5" stopColor={alpha(p.metalLight, 0.9)} />
              <stop offset="1" stopColor={p.metalDark} />
            </linearGradient>
          </defs>
          <ObstacleArc v={front} cx={cx} y={top - carH * 0.04} carW={carW} front h={h} />
          <ObstacleArc v={rear} cx={cx} y={top + carH + carH * 0.04} carW={carW} front={false} h={h} />
          {pos.map(([x, y], i) => (
            <Wheel key={i} x={x} y={y} sw={ww} sh={wh} name={'ABCD'[i]} pct={motors ? motors[i] ?? null : null}
              braking={braking} rightSide={i < 2} p={p} />
          ))}
          {/* Carroceria */}
          <rect x={left + 4} y={top + 8} width={carW} height={carH} rx={rr} fill="rgba(0,0,0,0.5)" />
          <rect x={left} y={top} width={carW} height={carH} rx={rr} fill={`url(#${gid})`} />
          <rect x={left} y={top} width={carW} height={carH} rx={rr} fill="none" stroke={p.accent} strokeWidth={carW * 0.025} />
          {/* Parabrisas y luneta */}
          <path fill="#0E1A24" d={`M${left + carW * 0.18},${top + carH * 0.3} L${left + carW * 0.82},${top + carH * 0.3} L${left + carW * 0.72},${top + carH * 0.42} L${left + carW * 0.28},${top + carH * 0.42} Z`} />
          <rect fill="#0E1A24" x={left + carW * 0.26} y={top + carH * 0.76} width={carW * 0.48} height={carH * 0.07} />
          {/* Franja central */}
          <rect fill={alpha(p.accent, 0.8)} x={cx - carW * 0.05} y={top + carH * 0.02} width={carW * 0.1} height={carH * 0.26} />
          {/* Faros */}
          <circle fill="#FFF59D" r={carW * 0.06} cx={left + carW * 0.2} cy={top + carH * 0.05} />
          <circle fill="#FFF59D" r={carW * 0.06} cx={left + carW * 0.8} cy={top + carH * 0.05} />
          <circle fill={braking ? Safety.Danger : '#5D1A1A'} r={carW * 0.06} cx={left + carW * 0.2} cy={top + carH * 0.96} />
          <circle fill={braking ? Safety.Danger : '#5D1A1A'} r={carW * 0.06} cx={left + carW * 0.8} cy={top + carH * 0.96} />
          <text x={cx} y={cy + carH * 0.08} textAnchor="middle" dominantBaseline="middle" fill={srcColor} fontSize={10} fontWeight="bold">{srcLabel}</text>
          <text x={left - ww * 0.65} y={top + carH * 0.47} dominantBaseline="hanging" fill={p.textDim} fontSize={10}>IZQ</text>
          <text x={left + carW + ww * 0.65} y={top + carH * 0.47} dominantBaseline="hanging" textAnchor="end" fill={p.textDim} fontSize={10}>DER</text>
        </svg>
      )}
    </div>
  )
}

function Wheel({ x, y, sw, sh, name, pct, braking, rightSide, p }:
  { x: number; y: number; sw: number; sh: number; name: string; pct: number | null; braking: boolean; rightSide: boolean; p: RcPalette }) {
  const col = pct === null ? Safety.Off : braking && pct === 0 ? Safety.Danger : pct > 0 ? Safety.Ok : pct < 0 ? ORANGE : p.textDim
  const r = sw * 0.3
  const cxw = x + sw / 2, cyw = y + sh / 2, a = sh * 0.22
  const dir = pct !== null && pct > 0 ? -1 : 1
  const tx = rightSide ? x + sw * 1.25 : x - sw * 0.25
  return (
    <g data-testid={`wheel-${name}`} data-pct={pct ?? ''}>
      <rect x={x} y={y} width={sw} height={sh} rx={r} fill="#111316" />
      {[1, 2, 3, 4, 5].map((k) => <line key={k} x1={x} x2={x + sw} y1={y + (sh * k) / 6} y2={y + (sh * k) / 6} stroke="#2A2E33" strokeWidth={2} />)}
      <rect x={x} y={y} width={sw} height={sh} rx={r} fill="none" stroke={col} strokeWidth={sw * 0.12} />
      {pct !== null && pct !== 0 && (
        <path fill={col} d={`M${cxw},${cyw + dir * a} L${cxw - sw * 0.3},${cyw - dir * a * 0.2} L${cxw + sw * 0.3},${cyw - dir * a * 0.2} Z`} />
      )}
      <text x={tx} y={cyw} textAnchor={rightSide ? 'start' : 'end'} fill={col} fontSize={11} fontWeight="bold">
        <tspan x={tx} dy="-0.2em">{name}</tspan>
        <tspan x={tx} dy="1.15em">{pct === null ? '--' : `${Math.abs(pct)}%`}</tspan>
      </text>
    </g>
  )
}

function ObstacleArc({ v, cx, y, carW, front, h }: { v: ObstacleView; cx: number; y: number; carW: number; front: boolean; h: number }) {
  const col = obstacleColor(v.level)
  const n = v.level === 'DANGER' ? 3 : v.level === 'CAUTION' ? 2 : 1
  const arcs = [0, 1, 2].map((i) => {
    const r = carW * (0.45 + i * 0.17)
    const op = i < n ? 0.95 - i * 0.15 : 0.12
    const ccy = front ? y + r : y - r
    const a0 = ((front ? 235 : 55) * Math.PI) / 180, a1 = ((front ? 305 : 125) * Math.PI) / 180
    const p0 = [cx + r * Math.cos(a0), ccy + r * Math.sin(a0)], p1 = [cx + r * Math.cos(a1), ccy + r * Math.sin(a1)]
    return <path key={i} d={`M${p0[0]},${p0[1]} A${r},${r} 0 0 1 ${p1[0]},${p1[1]}`} fill="none" stroke={col} strokeOpacity={op} strokeWidth={carW * 0.05} />
  })
  const th = 15
  const ty = front ? Math.max(0, y - carW * 0.62 - th) : Math.min(h - th, y + carW * 0.62)
  return (
    <g data-testid={front ? 'obstacle-front' : 'obstacle-rear'}>
      {arcs}
      <text x={cx} y={ty} textAnchor="middle" dominantBaseline="hanging" fill={col} fontSize={12} fontWeight="bold">{v.text}</text>
    </g>
  )
}
