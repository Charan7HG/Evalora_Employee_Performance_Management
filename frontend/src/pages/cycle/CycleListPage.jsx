import { useCallback, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { getCycles } from '../../api/cycleApi.js'
import Icon from '../../components/Icon.jsx'
import ManagementRequestState from '../../components/ManagementRequestState.jsx'
import Pagination from '../../components/Pagination.jsx'
import { useApiResource } from '../../hooks/useApiResource.js'
import usePagination from '../../hooks/usePagination.js'

function formatDate(value) {
  return value || '—'
}

function formatStatus(status = '') {
  return status.replaceAll('_', ' ')
}

export default function CycleListPage() {
  const { state } = useLocation()
  const [params, setParams] = useSearchParams()
  const status = params.get('status') || ''
  const [search, setSearch] = useState('')
  const loader = useCallback(() => getCycles(), [])
  const { data, error, isLoading, retry } = useApiResource(loader, 'cycles')
  const cycles = Array.isArray(data) ? data : []
  const searchTerm = search.trim().toLocaleLowerCase()
  const visibleCycles = cycles.filter((cycle) => (
    (!status || cycle.status === status) && (cycle.name || '').toLocaleLowerCase().includes(searchTerm)
  ))
  const {
    page,
    setPage,
    pageCount,
    visibleItems,
    total,
    pageSize,
  } = usePagination(visibleCycles, { pageSize: 10, resetKey: status + search })

  return (
    <section aria-labelledby="cycle-list-title">
      <div className="management-page-heading">
        <div>
          <p className="dashboard-eyebrow">HR workspace</p>
          <h1 id="cycle-list-title">Performance cycles</h1>
        </div>
        <Link className="primary-link" to="/hr/cycles/new">
          <Icon name="plus" size={16} />
          Create cycle
        </Link>
      </div>

      <div className="kpi-list-controls cycle-list-controls">
        <label className="search-control">
          <span className="sr-only">Search cycles</span>
          <Icon name="search" size={16} className="search-control-icon" />
          <input
            type="search"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            placeholder="Search by cycle name"
            aria-label="Search cycles"
          />
        </label>
        <label>
          Cycle status
          <select value={status} onChange={event => setParams(event.target.value ? { status: event.target.value } : {})}>
            <option value="">All cycles</option>
            <option value="DRAFT">Draft</option>
            <option value="PUBLISHED">Published</option>
            <option value="IN_PROGRESS">In progress</option>
            <option value="COMPLETED">Completed</option>
          </select>
        </label>
      </div>

      {state?.successMessage && (
        <p className="management-message management-success" role="status">{state.successMessage}</p>
      )}
      <ManagementRequestState error={error} isLoading={isLoading} onRetry={retry} />

      {!isLoading && !error && (
        visibleCycles.length === 0
          ? (
            <div className="empty-state">
              <Icon name="calendar" size={26} />
              <p className="management-empty">
                {cycles.length === 0 ? 'No performance cycles have been created.' : 'No cycles match your search.'}
              </p>
            </div>
          )
          : (
            <>
              <div className="staff-table-wrap">
                <table className="staff-table record-table cycle-table">
                  <thead>
                    <tr>
                      <th scope="col">Cycle name</th>
                      <th scope="col">Description</th>
                      <th scope="col">Start date</th>
                      <th scope="col">End date</th>
                      <th scope="col">Self-assessment deadline</th>
                      <th scope="col">Manager review deadline</th>
                      <th scope="col">HR review deadline</th>
                      <th scope="col">Status</th>
                      <th scope="col">Created</th>
                      <th scope="col">Actions</th>
                    </tr>
                  </thead>
                  <tbody>
                    {visibleItems.map((cycle) => (
                    <tr key={cycle.id}>
                      <td data-label="Cycle name">{cycle.name}</td>
                      <td data-label="Description" className="cycle-description-cell">{cycle.description || '—'}</td>
                      <td data-label="Start date">{formatDate(cycle.startDate)}</td>
                      <td data-label="End date">{formatDate(cycle.endDate)}</td>
                      <td data-label="Self-assessment deadline">{formatDate(cycle.selfAssessmentDeadline)}</td>
                      <td data-label="Manager review deadline">{formatDate(cycle.managerReviewDeadline)}</td>
                      <td data-label="HR review deadline">{formatDate(cycle.hrReviewDeadline)}</td>
                      <td data-label="Status">
                        <span className={`status-pill cycle-status-${(cycle.status || '').toLowerCase()}`}>
                          {formatStatus(cycle.status)}
                        </span>
                      </td>
                      <td data-label="Created">{cycle.createdAt ? new Date(cycle.createdAt).toLocaleDateString() : '—'}</td>
                      <td data-label="Actions">
                        <div className="table-actions">
                          <Link to={`/hr/cycles/${cycle.id}`}>View</Link>
                          {cycle.status === 'DRAFT' && (
                            <Link to={`/hr/cycles/${cycle.id}/edit`}>Edit</Link>
                          )}
                        </div>
                      </td>
                    </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination
                page={page}
                pageCount={pageCount}
                total={total}
                pageSize={pageSize}
                onPageChange={setPage}
                itemLabel="cycles"
              />
            </>
          )
      )}
    </section>
  )
}
