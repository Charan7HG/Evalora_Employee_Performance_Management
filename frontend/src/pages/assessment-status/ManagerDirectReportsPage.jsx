import { useCallback } from 'react'
import { getManagerDirectReports } from '../../api/assessmentStatusApi.js'
import Icon from '../../components/Icon.jsx'
import ManagementRequestState from '../../components/ManagementRequestState.jsx'
import Pagination from '../../components/Pagination.jsx'
import { useApiResource } from '../../hooks/useApiResource.js'
import usePagination from '../../hooks/usePagination.js'

export default function ManagerDirectReportsPage() {
  const loader = useCallback(() => getManagerDirectReports(), [])
  const { data, error, isLoading, retry } = useApiResource(loader, 'manager-direct-reports')
  const employees = Array.isArray(data) ? data : []
  const {
    page,
    setPage,
    pageCount,
    visibleItems,
    total,
    pageSize,
  } = usePagination(employees, { pageSize: 10 })
  return (
    <section aria-labelledby="direct-reports-title">
      <p className="dashboard-eyebrow">Manager workspace</p>
      <h1 id="direct-reports-title">Active direct reports</h1>
      <p className="dashboard-intro">Your active employees and their current team details.</p>
      <ManagementRequestState error={error} isLoading={isLoading} onRetry={retry} />
      {data && !error && employees.length === 0 && (
        <div className="empty-state">
          <Icon name="users" size={26} />
          <p className="management-empty">You have no active direct reports.</p>
        </div>
      )}
      {data && !error && employees.length > 0 && (
        <>
          <div className="staff-table-wrap">
            <table className="staff-table record-table">
              <thead><tr><th>Employee</th><th>Employee code</th><th>Department</th><th>Designation</th><th>Status</th></tr></thead>
              <tbody>{visibleItems.map((employee) => (
                <tr key={employee.employeeId}>
                  <td data-label="Employee">{employee.fullName}</td><td data-label="Employee code">{employee.employeeCode}</td>
                  <td data-label="Department">{employee.department || 'Not provided'}</td><td data-label="Designation">{employee.designation || 'Not provided'}</td>
                  <td data-label="Status"><span className={`status-pill status-${(employee.status || '').toLowerCase()}`}>{employee.status}</span></td>
                </tr>
              ))}</tbody>
            </table>
          </div>
          <Pagination
            page={page}
            pageCount={pageCount}
            total={total}
            pageSize={pageSize}
            onPageChange={setPage}
            itemLabel="employees"
          />
        </>
      )}
    </section>
  )
}
