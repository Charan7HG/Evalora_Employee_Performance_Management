import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  approveHrRegistration,
  listHrRegistrations,
  rejectHrRegistration,
} from '../../api/hrRegistrationApi.js'
import HrAccessRequestsPage from './HrAccessRequestsPage.jsx'

vi.mock('../../api/hrRegistrationApi.js', () => ({
  listHrRegistrations: vi.fn(),
  approveHrRegistration: vi.fn(),
  rejectHrRegistration: vi.fn(),
}))

function makeRequest(index, overrides = {}) {
  const suffix = String(index).padStart(2, '0')
  return {
    id: index,
    fullName: `Applicant ${suffix}`,
    workEmail: `applicant${suffix}@example.test`,
    organizationName: `Organization ${suffix}`,
    status: 'PENDING_APPROVAL',
    createdAt: '2026-02-01T10:00:00Z',
    emailVerifiedAt: '2026-02-01T09:00:00Z',
    reviewedAt: null,
    rejectionReason: null,
    ...overrides,
  }
}

const pendingRequests = Array.from({ length: 12 }, (_, index) => makeRequest(index + 1))

const mixedRequests = [
  ...pendingRequests,
  makeRequest(13, {
    status: 'PENDING_EMAIL_VERIFICATION',
    emailVerifiedAt: null,
  }),
  makeRequest(14, {
    status: 'APPROVED',
    reviewedAt: '2026-02-02T12:00:00Z',
  }),
  makeRequest(15, {
    fullName: 'Rejected Applicant',
    workEmail: 'rejected@example.test',
    status: 'REJECTED',
    reviewedAt: '2026-02-03T12:00:00Z',
    rejectionReason: 'Not an authorized HR contact',
  }),
]

function renderPage() {
  return render(
    <MemoryRouter>
      <HrAccessRequestsPage />
    </MemoryRouter>,
  )
}

