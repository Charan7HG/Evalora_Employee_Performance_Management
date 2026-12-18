import { describe, expect, it } from 'vitest'
import {
  getPasswordPolicyError,
  isPasswordValid,
  PASSWORD_MAX_LENGTH_MESSAGE,
  PASSWORD_POLICY_MESSAGE,
  utf8ByteLength,
} from './passwordPolicy.js'

describe('passwordPolicy', () => {
  it('accepts valid passwords up to 72 UTF-8 bytes', () => {
    expect(isPasswordValid('Valid@2026!')).toBe(true)
    const exact72 = `${'a'.repeat(70)}1!`
    expect(utf8ByteLength(exact72)).toBe(72)
    expect(isPasswordValid(exact72)).toBe(true)
  })

  it('rejects passwords exceeding 72 UTF-8 bytes including multibyte characters', () => {
    const ascii73 = `${'a'.repeat(71)}1!`
    expect(getPasswordPolicyError(ascii73)).toBe(PASSWORD_MAX_LENGTH_MESSAGE)

    const multibyte74 = `${'é'.repeat(36)}1!`
    expect(multibyte74.length).toBe(38)
    expect(utf8ByteLength(multibyte74)).toBe(74)
    expect(getPasswordPolicyError(multibyte74)).toBe(PASSWORD_MAX_LENGTH_MESSAGE)
  })

  it('rejects weak passwords with the policy message', () => {
    expect(getPasswordPolicyError('weak')).toBe(PASSWORD_POLICY_MESSAGE)
  })
})
