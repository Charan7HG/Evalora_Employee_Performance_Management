import { useState } from 'react'

export default function PasswordField({
  id,
  name,
  label,
  value,
  onChange,
  autoComplete,
  required = false,
  disabled = false,
  placeholder,
  hint,
  error,
  className = '',
  inputClassName = '',
}) {
  const [visible, setVisible] = useState(false)
  const toggle = () => setVisible((v) => !v)

  const hintId = hint ? `${id}-hint` : undefined
  const errorId = error ? `${id}-error` : undefined
  const describedBy = [hintId, errorId].filter(Boolean).join(' ') || undefined

  return (
    <div className={`password-field ${className}`.trim()}>
      {label && <label className="password-label" htmlFor={id}>{label}</label>}
      <div className="password-input-wrapper">
        <input
          id={id}
          placeholder={placeholder}
          name={name}
          type={visible ? 'text' : 'password'}
          autoComplete={autoComplete}
          value={value}
          onChange={onChange}
          required={required}
          disabled={disabled}
          className={`password-input ${inputClassName}`.trim()}
          aria-describedby={describedBy}
        />
        <button
          type="button"
          className="password-toggle"
          onClick={toggle}
          aria-label={visible ? 'Hide password' : 'Show password'}
          title={visible ? 'Hide password' : 'Show password'}
        >
          <svg aria-hidden="true" width="20" height="20" viewBox="0 0 24 24" stroke="currentColor" fill="none" strokeWidth="1.7">
            <path d="M2 12Q12 -3 22 12Q12 27 2 12Z" />
            <circle cx="12" cy="12" r="3" />
            {visible && <path d="M3 3L21 21" />}
          </svg>
        </button>
      </div>
      {hint && <span id={hintId} className="field-hint">{hint}</span>}
      {error && <span id={errorId} className="field-error" role="alert">{error}</span>}
    </div>
  )
}
