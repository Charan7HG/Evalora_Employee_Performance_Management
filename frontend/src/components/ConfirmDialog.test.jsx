import { useState } from 'react'
import { describe, expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ConfirmDialog from './ConfirmDialog.jsx'

function ConfirmDialogHarness() {
  const [open, setOpen] = useState(false)
  return (
    <div>
      <button type="button" onClick={() => setOpen(true)}>Open dialog</button>
      <button type="button">Outside button</button>
      {open && (
        <ConfirmDialog
          title="Test confirmation"
          message="Confirm this action?"
          onConfirm={() => setOpen(false)}
          onCancel={() => setOpen(false)}
        />
      )}
    </div>
  )
}

describe('ConfirmDialog accessibility', () => {
  it('traps Tab and Shift+Tab, closes on Escape, and restores focus', async () => {
    const user = userEvent.setup()
    render(<ConfirmDialogHarness />)

    const trigger = screen.getByRole('button', { name: 'Open dialog' })
    await user.click(trigger)

    const cancelButton = screen.getByRole('button', { name: 'Cancel' })
    const confirmButton = screen.getByRole('button', { name: 'Confirm' })

    expect(document.activeElement).toBe(cancelButton)
    await user.tab()
    expect(document.activeElement).toBe(confirmButton)
    await user.tab()
    expect(document.activeElement).toBe(cancelButton)
    await user.tab({ shift: true })
    expect(document.activeElement).toBe(confirmButton)

    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.activeElement).toBe(trigger)
  })
})
