import { useState } from 'react'
import { describe, expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import Modal from './Modal.jsx'

function ModalHarness() {
  const [open, setOpen] = useState(false)
  return (
    <div>
      <button type="button" onClick={() => setOpen(true)}>Open modal</button>
      <button type="button">Outside button</button>
      {open && (
        <Modal
          title="Test dialog"
          description="Dialog description"
          onConfirm={() => setOpen(false)}
          onCancel={() => setOpen(false)}
        >
          <input aria-label="Dialog input" />
        </Modal>
      )}
    </div>
  )
}

describe('Modal accessibility', () => {
  it('sets initial focus, traps Tab/Shift+Tab, closes on Escape, and restores focus', async () => {
    const user = userEvent.setup()
    render(<ModalHarness />)

    const trigger = screen.getByRole('button', { name: 'Open modal' })
    await user.click(trigger)

    const input = screen.getByLabelText('Dialog input')
    const closeBtn = screen.getByRole('button', { name: 'Close dialog' })
    const confirmBtn = screen.getByRole('button', { name: 'Confirm' })

    expect(document.activeElement).toBe(input)

    // Shift+Tab from first control wraps to last control (Confirm).
    closeBtn.focus()
    await user.tab({ shift: true })
    expect(document.activeElement).toBe(confirmBtn)

    // Tab from last control wraps to first control (Close dialog).
    await user.tab()
    expect(document.activeElement).toBe(closeBtn)

    await user.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.activeElement).toBe(trigger)
  })
})