describe('HR access requests page', () => {
  beforeEach(() => {
    vi.resetAllMocks()
  })

  afterEach(() => {
    vi.resetAllMocks()
  })

  it('lists pending requests with pagination, filtering and search', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockResolvedValue(mixedRequests)
    renderPage()

    expect(await screen.findByText('Applicant 01')).toBeTruthy()
    expect(screen.getByRole('table', { name: 'HR access requests' })).toBeTruthy()
    expect(screen.getByRole('button', { name: /Expired/ })).toBeTruthy()
    expect(screen.getByText('Applicant 10')).toBeTruthy()
    expect(screen.queryByText('Applicant 11')).toBeNull()
    expect(screen.getByRole('navigation', { name: 'Pagination' }).textContent)
      .toContain('Showing 1–10 of 12 requests')
    expect(screen.getByText('Page 1 of 2')).toBeTruthy()

    await user.click(screen.getByRole('button', { name: 'Next page' }))
    expect(await screen.findByText('Applicant 11')).toBeTruthy()
    expect(screen.getByText('Applicant 12')).toBeTruthy()
    expect(screen.queryByText('Applicant 01')).toBeNull()
    expect(screen.getByText('Page 2 of 2')).toBeTruthy()

    await user.click(screen.getByRole('button', { name: /All requests/ }))
    expect(await screen.findByText('Applicant 01')).toBeTruthy()
    expect(screen.getByRole('navigation', { name: 'Pagination' }).textContent)
      .toContain('Showing 1–10 of 15 requests')
    expect(screen.getByText('Page 1 of 2')).toBeTruthy()

    await user.click(screen.getByRole('button', { name: /Email pending/ }))
    expect(await screen.findByText('Applicant 13')).toBeTruthy()
    expect(screen.getByText('Awaiting email verification')).toBeTruthy()
    expect(screen.queryByText('Applicant 01')).toBeNull()

    await user.click(screen.getByRole('button', { name: /Rejected/ }))
    expect(await screen.findByText('Rejected Applicant')).toBeTruthy()
    expect(screen.getByText(/Reason: Not an authorized HR contact/)).toBeTruthy()

    await user.click(screen.getByRole('button', { name: /All requests/ }))
    expect(await screen.findByText('Applicant 01')).toBeTruthy()
    await user.type(
      screen.getByRole('searchbox', { name: 'Search requests' }),
      'organization 12',
    )
    expect(await screen.findByText('Applicant 12')).toBeTruthy()
    expect(screen.queryByText('Applicant 01')).toBeNull()
    expect(screen.queryByRole('navigation', { name: 'Pagination' })).toBeNull()

    await user.clear(screen.getByRole('searchbox', { name: 'Search requests' }))
    await user.type(screen.getByRole('searchbox', { name: 'Search requests' }), 'nobody')
    expect(await screen.findByText('No matching HR access requests found.')).toBeTruthy()
  })

  it('shows loading, empty and error states with retry', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockRejectedValueOnce(new Error('network down'))
    listHrRegistrations.mockResolvedValueOnce([])
    renderPage()

    expect((await screen.findByRole('alert')).textContent).toContain(
      'Unable to reach Evalora. Check your connection and whether the backend is running.',
    )
    await user.click(screen.getByRole('button', { name: 'Retry' }))
    expect(await screen.findByText('No HR access requests have been submitted yet.')).toBeTruthy()
    expect(listHrRegistrations).toHaveBeenCalledTimes(2)
  })

  it('approves a request with an optional employee code and refreshes the list', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockResolvedValue(mixedRequests)
    approveHrRegistration.mockResolvedValue({ id: 1 })
    renderPage()

    const row = (await screen.findByText('Applicant 01')).closest('tr')
    await user.click(within(row).getByRole('button', { name: 'Approve' }))

    const dialog = await screen.findByRole('dialog', { name: 'Approve HR access request' })
    expect(within(dialog).getByText(/Applicant 01 \(applicant01@example.test\)/)).toBeTruthy()

    await user.type(within(dialog).getByLabelText('Employee code (optional)'), ' HR-9001 ')
    await user.click(within(dialog).getByRole('button', { name: 'Approve request' }))

    await waitFor(() => expect(approveHrRegistration).toHaveBeenCalledWith(1, ' HR-9001 '))
    expect(await screen.findByRole('status')).toHaveProperty(
      'textContent',
      'HR access approved for Applicant 01. They can now sign in.',
    )
    expect(screen.queryByRole('dialog')).toBeNull()
    await waitFor(() => expect(listHrRegistrations).toHaveBeenCalledTimes(2))
  })

  it('submits an approval without an employee code when left blank', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockResolvedValue(mixedRequests)
    approveHrRegistration.mockResolvedValue({ id: 2 })
    renderPage()

    const row = (await screen.findByText('Applicant 02')).closest('tr')
    await user.click(within(row).getByRole('button', { name: 'Approve' }))
    const dialog = await screen.findByRole('dialog', { name: 'Approve HR access request' })
    await user.click(within(dialog).getByRole('button', { name: 'Approve request' }))

    await waitFor(() => expect(approveHrRegistration).toHaveBeenCalledWith(2, ''))
  })

  it('keeps the approval dialog open and shows backend errors', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockResolvedValue(mixedRequests)
    approveHrRegistration.mockRejectedValue({
      response: {
        status: 409,
        data: { message: 'Employee code is already in use.' },
      },
    })
    renderPage()

    const row = (await screen.findByText('Applicant 03')).closest('tr')
    await user.click(within(row).getByRole('button', { name: 'Approve' }))
    const dialog = await screen.findByRole('dialog', { name: 'Approve HR access request' })
    await user.click(within(dialog).getByRole('button', { name: 'Approve request' }))

    expect(await within(dialog).findByRole('alert')).toHaveProperty(
      'textContent',
      'Employee code is already in use.',
    )
    expect(screen.getByRole('dialog')).toBeTruthy()
    expect(listHrRegistrations).toHaveBeenCalledTimes(1)
  })

  it('rejects a request with an optional reason', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockResolvedValue(mixedRequests)
    rejectHrRegistration.mockResolvedValue({ id: 4 })
    renderPage()

    const row = (await screen.findByText('Applicant 04')).closest('tr')
    await user.click(within(row).getByRole('button', { name: 'Reject' }))
    const dialog = await screen.findByRole('dialog', { name: 'Reject HR access request' })
    await user.type(
      within(dialog).getByLabelText('Reason (optional)'),
      '  Duplicate request  ',
    )
    await user.click(within(dialog).getByRole('button', { name: 'Reject request' }))

    await waitFor(() => expect(rejectHrRegistration).toHaveBeenCalledWith(4, '  Duplicate request  '))
    expect(await screen.findByRole('status')).toHaveProperty(
      'textContent',
      'HR access request from Applicant 04 was rejected.',
    )
    expect(screen.queryByRole('dialog')).toBeNull()
    await waitFor(() => expect(listHrRegistrations).toHaveBeenCalledTimes(2))
  })

  it('closes the dialog with Escape or Cancel without submitting', async () => {
    const user = userEvent.setup()
    listHrRegistrations.mockResolvedValue(mixedRequests)
    renderPage()

    const row = (await screen.findByText('Applicant 05')).closest('tr')
    await user.click(within(row).getByRole('button', { name: 'Approve' }))
    await screen.findByRole('dialog', { name: 'Approve HR access request' })
    await user.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(approveHrRegistration).not.toHaveBeenCalled()

    await user.click(within(row).getByRole('button', { name: 'Reject' }))
    const dialog = await screen.findByRole('dialog', { name: 'Reject HR access request' })
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(rejectHrRegistration).not.toHaveBeenCalled()
  })
})
