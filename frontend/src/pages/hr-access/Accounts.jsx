import Icon from '../../components/Icon.jsx'
import { useCallback, useState } from 'react'
import api, { getApiErrorMessage } from '../../api/axiosInstance.js'
import { useApiResource } from '../../hooks/useApiResource.js'
import ManagementRequestState from '../../components/ManagementRequestState.jsx'
import Modal from '../../components/Modal.jsx'

export default function Accounts() {
  const load = useCallback(async () => (await api.get('/admin/accounts')).data, [])
  const { data, error, isLoading, retry } = useApiResource(load, 'accounts')
  const [selected, select] = useState(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const accounts = data || []

  async function change() {
    setBusy(true)
    setMessage('')
    try {
      await api.put('/admin/accounts/' + selected.id, null, { params: { enabled: !selected.enabled } })
      select(null)
      retry()
    } catch (e) {
      setMessage(getApiErrorMessage(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section aria-labelledby="hr-accounts-title">
      <div className="management-page-heading">
        <div>
          <p className="dashboard-eyebrow">Global admin</p>
          <h1 id="hr-accounts-title">HR accounts</h1>
          <p className="management-subtitle">
            Suspend or restore HR access for each company workspace. Changes take effect immediately.
          </p>
        </div>
      </div>
      <ManagementRequestState error={error} isLoading={isLoading} onRetry={retry} />
      {data && !error && (accounts.length === 0 ? (
        <div className="empty-state">
          <Icon name="users" size={26} />
          <p className="management-empty">No HR accounts are active yet. Approved access requests appear here.</p>
        </div>
      ) : (
        <>
          <div className="summary-strip">
            <span><Icon name="users" size={21} /><b>{new Set(accounts.map(a => a.companyId)).size}</b> Companies</span>
            <span><Icon name="userCheck" size={21} /><b>{accounts.length}</b> HR accounts</span>
            <span><Icon name="shield" size={21} /><b>{accounts.filter(a => a.enabled).length}</b> Enabled</span>
          </div>
          <div className="staff-table-wrap">
            <table className="staff-table accounts-table">
              <caption className="sr-only">HR accounts</caption>
              <thead><tr><th>Company</th><th>Email</th><th>Access</th><th>Action</th></tr></thead>
              <tbody>{accounts.map(a => (
                <tr key={a.id}>
                  <td><strong>{a.company}</strong></td>
                  <td>{a.email}</td>
                  <td>
                    <span className={`status-pill status-${a.enabled ? 'approved' : 'rejected'}`}>
                      {a.enabled ? 'Enabled' : 'Suspended'}
                    </span>
                  </td>
                  <td>
                    <button
                      className={a.enabled ? 'secondary-button table-action-danger' : 'secondary-button'}
                      type="button"
                      onClick={() => { setMessage(''); select(a) }}
                    >
                      {a.enabled ? 'Suspend' : 'Restore'}
                    </button>
                  </td>
                </tr>
              ))}</tbody>
            </table>
          </div>
        </>
      ))}
      {selected && <Modal title={selected.enabled ? 'Suspend HR access?' : 'Restore HR access?'}
        description={(selected.enabled
          ? 'This immediately signs out and blocks '
          : 'This restores sign-in access for ')
          + selected.email + ' · ' + selected.company}
        confirmLabel={selected.enabled ? 'Suspend access' : 'Restore access'}
        confirmTone={selected.enabled ? 'danger' : 'primary'}
        busy={busy} busyLabel="Saving…"
        onConfirm={change} onCancel={() => select(null)}>
        {message && <p role="alert">{message}</p>}
      </Modal>}
    </section>
  )
}
