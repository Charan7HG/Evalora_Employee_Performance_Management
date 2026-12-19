import { formatTimestamp } from '../../utils/formatTimestamp.js'
import { useCallback, useMemo, useState } from 'react'
import { getApiErrorMessage } from '../../api/axiosInstance.js'
import {
  approveHrRegistration,
  listHrRegistrations,
  rejectHrRegistration,
} from '../../api/hrRegistrationApi.js'
import Icon from '../../components/Icon.jsx'
import ManagementRequestState from '../../components/ManagementRequestState.jsx'
import Modal from '../../components/Modal.jsx'
import Pagination from '../../components/Pagination.jsx'
import { useApiResource } from '../../hooks/useApiResource.js'
import usePagination from '../../hooks/usePagination.js'

const FILTERS = [
  { value: 'ALL', label: 'All requests' },
  { value: 'PENDING_APPROVAL', label: 'Pending approval' },
  { value: 'PENDING_EMAIL_VERIFICATION', label: 'Email pending' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'EXPIRED', label: 'Expired' },
]

const STATUS_LABELS = {
  PENDING_APPROVAL: 'Pending approval',
  PENDING_EMAIL_VERIFICATION: 'Email pending',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  EXPIRED: 'Expired',
}

const EMAIL_STATUS_LABELS = {
  PENDING: 'Email queued',
  ACCEPTED: 'Email accepted by provider',
  FAILED: 'Email failed',
  SKIPPED_DISABLED: 'Email skipped (disabled)',
  CANCELLED: 'Email cancelled',
}

function statusTone(status) {
  return status ? status.toLowerCase() : 'unknown'
}

