import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { expect, it, vi } from 'vitest'
import api from '../../api/axiosInstance.js'
import Accounts from './Accounts.jsx'

vi.mock('../../api/axiosInstance.js', () => ({
  default: { get: vi.fn(), put: vi.fn() },
  getApiErrorMessage: () => 'Request failed',
}))

it('changes HR access only after confirmation and reloads account status', async () => {
  const user = userEvent.setup()
  const account = { company: 'Summit', companyId: 4, id: 12, email: 'hr@preview.test', enabled: true }
  api.get.mockResolvedValueOnce({ data: [account] })
    .mockResolvedValue({ data: [{ ...account, enabled: false }] })
  api.put.mockResolvedValue({})
  render(<Accounts />)
  await user.click(await screen.findByRole('button', { name: 'Suspend' }))
  await user.keyboard('{Escape}')
  expect(api.put).not.toHaveBeenCalled()
  await user.click(screen.getByRole('button', { name: 'Suspend' }))
  await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Suspend access' }))
  expect(await screen.findByRole('button', { name: 'Restore' })).toBeTruthy()
  expect(api.put).toHaveBeenCalledWith('/admin/accounts/12', null, { params: { enabled: false } })
})
