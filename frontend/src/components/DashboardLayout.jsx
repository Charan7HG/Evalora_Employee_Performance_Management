import { useEffect, useState } from 'react'
import { Link, NavLink, useLocation } from 'react-router-dom'
import { useAuth } from '../context/useAuth.js'
import { dashboardPathForRole } from '../utils/roles.js'
import Icon from './Icon.jsx'

const ROLE_LABELS = {
  HR: 'HR workspace',
  MANAGER: 'Manager workspace',
  EMPLOYEE: 'Employee workspace',
}

export default function DashboardLayout({ children }) {
  const { user, signOut } = useAuth()
  const location = useLocation()
  const [navOpenForPath, setNavOpenForPath] = useState(null)
  const isNavOpen = navOpenForPath === location.pathname
  const dashboardPath = dashboardPathForRole(user.role)

  const navigation = [
    { label: 'Dashboard', path: dashboardPath, icon: 'dashboard' },
    ...(user.role === 'HR'
      ? [
          { label: 'HR access requests', path: '/hr/access-requests', icon: 'userPlus' },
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
        setNavOpenForPath(null)
      }
    }
    document.addEventListener('keydown', handleKeyDown)
    return () => document.removeEventListener('keydown', handleKeyDown)
  }, [isNavOpen])

  const initial = (user.fullName || user.email || 'E').trim().charAt(0).toUpperCase() || 'E'

  return (
    <div className={`dashboard-shell${isNavOpen ? ' nav-open' : ''}`}>
      <aside className="dashboard-sidebar" id="dashboard-sidebar">
        <div className="sidebar-brand-row">
          <Link className="wordmark" to={dashboardPath}>
            <span className="wordmark-mark" aria-hidden="true">E</span>
            <span>Evalora</span>
          </Link>
          <button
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
              key={path}
              to={path}
              end={path === dashboardPath}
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
      <div className="dashboard-main">
        <header className="dashboard-header">
          <div className="header-left">
            <button
              className="icon-button nav-toggle-button"
              type="button"
              aria-label="Open navigation"
              aria-controls="dashboard-sidebar"
              aria-expanded={isNavOpen}
              onClick={() => setNavOpenForPath(location.pathname)}
            >
              <Icon name="menu" size={20} />
            </button>
            <span className="header-role-label">{ROLE_LABELS[user.role] || 'Workspace'}</span>
          </div>
          <div className="account-summary">
            <span className="account-email">{user.email}</span>
            <span className="role-badge">{user.role}</span>
          </div>
          <button className="secondary-button logout-button" onClick={signOut} type="button">
            <Icon name="logout" size={16} />
            <span>Sign out</span>
          </button>
        </header>
        <main className="dashboard-content">{children}</main>
      </div>
    </div>
  )
}
