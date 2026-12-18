import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { getApiErrorMessage } from '../../api/axiosInstance.js'
import { resendHrVerification, verifyHrEmail } from '../../api/hrRegistrationApi.js'
import Icon from '../../components/Icon.jsx'

function classifyVerifyError(error) {
  const status = error?.response?.status
  if (!error?.response) {
    return 'temporary'
  }
  if (status === 429) {
    return 'rate_limited'
  }
  if (status >= 500) {
    return 'temporary'
  }
  return 'expired'
}

export default function HrVerifyEmailPage() {
  const [searchParams] = useSearchParams()
  const token = searchParams.get('token')
  const inFlightRef = useRef(new Map())
  const [attempt, setAttempt] = useState(0)
  const [status, setStatus] = useState(token ? 'verifying' : 'expired')
  const [message, setMessage] = useState(
    token ? '' : 'This verification link is invalid or has expired.',
  )
  const [workEmail, setWorkEmail] = useState('')
  const [resendState, setResendState] = useState({ busy: false, message: '', error: '' })

  useEffect(() => {
    if (!token) {
      return undefined
    }
    let active = true
    const key = `${token}:${attempt}`
    let promise = inFlightRef.current.get(key)
    if (!promise) {
      promise = verifyHrEmail(token)
      inFlightRef.current.set(key, promise)
    }

    promise
      .then((result) => {
        if (!active) {
          return
        }
        setMessage(
          result?.message
            || 'Email verified. Your registration is now pending approval by an Evalora HR administrator.',
        )
        setStatus('success')
      })
      .catch((error) => {
        if (!active) {
          return
        }
        const kind = classifyVerifyError(error)
        if (kind === 'temporary') {
          setMessage(
            'We could not reach the server to verify your email right now. Your link has not been used—please try again.',
          )
        } else if (kind === 'rate_limited') {
          setMessage(
            error?.response?.data?.message
              || 'Too many requests. Please wait a moment and try again.',
          )
        } else {
          setMessage(error?.response?.data?.message || getApiErrorMessage(error))
        }
        setStatus(kind)
      })

    return () => {
      active = false
    }
  }, [token, attempt])

  function handleRetry() {
    setStatus('verifying')
    setMessage('')
    setAttempt((current) => current + 1)
  }

  async function handleResend(event) {
    event.preventDefault()
    if (resendState.busy) {
      return
    }
    if (!workEmail.trim()) {
      setResendState({ busy: false, message: '', error: 'Enter your work email address.' })
      return
    }
    setResendState({ busy: true, message: '', error: '' })
    try {
      const result = await resendHrVerification(workEmail.trim())
      setResendState({
        busy: false,
        error: '',
        message: result?.message
          || 'If a pending registration exists for that email, verification instructions have been queued.',
      })
    } catch (error) {
      setResendState({ busy: false, message: '', error: getApiErrorMessage(error) })
    }
  }

  if (status === 'verifying') {
    return (
      <main className="auth-page">
        <section className="auth-card" aria-labelledby="hr-verify-title">
          <div className="auth-brand">
            <div className="brand-mark" aria-hidden="true">E</div>
            <span className="auth-brand-name">Evalora</span>
          </div>
          <p className="eyebrow">HR ACCESS</p>
          <h1 id="hr-verify-title">Verifying your email</h1>
          <p className="intro" role="status">Please wait while we verify your email address...</p>
          <div className="auth-progress" aria-hidden="true"><span /></div>
        </section>
      </main>
    )
  }

  if (status === 'success') {
    return (
      <main className="auth-page">
        <section className="auth-card" aria-labelledby="hr-verify-title">
          <div className="auth-brand">
            <div className="brand-mark" aria-hidden="true">E</div>
            <span className="auth-brand-name">Evalora</span>
          </div>
          <div className="auth-status-icon auth-status-success" aria-hidden="true">
            <Icon name="checkCircle" size={26} />
          </div>
          <p className="eyebrow">HR ACCESS</p>
          <h1 id="hr-verify-title">Email verified</h1>
          <p className="intro" role="status">{message}</p>
          <div className="auth-notice">
            <Icon name="shield" size={18} />
            <p>
              No account has been created yet. You will receive an email once an existing HR
              administrator approves your request; after that you can sign in with the
              password you chose during registration.
            </p>
          </div>
          <Link className="primary-link button-full" to="/login">Go to sign in</Link>
        </section>
      </main>
    )
  }

  if (status === 'temporary' || status === 'rate_limited') {
    return (
      <main className="auth-page">
        <section className="auth-card" aria-labelledby="hr-verify-title">
          <div className="auth-brand">
            <div className="brand-mark" aria-hidden="true">E</div>
            <span className="auth-brand-name">Evalora</span>
          </div>
          <div className="auth-status-icon auth-status-error" aria-hidden="true">
            <Icon name="alert" size={24} />
          </div>
          <p className="eyebrow">HR ACCESS</p>
          <h1 id="hr-verify-title">
            {status === 'rate_limited' ? 'Too many attempts' : 'Unable to verify right now'}
          </h1>
          <p className="intro" role="alert">{message}</p>
          <button
            className="primary-button button-full"
            type="button"
            onClick={handleRetry}
          >
            Try again
          </button>
          <p className="auth-links">
            <Link to="/login">Back to sign in</Link>
          </p>
        </section>
      </main>
    )
  }

  return (
    <main className="auth-page">
      <section className="auth-card" aria-labelledby="hr-verify-title">
        <div className="brand-mark" aria-hidden="true">E</div>
        <div className="auth-status-icon auth-status-error" aria-hidden="true">
          <Icon name="alert" size={24} />
        </div>
        <p className="eyebrow">HR ACCESS</p>
        <h1 id="hr-verify-title">Verification link invalid or expired</h1>
        <p className="intro" role="alert">{message}</p>

        <form className="resend-form" onSubmit={handleResend} noValidate>
          <label htmlFor="resendWorkEmail">Work email</label>
          <div className="input-action-row">
            <input
              id="resendWorkEmail"
              name="workEmail"
              type="email"
              inputMode="email"
              autoComplete="email"
              value={workEmail}
              onChange={(event) => setWorkEmail(event.target.value)}
              placeholder="name@company.com"
              maxLength={255}
            />
            <button className="primary-button" type="submit" disabled={resendState.busy}>
              {resendState.busy ? 'Sending...' : 'Send new link'}
            </button>
          </div>
        </form>

        {resendState.message && (
          <div className="form-message form-message-success" role="status">
            {resendState.message}
          </div>
        )}
        {resendState.error && (
          <div className="form-message" role="alert">{resendState.error}</div>
        )}

        <p className="auth-links">
          <Link to="/login">Back to sign in</Link>
          {' '}·{' '}
          <Link to="/hr/register">Start a new registration</Link>
        </p>
      </section>
    </main>
  )
}
