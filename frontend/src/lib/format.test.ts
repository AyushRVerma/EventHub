import { describe, expect, it } from 'vitest'
import { initials, money } from './format'

describe('display formatting', () => {
  it('formats Indian rupee values and user initials', () => {
    expect(money(2499)).toContain('2,499')
    expect(initials('Asha Mehta')).toBe('AM')
  })
})
