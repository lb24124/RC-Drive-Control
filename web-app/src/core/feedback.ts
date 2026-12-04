// Equivalente web de android-app/.../feedback/Feedback.kt: tonos (Web Audio) y vibracion.
export type FeedbackKind = 'OBSTACLE' | 'EMERGENCY' | 'DISCONNECTED' | 'CONNECTED' | 'WARNING'

export class Feedback {
  soundEnabled = true
  vibrationEnabled = true
  private ctx: AudioContext | null = null

  private audio(): AudioContext | null {
    try {
      if (!this.ctx) {
        const C = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
        if (!C) return null
        this.ctx = new C()
      }
      if (this.ctx.state === 'suspended') void this.ctx.resume()
      return this.ctx
    } catch { return null }
  }

  /** Desbloquea el audio con un gesto del usuario (politica de autoplay). */
  unlock() { this.audio() }

  private tone(seq: [number, number][]) {
    const ctx = this.audio()
    if (!ctx) return
    let t = ctx.currentTime
    for (const [hz, ms] of seq) {
      const o = ctx.createOscillator(), g = ctx.createGain()
      o.type = 'square'; o.frequency.value = hz
      g.gain.setValueAtTime(0.08, t); g.gain.setValueAtTime(0, t + ms / 1000)
      o.connect(g).connect(ctx.destination)
      o.start(t); o.stop(t + ms / 1000 + 0.01)
      t += ms / 1000 + 0.03
    }
  }

  signal(kind: FeedbackKind) {
    if (this.soundEnabled) {
      switch (kind) {
        case 'OBSTACLE': this.tone([[880, 120], [880, 120]]); break
        case 'EMERGENCY': this.tone([[1200, 150], [800, 150], [1200, 150], [800, 150]]); break
        case 'DISCONNECTED': this.tone([[500, 200], [350, 200]]); break
        case 'CONNECTED': this.tone([[700, 90], [1050, 110]]); break
        case 'WARNING': this.tone([[950, 200]]); break
      }
    }
    if (this.vibrationEnabled && typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      const ms = kind === 'EMERGENCY' ? 400 : kind === 'OBSTACLE' ? 250 : kind === 'DISCONNECTED' ? 300 : 60
      try { navigator.vibrate(ms) } catch { /* */ }
    }
  }

  tap() {
    if (this.vibrationEnabled && typeof navigator !== 'undefined' && 'vibrate' in navigator) {
      try { navigator.vibrate(20) } catch { /* */ }
    }
  }
}
