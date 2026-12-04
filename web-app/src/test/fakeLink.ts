import type { LinkState, VehicleLink } from '../core/controller'
export class FakeLink implements VehicleLink {
  state: LinkState = { kind: 'connected', name: 'HC-05', address: '00:00' }
  readonly isSimulated = false
  movement: string[] = []
  priority: string[] = []
  get all() { return [...this.movement, ...this.priority] }
  sendMovement(d: string) { this.movement.push(d) }
  sendPriority(d: string) { this.priority.push(d) }
  disconnect() { this.state = { kind: 'disconnected' } }
}
