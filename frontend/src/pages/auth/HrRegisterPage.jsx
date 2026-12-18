import { useState } from 'react'
import { Link } from 'react-router-dom'
import { getApiErrorMessage } from '../../api/axiosInstance.js'
import { registerHr, resendHrVerification } from '../../api/hrRegistrationApi.js'
import Icon from '../../components/Icon.jsx'
import PasswordField from '../../components/PasswordField.jsx'

const PASSWORD_POLICY_MESSAGE =
  'Password must be at least 8 characters long and contain a letter, a number and a special character.'

function isValidEmail(email) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
}

function passwordIsValid(password) {
  return /^(?=.*[A-Za-z])(?=.*\d)(?=.*[^A-Za-z0-9\s]).{8,}$/.test(password)
}

export default function HrRegisterPage() {
  const [form, setForm] = useState({
    fullName: '',
    workEmail: '',
    organizationName: '',
    password: '',
    confirmPassword: '',
  })
  const [errorMessage, setErrorMessage] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [submitted, setSubmitted] = useState(false)
  const [successMessage, setSuccessMessage] = useState('')
  const [resendState, setResendState] = useState({ busy: false, message: '', error: '' })

  function updateField(event) {
    const { name, value } = event.target
    setForm((current) => ({ ...current, [name]: value }))
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setErrorMessage('')

    if (!form.fullName.trim()) {
      setErrorMessage('Enter your full name.')
      return
    }
    if (!isValidEmail(form.workEmail.trim())) {
      setErrorMessage('Enter a valid work email address.')
      return
    }
    if (!form.organizationName.trim()) {
      setErrorMessage('Enter your organization name.')
      return
    }
    if (!passwordIsValid(form.password)) {
      setErrorMessage(PASSWORD_POLICY_MESSAGE)
      return
    }
    if (form.password !== form.confirmPassword) {
      setErrorMessage('Password and confirmation do not match.')
      return
    }

    setIsSubmitting(true)
    try {
      const result = await registerHr({
        fullName: form.fullName.trim(),
        workEmail: form.workEmail.trim(),
        organizationName: form.organizationName.trim(),
        password: form.password,
        confirmPassword: form.confirmPassword,
      })
      setSuccessMessage(
        result?.message
          || 'Registration received. Check your work email for a verification link.',
      )
      setSubmitted(true)
    } catch (error) {
      setErrorMessage(getApiErrorMessage(error))
    } finally {
      setIsSubmitting(false)
    }
  }

  async function handleResend() {
    if (!form.workEmail.trim() || resendState.busy) {
      return
    }
    setResendState({ busy: true, message: '', error: '' })
    try {
      const result = await resendHrVerification(form.workEmail.trim())
      setResendState({
        busy: false,
        message: result?.message
          || 'If a pending registration exists for that email, a new verification link has been sent.',
        error: '',
      })
    } catch (error) {
      setResendState({ busy: false, message: '', error: getApiErrorMessage(error) })
    }
  }

  if (submitted) {
    return (
      <main className="auth-page">
        <section className="auth-card auth-card-wide" aria-labelledby="hr-register-title">
          <div className="auth-brand">
            <div className="brand-mark" aria-hidden="true">E</div>
            <span className="auth-brand-name">Evalora</span>
          </div>
          <div className="auth-status-icon auth-status-success" aria-hidden="true">
            <Icon name="mail" size={24} />
          </div>
          <p className="eyebrow">HR ACCESS</p>
          <h1 id="hr-register-title">Check your work email</h1>
          <p className="intro" role="status">{successMessage}</p>
          <div className="auth-notice">
            <Icon name="shield" size={18} />
            <p>
              Verifying your email is the first step. An existing Evalora HR administrator
              must still approve your request before your HR account is created.
            </p>
          </div>

          {resendState.message && (
            <div className="form-message form-message-success" role="status">
              {resendState.message}
            </div>
          )}
          {resendState.error && (
            <div className="form-message" role="alert">{resendState.error}</div>
          )}

          <div className="management-actions">
            <button
              className="secondary-button"
              type="button"
              onClick={handleResend}
              disabled={resendState.busy}
            >
              {resendState.busy ? 'Sending...' : 'Resend verification email'}
            </button>
            <Link className="primary-link" to="/login">Back to sign in</Link>
          </div>
        </section>
      </main>
    )
  }

  return (
    <main className="auth-page">
      <section className="auth-card auth-card-wide" aria-labelledby="hr-register-title">
        <div className="auth-brand">
          <div className="brand-mark" aria-hidden="true">E</div>
          <span className="auth-brand-name">Evalora</span>
        </div>
        <p className="eyebrow">HR ACCESS</p>
        <h1 id="hr-register-title">Register as HR</h1>
        <p className="intro">
          Request HR access for your organization. We will email you a verification link,
          then an existing HR administrator will review your request.
        </p>

        {errorMessage && (
          <div className="form-message" role="alert">{errorMessage}</div>
        )}

        <form onSubmit={handleSubmit} noValidate>
          <div className="auth-form-grid">
            <label htmlFor="hrFullName">Full name</label>
            <input
              id="hrFullName"
              name="fullName"
              type="text"
              autoComplete="name"
              value={form.fullName}
              onChange={updateField}
              maxLength={150}
              placeholder="e.g. Priya Sharma"
              required
            />

            <label htmlFor="hrWorkEmail">Work email</label>
            <input
              id="hrWorkEmail"
              name="workEmail"
              type="email"
              inputMode="email"
              autoComplete="email"
              value={form.workEmail}
              onChange={updateField}
              maxLength={255}
              placeholder="name@company.com"
              required
            />

            <label htmlFor="hrOrganizationName">Organization name</label>
            <input
              id="hrOrganizationName"
              name="organizationName"
              type="text"
              autoComplete="organization"
              value={form.organizationName}
              onChange={updateField}
              maxLength={150}
              placeholder="Your company or team"
              required
            />

            <PasswordField
              id="hrPassword"
              name="password"
              label="Password"
              autoComplete="new-password"
              value={form.password}
              onChange={updateField}
              required
              disabled={isSubmitting}
              hint="At least 8 characters with a letter, number and special character."
            />

            <PasswordField
              id="hrConfirmPassword"
              name="confirmPassword"
              label="Confirm password"
              autoComplete="new-password"
              value={form.confirmPassword}
              onChange={updateField}
              required
              disabled={isSubmitting}
            />
          </div>

          <button className="primary-button button-full" type="submit" disabled={isSubmitting}>
            {isSubmitting ? 'Creating request...' : 'Create HR access request'}
          </button>
        </form>

        <div className="auth-notice auth-notice-compact">
          <Icon name="shield" size={18} />
          <p>
            Registration does not create an account automatically. Access is granted only
            after email verification and explicit approval by an existing HR administrator.
          </p>
        </div>

        <p className="auth-links">
          Already have an account? <Link to="/login">Sign in</Link>
        </p>
      </section>
    </main>
  )
}
