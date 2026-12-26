import { api } from './api'
import type { WaitingRoomStatus } from '../types'

export class WaitingRoomCancelledError extends Error {
  constructor() {
    super('Waiting room cancelled')
    this.name = 'WaitingRoomCancelledError'
  }
}

export interface WaitForPassOptions {
  pollIntervalMs?: number
  maxWaitMs?: number
  signal?: AbortSignal
  onStatus?: (status: WaitingRoomStatus) => void
  sleep?: (ms: number) => Promise<void>
}

const defaultSleep = (ms: number, signal?: AbortSignal) =>
  new Promise<void>((resolve, reject) => {
    if (signal?.aborted) {
      reject(new WaitingRoomCancelledError())
      return
    }
    const onAbort = () => {
      clearTimeout(timer)
      reject(new WaitingRoomCancelledError())
    }
    const timer = setTimeout(() => {
      signal?.removeEventListener('abort', onAbort)
      resolve()
    }, ms)
    signal?.addEventListener('abort', onAbort, { once: true })
  })

/**
 * Joins the event's virtual waiting room and polls `/status` until `ADMITTED`.
 * Re-joins if the backend reports `NOT_IN_QUEUE`.
 */
export async function waitForCheckoutPass(
  eventId: string,
  options: WaitForPassOptions = {},
): Promise<WaitingRoomStatus> {
  const {
    pollIntervalMs = 2000,
    maxWaitMs = 5 * 60 * 1000,
    signal,
    onStatus,
    sleep,
  } = options

  const checkCancelled = () => {
    if (signal?.aborted) throw new WaitingRoomCancelledError()
  }

  checkCancelled()
  let current = await api<WaitingRoomStatus>(`/events/${eventId}/waiting-room/join`, {
    method: 'POST',
    signal,
  })
  onStatus?.(current)

  const deadline = Date.now() + maxWaitMs
  while (current.status !== 'ADMITTED') {
    checkCancelled()
    if (Date.now() >= deadline) {
      throw new Error('Waiting room timed out. Please try again.')
    }

    if (sleep) {
      await sleep(pollIntervalMs)
    } else {
      await defaultSleep(pollIntervalMs, signal)
    }
    checkCancelled()

    if (current.status === 'NOT_IN_QUEUE') {
      current = await api<WaitingRoomStatus>(`/events/${eventId}/waiting-room/join`, {
        method: 'POST',
        signal,
      })
    } else {
      current = await api<WaitingRoomStatus>(`/events/${eventId}/waiting-room/status`, {
        signal,
      })
    }
    onStatus?.(current)
  }

  return current
}