export default function HrAccessRequestsPage() {
  const [filter, setFilter] = useState('PENDING_APPROVAL')
  const [search, setSearch] = useState('')
  const [attempt, setAttempt] = useState(0)
  const [successMessage, setSuccessMessage] = useState('')
  const [actionError, setActionError] = useState('')
  const [dialog, setDialog] = useState(null)
  const [dialogError, setDialogError] = useState('')
  const [working, setWorking] = useState(false)
  const [employeeCode, setEmployeeCode] = useState('')
  const [rejectReason, setRejectReason] = useState('')

  const loader = useCallback(() => listHrRegistrations(), [])
  const { data, error, isLoading, retry } = useApiResource(loader, `hr-registrations:${attempt}`)
  const requests = useMemo(() => (Array.isArray(data) ? data : []), [data])

  const counts = useMemo(() => {
    const map = { ALL: requests.length }
    requests.forEach((request) => {
      map[request.status] = (map[request.status] || 0) + 1
    })
    return map
  }, [requests])

  const filtered = useMemo(() => {
    const term = search.trim().toLocaleLowerCase()
    return requests.filter((request) => {
      if (filter !== 'ALL' && request.status !== filter) {
        return false
      }
      if (!term) {
        return true
      }
      return [request.fullName, request.workEmail, request.organizationName]
        .filter(Boolean)
        .some((value) => value.toLocaleLowerCase().includes(term))
    })
  }, [filter, requests, search])

  const {
    page,
    setPage,
    pageCount,
    visibleItems,
    total,
    pageSize,
  } = usePagination(filtered, { pageSize: 10, resetKey: `${filter}|${search}|${attempt}` })

  function openApprove(request) {
    setDialog({ type: 'approve', request })
    setEmployeeCode('')
    setDialogError('')
  }

  function openReject(request) {
    setDialog({ type: 'reject', request })
    setRejectReason('')
    setDialogError('')
  }

  function closeDialog() {
    if (working) {
      return
    }
    setDialog(null)
    setDialogError('')
  }

  async function confirmApprove() {
    if (!dialog?.request || working) {
      return
    }
    setWorking(true)
    setDialogError('')
    try {
      await approveHrRegistration(dialog.request.id, employeeCode)
      setSuccessMessage(`HR access approved for ${dialog.request.fullName}. They can now sign in.`)
      setActionError('')
      setDialog(null)
      setAttempt((current) => current + 1)
    } catch (requestError) {
      setDialogError(getApiErrorMessage(requestError))
    } finally {
      setWorking(false)
    }
  }

  async function confirmReject() {
    if (!dialog?.request || working) {
      return
    }
    setWorking(true)
    setDialogError('')
    try {
      await rejectHrRegistration(dialog.request.id, rejectReason)
      setSuccessMessage(`HR access request from ${dialog.request.fullName} was rejected.`)
      setActionError('')
      setDialog(null)
      setAttempt((current) => current + 1)
    } catch (requestError) {
      setDialogError(getApiErrorMessage(requestError))
    } finally {
      setWorking(false)
    }
  }

  return (
    <section aria-labelledby="hr-access-title">
      <div className="management-page-heading">
        <div>
          <p className="dashboard-eyebrow">Global admin</p>
          <h1 id="hr-access-title">HR access requests</h1>
          <p className="management-subtitle">
            Check the applicant’s email and company before granting access.
          </p>
        </div>
        <button
          className="secondary-button"
          type="button"
          onClick={() => setAttempt((current) => current + 1)}
          disabled={isLoading}
        >
          <Icon name="refresh" size={16} />
          Refresh
        </button>
      </div>

      {data && !error && (
        <div className="summary-strip review-summary">
          <span><Icon name="clock" size={21} /><b>{counts.PENDING_APPROVAL || 0}</b> To review</span>
          <span><Icon name="checkCircle" size={21} /><b>{counts.APPROVED || 0}</b> Approved</span>
          <span><Icon name="close" size={21} /><b>{counts.REJECTED || 0}</b> Rejected</span>
        </div>
      )}
      {successMessage && (
        <p className="management-message management-success" role="status">{successMessage}</p>
      )}
      {actionError && (
        <p className="management-message management-error" role="alert">{actionError}</p>
      )}

      <div className="staff-list-controls hr-access-controls">
        <label className="search-control">
          <span className="sr-only">Search requests</span>
          <Icon name="search" size={16} className="search-control-icon" />
          <input
            type="search"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Name, email or company"
            aria-label="Search requests"
          />
        </label>
        <div className="filter-tabs" role="group" aria-label="Filter requests by status">
          {FILTERS.map((option) => (
            <button
              key={option.value}
              type="button"
              className={`filter-tab ${filter === option.value ? 'filter-tab-active' : ''}`.trim()}
              aria-pressed={filter === option.value}
              onClick={() => setFilter(option.value)}
            >
              {option.label}
              <span className="filter-tab-count">{counts[option.value] || 0}</span>
            </button>
          ))}
        </div>
      </div>

      <ManagementRequestState error={error} isLoading={isLoading} onRetry={retry} />

      {!isLoading && !error && (
        filtered.length === 0
          ? (
            <div className="empty-state">
              <Icon name="inbox" size={26} />
              <p className="management-empty">
                {requests.length === 0
                  ? 'No HR access requests have been submitted yet.'
                  : 'No matching HR access requests found.'}
              </p>
            </div>
          )
          : (
            <>
              <div className="staff-table-wrap">
                <table className="staff-table hr-access-table">
                  <caption className="sr-only">HR access requests</caption>
                  <thead>
                    <tr>
                      <th scope="col">Applicant</th>
                      <th scope="col">Organization</th>
                      <th scope="col">Status</th>
                      <th scope="col">Submitted</th>
                      <th scope="col">Email verified</th>
                      <th scope="col">Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {visibleItems.map((request) => {
                      const actionable = request.status === 'PENDING_APPROVAL'
                      return (
                        <tr key={request.id}>
                          <td>
                            <div className="table-primary-cell">
                              <strong>{request.fullName}</strong>
                              <span>{request.workEmail}</span>
                            </div>
                          </td>
                          <td>{request.organizationName}</td>
                          <td>
                            <div className="table-primary-cell">
                              <span className={`status-pill status-${statusTone(request.status)}`}>
                                {STATUS_LABELS[request.status] || request.status}
                              </span>
                              {request.emailDeliveryStatus && (
                                <span className="table-muted-note">
                                  {EMAIL_STATUS_LABELS[request.emailDeliveryStatus]
                                    || request.emailDeliveryStatus}
                                </span>
                              )}
                            </div>
                          </td>
                          <td>{formatTimestamp(request.createdAt)}</td>
                          <td>
                            {request.emailVerifiedAt
                              ? formatTimestamp(request.emailVerifiedAt)
                              : 'Not verified'}
                          </td>
                          <td>
                            {actionable ? (
                              <div className="table-actions">
                                <button
                                  type="button"
                                  className="table-action-primary"
                                  onClick={() => openApprove(request)}
                                >
                                  Approve
                                </button>
                                <button
                                  type="button"
                                  className="table-action-danger"
                                  onClick={() => openReject(request)}
                                >
                                  Reject
                                </button>
                              </div>
                            ) : request.status === 'PENDING_EMAIL_VERIFICATION' ? (
                              <span className="table-muted-note">Awaiting email verification</span>
                            ) : (
                              <div className="table-primary-cell">
                                <span>{request.reviewedAt ? "Reviewed · " + formatTimestamp(request.reviewedAt) : "—"}</span>
                                {request.rejectionReason && (
                                  <span className="table-muted-note">
                                    Reason: {request.rejectionReason}
                                  </span>
                                )}
                              </div>
                            )}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
              <Pagination
                page={page}
                pageCount={pageCount}
                total={total}
                pageSize={pageSize}
                onPageChange={setPage}
                itemLabel="requests"
              />
            </>
          )
      )}

      {dialog?.type === 'approve' && (
        <Modal
          title="Approve HR access request"
          description={`Approve ${dialog.request.fullName} (${dialog.request.workEmail})? Please verify their authority to manage this company.`}
          confirmLabel="Approve request"
          busyLabel="Approving..."
          busy={working}
          onConfirm={confirmApprove}
          onCancel={closeDialog}
        >
          <div className="auth-notice">
            <strong>{dialog.request.matchingCompany ? 'Join existing company' : 'Create company'}</strong>
            <p>{dialog.request.matchingCompany || dialog.request.organizationName}</p>
            {dialog.request.matchingCompany && <p>This grants access to the company’s existing employee and performance records.</p>}
          </div>
          <label className="modal-field" htmlFor="approvalEmployeeCode">
            Employee code (optional)
            <input
              id="approvalEmployeeCode"
              name="employeeCode"
              value={employeeCode}
              onChange={(event) => setEmployeeCode(event.target.value)}
              maxLength={30}
              placeholder="Auto-generated when left blank (e.g. HR-0004)"
            />
          </label>
          {dialogError && <p className="form-message" role="alert">{dialogError}</p>}
        </Modal>
      )}

      {dialog?.type === 'reject' && (
        <Modal
          title="Reject HR access request"
          description={`Reject the HR access request from ${dialog.request.fullName} (${dialog.request.workEmail})? No account will be created.`}
          confirmLabel="Reject request"
          confirmTone="danger"
          busyLabel="Rejecting..."
          busy={working}
          onConfirm={confirmReject}
          onCancel={closeDialog}
        >
          <label className="modal-field" htmlFor="rejectionReason">
            Reason (optional)
            <textarea
              id="rejectionReason"
              name="reason"
              value={rejectReason}
              onChange={(event) => setRejectReason(event.target.value)}
              maxLength={500}
              rows={3}
              placeholder="Private review note"
            />
          </label>
          {dialogError && <p className="form-message" role="alert">{dialogError}</p>}
        </Modal>
      )}
    </section>
  )
}
