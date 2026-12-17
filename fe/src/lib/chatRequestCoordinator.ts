export interface ChatTurn {
  requestId: string
  sequence: number
  controller: AbortController
  supersedesRequestId?: string
}

/** Owns one visible conversation; late callbacks must pass isCurrent before changing UI. */
export class ChatRequestCoordinator {
  readonly conversationId = crypto.randomUUID()
  private sequence = 0
  private active: ChatTurn | null = null
  private sessionPromise: Promise<number> | null = null
  private sessionId: number | null
  private createSession: (conversationId: string, content: string) => Promise<number>
  private cancelRequest: (requestId: string) => Promise<void>

  constructor(
    sessionId: number | null,
    createSession: (conversationId: string, content: string) => Promise<number>,
    cancelRequest: (requestId: string) => Promise<void>,
  ) {
    this.sessionId = sessionId
    this.createSession = createSession
    this.cancelRequest = cancelRequest
  }

  begin(requestId: string): ChatTurn {
    const previous = this.active
    if (previous) {
      previous.controller.abort()
      // The next stream also supersedes the old request if this HTTP call fails.
      void this.cancelRequest(previous.requestId).catch(() => {})
    }
    const turn = {
      requestId, sequence: ++this.sequence, controller: new AbortController(),
      supersedesRequestId: previous?.requestId,
    }
    this.active = turn
    return turn
  }

  isCurrent(turn: ChatTurn): boolean {
    return this.active === turn && !turn.controller.signal.aborted
  }

  isRequestActive(requestId: string): boolean {
    return this.active?.requestId === requestId && !this.active.controller.signal.aborted
  }

  async getSession(content: string): Promise<number> {
    if (this.sessionId !== null) return this.sessionId
    this.sessionPromise ??= this.createSession(this.conversationId, content).then(id => {
      this.sessionId = id
      return id
    }).catch(error => {
      this.sessionPromise = null
      throw error
    })
    return this.sessionPromise
  }

  finish(turn: ChatTurn): void {
    if (this.active === turn) this.active = null
  }

  detach(): void {
    this.active?.controller.abort()
    this.active = null
  }
}
