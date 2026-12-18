import { StrictMode } from 'react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import {
  registerHr,
  resendHrVerification,
  verifyHrEmail,
} from '../../api/hrRegistrationApi.js'
import HrRegisterPage from './HrRegisterPage.jsx'
import HrVerifyEmailPage from './HrVerifyEmailPage.jsx'

vi.mock('../../api/hrRegistrationApi.js', () => ({
  registerHr: vi.fn(),
  verifyHrEmail: vi.fn(),
  resendHrVerification: vi.fn(),
}))

function renderRegister() {
  return render(
    <MemoryRouter initialEntries={['/hr/register']}>
      <Routes>
        <Route path="/hr/register" element={<HrRegisterPage />} />
        <Route path="/login" element={<p>Sign in page</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

function renderVerify(path = '/hr/register/verify', { strict = false } = {}) {
  const tree = (
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/hr/register/verify" element={<HrVerifyEmailPage />} />
        <Route path="/login" element={<p>Sign in page</p>} />
      </Routes>
    </MemoryRouter>
  )
  return render(strict ? <StrictMode>{tree}</StrictMode> : tree)
}

async function fillValidRegistration(user) {
  await user.type(screen.getByLabelText('Full name'), '  Priya Sharma  ')
  await user.type(screen.getByLabelText('Work email'), '  priya@example.test  ')
  await user.type(screen.getByLabelText('Organization name'), '  Acme Corp  ')
  await user.type(screen.getByLabelText('Password'), 'Valid@2026!')
  await user.type(screen.getByLabelText('Confirm password'), 'Valid@2026!')
}

describe('HR self-service registration page', () => {
  afterEach(() => {
    vi.resetAllMocks()
  })

  it('validates the form including 72-byte password limit before calling the backend', async () => {
    const user = userEvent.setup()
    renderRegister()

    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText('Enter your full name.')).toBeTruthy()

    await user.type(screen.getByLabelText('Full name'), 'Priya Sharma')
    await user.type(screen.getByLabelText('Work email'), 'not-an-email')
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText('Enter a valid work email address.')).toBeTruthy()

    await user.clear(screen.getByLabelText('Work email'))
    await user.type(screen.getByLabelText('Work email'), 'priya@example.test')
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText('Enter your organization name.')).toBeTruthy()

    await user.type(screen.getByLabelText('Organization name'), 'Acme Corp')
    await user.type(screen.getByLabelText('Password'), 'weak')
    await user.type(screen.getByLabelText('Confirm password'), 'weak')
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText(
      'Password must be at least 8 characters long and contain a letter, a number and a special character.',
    )).toBeTruthy()

    const multibyte74 = `${'é'.repeat(36)}1!`
    await user.clear(screen.getByLabelText('Password'))
    await user.clear(screen.getByLabelText('Confirm password'))
    await user.type(screen.getByLabelText('Password'), multibyte74)
    await user.type(screen.getByLabelText('Confirm password'), multibyte74)
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText('Password must be at most 72 UTF-8 bytes long.')).toBeTruthy()

    await user.clear(screen.getByLabelText('Password'))
    await user.type(screen.getByLabelText('Password'), 'Valid@2026!')
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText('Password and confirmation do not match.')).toBeTruthy()

    expect(registerHr).not.toHaveBeenCalled()
  })

  it('submits a trimmed registration and confirms the email verification step', async () => {
    const user = userEvent.setup()
    registerHr.mockResolvedValue({
      message: 'If eligible, your registration request has been received.',
    })
    resendHrVerification.mockResolvedValue({
      message: 'If a pending registration exists, verification instructions have been queued.',
    })
    renderRegister()

    await fillValidRegistration(user)
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))

    expect(await screen.findByRole('heading', { name: 'Check your work email' })).toBeTruthy()
    expect(registerHr).toHaveBeenCalledWith({
      fullName: 'Priya Sharma',
      workEmail: 'priya@example.test',
      organizationName: 'Acme Corp',
      password: 'Valid@2026!',
      confirmPassword: 'Valid@2026!',
    })
    expect(screen.getByRole('status').textContent).toContain(
      'If eligible, your registration request has been received.',
    )
    expect(screen.getByText(/must still approve your request/i)).toBeTruthy()

    await user.click(screen.getByRole('button', { name: 'Resend verification email' }))
    await waitFor(() => expect(resendHrVerification).toHaveBeenCalledWith('priya@example.test'))
    expect(await screen.findByText(
      'If a pending registration exists, verification instructions have been queued.',
    )).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Back to sign in' }).getAttribute('href')).toBe('/login')
  })

  it('shows backend errors on registration and resend failures', async () => {
    const user = userEvent.setup()
    registerHr.mockRejectedValue({
      response: {
        status: 429,
        data: { message: 'Too many registration attempts. Please try again later.' },
      },
    })
    renderRegister()

    await fillValidRegistration(user)
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByRole('alert')).toHaveProperty(
      'textContent',
      'Too many registration attempts. Please try again later.',
    )

    registerHr.mockResolvedValue({ message: 'Registration received.' })
    resendHrVerification.mockRejectedValue({
      response: { status: 429, data: { message: 'Please wait before requesting another email.' } },
    })
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByRole('heading', { name: 'Check your work email' })).toBeTruthy()

    await user.click(screen.getByRole('button', { name: 'Resend verification email' }))
    expect(await screen.findByRole('alert')).toHaveProperty(
      'textContent',
      'Please wait before requesting another email.',
    )
  })
})

