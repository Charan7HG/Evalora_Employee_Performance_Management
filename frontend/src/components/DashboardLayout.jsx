import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, useLocation } from 'react-router-dom'
import { useAuth } from '../context/useAuth.js'
import { dashboardPathForRole } from '../utils/roles.js'
import Icon from './Icon.jsx'

const ROLE_LABELS = {
  ADMIN: 'Global admin',
  HR: 'HR workspace',
  MANAGER: 'Manager workspace',
  EMPLOYEE: 'Employee workspace',
}

function getIsMobileViewport() {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return false
  }
  return window.matchMedia('(max-width: 960px)').matches
}

export default function DashboardLayout({ children }) {
  const { user, signOut } = useAuth()
  const location = useLocation()
  const [navOpenForPath, setNavOpenForPath] = useState(null)
  const [isMobile, setIsMobile] = useState(getIsMobileViewport)
  const toggleButtonRef = useRef(null)
  const closeButtonRef = useRef(null)
  const wasOpenRef = useRef(false)
  const isNavOpen = navOpenForPath === location.pathname
  const dashboardPath = dashboardPathForRole(user.role)

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
      return undefined
    }
    const query = window.matchMedia('(max-width: 960px)')
    const handleChange = (event) => setIsMobile(event.matches)
    if (typeof query.addEventListener === 'function') {
      query.addEventListener('change', handleChange)
      return () => query.removeEventListener('change', handleChange)
    }
    query.addListener(handleChange)
    return () => query.removeListener(handleChange)
  }, [])

  useEffect(() => {
    if (isNavOpen) {
      wasOpenRef.current = true
      closeButtonRef.current?.focus()
      return undefined
    }
    if (wasOpenRef.current) {
      wasOpenRef.current = false
      toggleButtonRef.current?.focus()
    }
    return undefined
  }, [isNavOpen])

  const isAdmin = user.role === 'ADMIN'
  const navigation = [
    {
      label: isAdmin ? 'Access requests' : 'Dashboard',
      path: dashboardPath,
      icon: isAdmin ? 'inbox' : 'dashboard',
    },
    ...(isAdmin ? [{ label: 'HR accounts', path: '/admin/accounts', icon: 'users' }] : []),
    ...(user.role === 'HR'
      ? [
          { label: 'Employees', path: '/hr/employees', icon: 'users' },
          { label: 'Managers', path: '/hr/managers', icon: 'userCheck' },
          { label: 'KPIs', path: '/hr/kpis', icon: 'target' },
          { label: 'Performance Cycles', path: '/hr/cycles', icon: 'calendar' },
          { label: 'HR Assessments', path: '/hr/assessments', icon: 'clipboard' },
          { label: 'Results awaiting publication', path: '/hr/results', icon: 'inbox' },
          { label: 'Results by cycle', path: '/hr/results/browse', icon: 'chart' },
        ]
      : user.role === 'EMPLOYEE'
        ? [
            { label: 'Self-assessments', path: '/employee/self-assessments', icon: 'clipboardCheck' },
            { label: 'Results', path: '/employee/results', icon: 'award' },
          ]
        : user.role === 'MANAGER'
          ? [
              { label: 'My team', path: '/manager/direct-reports', icon: 'users' },
              { label: 'Assessments', path: '/manager/assessments', icon: 'clipboard' },
              { label: 'Results', path: '/manager/results', icon: 'award' },
            ]
          : []),
    { label: 'Change password', path: '/change-password', icon: 'lock' },
  ]

  useEffect(() => {
    if (!isNavOpen) {
      return undefined
    }
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        event.preventDefault()
        setNavOpenForPath(null)
      }
    }
    document.addEventListener('keydown', handleKeyDown)
    return () => document.removeEventListener('keydown', handleKeyDown)
  }, [isNavOpen])

  const initial = (user.fullName || user.email || 'E').trim().charAt(0).toUpperCase() || 'E'
  const companyName = typeof user.companyName === 'string' ? user.companyName.trim() : ''
  const sidebarHidden = isMobile && !isNavOpen

  return (
    <div className={`dashboard-shell${isNavOpen ? ' nav-open' : ''}`}>
      <aside
        className="dashboard-sidebar"
        id="dashboard-sidebar"
        aria-hidden={sidebarHidden ? true : undefined}
        inert={sidebarHidden ? true : undefined}
      >
        <div className="sidebar-brand-row">
          <Link className="wordmark" to={dashboardPath} aria-label="Evalora home" onClick={() => setNavOpenForPath(null)}>
            <span className="evalora-logo" role="img" aria-label="Evalora" />
          </Link>
          <button
            ref={closeButtonRef}
            className="icon-button sidebar-close-button"
            type="button"
            aria-label="Close navigation"
            onClick={() => setNavOpenForPath(null)}
          >
            <Icon name="close" size={18} />
          </button>
        </div>
        <p className="sidebar-section-label">{ROLE_LABELS[user.role] || 'Workspace'}</p>
        <nav aria-label="Main navigation">
          {navigation.map(({ label, path, icon }) => (
            <NavLink
              className={({ isActive }) => `dashboard-nav-link${isActive ? ' dashboard-nav-link-active' : ''}`}
              onClick={() => setNavOpenForPath(null)}
              key={path}
              to={path}
              end={path === dashboardPath || path === '/hr/results'}
            >
              <Icon name={icon} size={18} className="dashboard-nav-icon" />
              <span>{label}</span>
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer">
          <div className="sidebar-user">
            <span className="user-avatar" aria-hidden="true">{initial}</span>
            <div className="sidebar-user-meta">
              {user.fullName && <span className="sidebar-user-name">{user.fullName}</span>}
              {companyName && <span className="sidebar-user-company">{companyName}</span>}
              <span className="sidebar-user-role">{user.role}</span>
            </div>
          </div>
        </div>
      </aside>
      {isNavOpen && (
        <div
          className="sidebar-overlay"
          aria-hidden="true"
          onClick={() => setNavOpenForPath(null)}
        />
      )}
      <div className="dashboard-main" inert={isMobile && isNavOpen ? true : undefined}>
        <header className="dashboard-header">
          <div className="header-left">
            <button
              ref={toggleButtonRef}
              className="icon-button nav-toggle-button"
              type="button"
              aria-label="Open navigation"
              aria-controls="dashboard-sidebar"
              aria-expanded={isNavOpen}
              onClick={() => setNavOpenForPath(location.pathname)}
            >
              <Icon name="menu" size={20} />
            </button>
            <span className="evalora-logo mobile-logo" aria-hidden="true" />
            <span className="header-role-label">{ROLE_LABELS[user.role] || 'Workspace'}</span>
          </div>
          <div className="account-summary">
            <span className="account-email">{user.email}</span>
            <span className="role-badge">{user.role}</span>
          </div>
          <button
            className="secondary-button logout-button"
            type="button"
            aria-label="Sign out"
            onClick={signOut}
          >
            <Icon name="logout" size={16} />
            <span>Sign out</span>
          </button>
        </header>
        <main className="dashboard-content">{children}</main>
      </div>
    </div>
  )
}
