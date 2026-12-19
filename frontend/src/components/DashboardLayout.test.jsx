import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import DashboardLayout from './DashboardLayout.jsx'
import { useAuth } from '../context/useAuth.js'

vi.mock('../context/useAuth.js', () => ({
  useAuth: vi.fn(),
}))

function mockUser(overrides = {}) {
  useAuth.mockReturnValue({
    user: { id: 1, email: 'hr@example.test', role: 'HR', fullName: 'Hana Reed', ...overrides },
    signOut: vi.fn(),
  })
}

function mockMatchMedia(matches) {
  window.matchMedia = vi.fn().mockImplementation((query) => ({
    matches,
    media: query,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    addListener: vi.fn(),
    removeListener: vi.fn(),
  }))
}

describe('DashboardLayout mobile sidebar accessibility', () => {
  beforeEach(() => {
    mockMatchMedia(false)
    mockUser()
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('hides closed mobile sidebar from focus and restores focus on Escape', async () => {
    mockMatchMedia(true)
    const user = userEvent.setup()

    render(
      <MemoryRouter initialEntries={['/hr/dashboard']}>
        <DashboardLayout><p>Content</p></DashboardLayout>
      </MemoryRouter>,
    )

    const sidebar = document.getElementById('dashboard-sidebar')
    const openBtn = screen.getByRole('button', { name: 'Open navigation' })

    expect(screen.getByRole('button', { name: 'Sign out' }).getAttribute('aria-label')).toBe('Sign out')
    expect(sidebar.getAttribute('aria-hidden')).toBe('true')
    expect(sidebar.hasAttribute('inert')).toBe(true)
    expect(openBtn.getAttribute('aria-expanded')).toBe('false')

    await user.click(openBtn)
    expect(sidebar.getAttribute('aria-hidden')).toBeNull()
    expect(sidebar.hasAttribute('inert')).toBe(false)
    expect(openBtn.getAttribute('aria-expanded')).toBe('true')
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Close navigation' }))

    await user.keyboard('{Escape}')
    expect(sidebar.getAttribute('aria-hidden')).toBe('true')
    expect(openBtn.getAttribute('aria-expanded')).toBe('false')
    expect(document.activeElement).toBe(openBtn)
  })

  it('labels the global admin landing page as access requests', () => {
    mockUser({ role: 'ADMIN', email: 'admin@example.test', fullName: 'Ada Admin' })

    render(
      <MemoryRouter initialEntries={['/admin/dashboard']}>
        <DashboardLayout><p>Content</p></DashboardLayout>
      </MemoryRouter>,
    )

    expect(screen.getByRole('link', { name: 'Evalora home' }).getAttribute('href'))
      .toBe('/admin/dashboard')
    expect(screen.getByRole('link', { name: 'Access requests' }).getAttribute('href'))
      .toBe('/admin/dashboard')
    expect(screen.getByRole('link', { name: 'HR accounts' }).getAttribute('href'))
      .toBe('/admin/accounts')
    expect(screen.queryByRole('link', { name: 'Dashboard' })).toBeNull()
  })
})
