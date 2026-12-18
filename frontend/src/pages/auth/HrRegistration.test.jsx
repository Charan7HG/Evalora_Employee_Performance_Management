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

function renderVerify(path = '/hr/register/verify') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/hr/register/verify" element={<HrVerifyEmailPage />} />
        <Route path="/login" element={<p>Sign in page</p>} />
      </Routes>
    </MemoryRouter>,
  )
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

  it('validates the form before calling the backend', async () => {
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

    await user.clear(screen.getByLabelText('Password'))
    await user.type(screen.getByLabelText('Password'), 'Valid@2026!')
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByText('Password and confirmation do not match.')).toBeTruthy()

    expect(registerHr).not.toHaveBeenCalled()
  })

  it('submits a trimmed registration and confirms the email verification step', async () => {
    const user = userEvent.setup()
    registerHr.mockResolvedValue({
      message: 'Registration received. Check your work email for a verification link.',
    })
    resendHrVerification.mockResolvedValue({
      message: 'A new verification link has been sent.',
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
      'Registration received. Check your work email for a verification link.',
    )
    expect(screen.getByText(/must still approve your request/i)).toBeTruthy()

    await user.click(screen.getByRole('button', { name: 'Resend verification email' }))
    await waitFor(() => expect(resendHrVerification).toHaveBeenCalledWith('priya@example.test'))
    expect(await screen.findByText('A new verification link has been sent.')).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Back to sign in' }).getAttribute('href')).toBe('/login')
  })

  it('shows backend errors on registration and resend failures', async () => {
    const user = userEvent.setup()
    registerHr.mockRejectedValue({
      response: {
        status: 409,
        data: { message: 'An account or pending request already exists for this work email.' },
      },
    })
    renderRegister()

    await fillValidRegistration(user)
    await user.click(screen.getByRole('button', { name: 'Create HR access request' }))
    expect(await screen.findByRole('alert')).toHaveProperty(
      'textContent',
      'An account or pending request already exists for this work email.',
    )

    registerHr.mockResolvedValue({ message: 'Registration received.' })
    resendHrVerification.mockRejectedValue({
      response: { status: 400, data: { message: 'Please wait before requesting another email.' } },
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

  it('verifies the token on mount and shows the pending-approval confirmation', async () => {
    verifyHrEmail.mockResolvedValue({
      message: 'Email verified. Your registration is now pending approval.',
    })
    renderVerify('/hr/register/verify?token=verify-token-value')

    expect(await screen.findByRole('heading', { name: 'Email verified' })).toBeTruthy()
    expect(verifyHrEmail).toHaveBeenCalledWith('verify-token-value')
    expect(screen.getByRole('status').textContent).toContain(
      'Email verified. Your registration is now pending approval.',
    )
    expect(screen.getByRole('link', { name: 'Go to sign in' }).getAttribute('href')).toBe('/login')
  })

  it('shows the verification progress state while the request is pending', () => {
    verifyHrEmail.mockReturnValue(new Promise(() => {}))
    renderVerify('/hr/register/verify?token=slow-token')

    expect(screen.getByRole('heading', { name: 'Verifying your email' })).toBeTruthy()
    expect(screen.getByRole('status').textContent).toContain('Please wait')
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
      message: 'If a pending registration exists, a new link has been sent.',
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
      'If a pending registration exists, a new link has been sent.',
    )).toBeTruthy()
    expect(screen.getByRole('link', { name: 'Start a new registration' }).getAttribute('href'))
      .toBe('/hr/register')
  })

  it('shows resend errors', async () => {
    const user = userEvent.setup()
    resendHrVerification.mockRejectedValue({
      response: { status: 400, data: { message: 'Too many resend attempts.' } },
    })
    renderVerify('/hr/register/verify')

    await user.type(await screen.findByLabelText('Work email'), 'priya@example.test')
    await user.click(screen.getByRole('button', { name: 'Send new link' }))
    expect(await screen.findByText('Too many resend attempts.')).toBeTruthy()
  })
})
