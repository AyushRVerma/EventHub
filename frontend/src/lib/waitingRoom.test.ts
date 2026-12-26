import { describe, expect, it, vi, beforeEach } from 'vitest'
import * as apiModule from './api'
import { waitForCheckoutPass, WaitingRoomCancelledError } from './waitingRoom'
import type { WaitingRoomStatus } from '../types'

describe('waitForCheckoutPass', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('returns immediately when /waiting-room/join returns ADMITTED', async () => {
    const admitted: WaitingRoomStatus = {
      eventId: 'evt-1',
      status: 'ADMITTED',
      position: 0,
      totalWaiting: 0,
      passRemainingSeconds: 300,
      message: 'Proceed to checkout',
    }
    const apiSpy = vi.spyOn(apiModule, 'api').mockResolvedValueOnce(admitted)

    const result = await waitForCheckoutPass('evt-1')

    expect(result).toEqual(admitted)
    expect(apiSpy).toHaveBeenCalledTimes(1)
    expect(apiSpy).toHaveBeenCalledWith('/events/evt-1/waiting-room/join', expect.objectContaining({ method: 'POST' }))
  })

  it('polls /waiting-room/status until ADMITTED', async () => {
    const waiting1: WaitingRoomStatus = {
      eventId: 'evt-1',
      status: 'WAITING',
      position: 3,
      totalWaiting: 10,
      message: 'You are #3 in the waiting room.',
    }
    const admitted: WaitingRoomStatus = {
      eventId: 'evt-1',
      status: 'ADMITTED',
      position: 0,
      totalWaiting: 0,
      passRemainingSeconds: 300,
      message: 'It is your turn!',
    }
    const apiSpy = vi
      .spyOn(apiModule, 'api')
      .mockResolvedValueOnce(waiting1)
      .mockResolvedValueOnce(admitted)
    const seen: string[] = []

    const result = await waitForCheckoutPass('evt-1', {
      pollIntervalMs: 1,
      sleep: async () => {},
      onStatus: (s) => seen.push(s.status),
    })

    expect(result).toEqual(admitted)
    expect(seen).toEqual(['WAITING', 'ADMITTED'])
    expect(apiSpy).toHaveBeenNthCalledWith(1, '/events/evt-1/waiting-room/join', expect.objectContaining({ method: 'POST' }))
    expect(apiSpy).toHaveBeenNthCalledWith(2, '/events/evt-1/waiting-room/status', expect.any(Object))
  })

  it('stops cleanly when aborted while waiting', async () => {
    const controller = new AbortController()
    const waiting: WaitingRoomStatus = {
      eventId: 'evt-1',
      status: 'WAITING',
      position: 2,
      totalWaiting: 5,
      message: 'Waiting...',
    }
    vi.spyOn(apiModule, 'api').mockResolvedValueOnce(waiting)

    await expect(
      waitForCheckoutPass('evt-1', {
        pollIntervalMs: 5000,
        signal: controller.signal,
        onStatus: () => controller.abort(),
      }),
    ).rejects.toBeInstanceOf(WaitingRoomCancelledError)
  })
})
