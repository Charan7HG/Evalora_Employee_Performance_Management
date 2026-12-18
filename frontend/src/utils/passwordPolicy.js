export const PASSWORD_POLICY_MESSAGE =
  'Password must be at least 8 characters long and contain a letter, a number and a special character.'

export const PASSWORD_MAX_LENGTH_MESSAGE =
  'Password must be at most 72 UTF-8 bytes long.'

export const MAX_PASSWORD_UTF8_BYTES = 72

const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d)(?=.*[^A-Za-z0-9\s]).{8,}$/

export function utf8ByteLength(value) {
  if (!value) {
    return 0
  }
  return new TextEncoder().encode(value).length
}

export function getPasswordPolicyError(password) {
  if (!password) {
    return PASSWORD_POLICY_MESSAGE
  }
  if (utf8ByteLength(password) > MAX_PASSWORD_UTF8_BYTES) {
    return PASSWORD_MAX_LENGTH_MESSAGE
  }
  if (!PASSWORD_PATTERN.test(password)) {
    return PASSWORD_POLICY_MESSAGE
  }
  return ''
}

export function isPasswordValid(password) {
  return getPasswordPolicyError(password) === ''
}