describe('HR email verification page', () => {
  afterEach(() => {
    vi.resetAllMocks()
  })

  it('verifies the token cleanly under React StrictMode with a single API call', async () => {
    verifyHrEmail.mockResolvedValue({
      message: 'Email verified. Your registration is now pending approval.',
    })
    renderVerify('/hr/register/verify?token=strict-mode-token', { strict: true })

    expect(await screen.findByRole('heading', { name: 'Email verified' })).toBeTruthy()
    expect(verifyHrEmail).toHaveBeenCalledTimes(1)
    expect(verifyHrEmail).toHaveBeenCalledWith('strict-mode-token')
    expect(screen.getByRole('status').textContent).toContain(
      'Email verified. Your registration is now pending approval.',
    )
  })

  it('shows the verification progress state while the request is pending', () => {
    verifyHrEmail.mockReturnValue(new Promise(() => {}))
    renderVerify('/hr/register/verify?token=slow-token')

    expect(screen.getByRole('heading', { name: 'Verifying your email' })).toBeTruthy()
    expect(screen.getByRole('status').textContent).toContain('Please wait')
  })

  it('distinguishes network failure from expired token and supports retry', async () => {
    const user = userEvent.setup()
    verifyHrEmail.mockRejectedValueOnce(new Error('Network Error'))
    verifyHrEmail.mockResolvedValueOnce({
      message: 'Email verified after retry.',
    })
    renderVerify('/hr/register/verify?token=retry-token')

    expect(await screen.findByRole('heading', { name: 'Unable to verify right now' })).toBeTruthy()
    expect(screen.getByRole('alert').textContent).toContain('Your link has not been used')

    await user.click(screen.getByRole('button', { name: 'Try again' }))
    expect(await screen.findByRole('heading', { name: 'Email verified' })).toBeTruthy()
    expect(verifyHrEmail).toHaveBeenCalledTimes(2)
  })

  it('distinguishes server 5xx failures from expired tokens', async () => {
    verifyHrEmail.mockRejectedValueOnce({
      response: { status: 503, data: { message: 'Service unavailable' } },
    })
    renderVerify('/hr/register/verify?token=server-down-token')

    expect(await screen.findByRole('heading', { name: 'Unable to verify right now' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeTruthy()
  })

  it('distinguishes 429 rate-limit responses', async () => {
    verifyHrEmail.mockRejectedValueOnce({
      response: { status: 429, data: { message: 'Too many requests.' } },
    })
    renderVerify('/hr/register/verify?token=rate-token')

    expect(await screen.findByRole('heading', { name: 'Too many attempts' })).toBeTruthy()
    expect(screen.getByRole('alert').textContent).toContain('Too many requests.')
  })

  it('reports a missing token without calling the backend', async () => {
    renderVerify('/hr/register/verify')

    expect(await screen.findByRole('heading', {
      name: 'Verification link invalid or expired',
    })).toBeTruthy()
    expect(screen.getByRole('alert').textContent).toContain(
      'This verification link is invalid or has expired.',
    )
    expect(verifyHrEmail).not.toHaveBeenCalled()
  })

  it('shows the backend error and lets the user request a new verification email', async () => {
    const user = userEvent.setup()
    verifyHrEmail.mockRejectedValue({
      response: {
        status: 400,
        data: { message: 'This verification link has expired.' },
      },
    })
    resendHrVerification.mockResolvedValue({
      message: 'If a pending registration exists, a new link has been queued.',
    })
    renderVerify('/hr/register/verify?token=expired-token')

    expect(await screen.findByText('This verification link has expired.')).toBeTruthy()

    await user.click(screen.getByRole('button', { name: 'Send new link' }))
    expect(await screen.findByText('Enter your work email address.')).toBeTruthy()
    expect(resendHrVerification).not.toHaveBeenCalled()

    await user.type(screen.getByLabelText('Work email'), 'priya@example.test')
    await user.click(screen.getByRole('button', { name: 'Send new link' }))
    await waitFor(() => expect(resendHrVerification).toHaveBeenCalledWith('priya@example.test'))
    expect(await screen.findByText(
      'If a pending registration exists, a new link has been queued.',
    )).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Start a new registration' }).getAttribute('href'))
      .toBe('/hr/register')
  })
})
