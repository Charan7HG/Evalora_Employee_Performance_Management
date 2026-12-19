import { Link } from 'react-router-dom'
import { formatTimestamp } from '../../utils/formatTimestamp.js'
import Wave from '../../components/Wave.jsx'
import { getEmployeeDashboard } from '../../api/dashboardApi.js'
import DashboardGreeting from '../../components/DashboardGreeting.jsx'
import DashboardRequestState from '../../components/DashboardRequestState.jsx'
import Icon from '../../components/Icon.jsx'
import { useDashboardData } from '../../hooks/useDashboardData.js'

function CardHeading({ icon, tone = 'indigo', children }) {
  return (
    <h2 className="detail-card-heading">
      <span className={`detail-card-icon tone-${tone}`} aria-hidden="true">
        <Icon name={icon} size={18} />
      </span>
      <span>{children}</span>
    </h2>
  )
}

const assessmentLabels = {
  SELF_ASSESSMENT_PENDING: 'Self-assessment pending',
  MANAGER_REVIEW_PENDING: 'Manager review pending',
  HR_REVIEW_PENDING: 'HR review pending',
  COMPLETED: 'Completed',
  RESULTS_PUBLISHED: 'Results published',
}

function CurrentCycle({ cycle }) {
  if (!cycle) {
    return (
      <article className="detail-card">
        <CardHeading icon="calendar" tone="violet">Current performance cycle</CardHeading>
        <p className="detail-card-empty">No current cycle or assessment is assigned.</p>
      </article>
    )
  }

  return (
    <article className="detail-card">
      <CardHeading icon="calendar" tone="violet">Current performance cycle</CardHeading>
      <dl className="cycle-details">
        <div><dt>Cycle</dt><dd>{cycle.cycleName}</dd></div>
        <div><dt>Cycle status</dt><dd>{cycle.cycleStatus}</dd></div>
        <div><dt>Assessment status</dt><dd>{assessmentLabels[cycle.assessmentStatus] || cycle.assessmentStatus?.replaceAll('_', ' ')}</dd></div>
        <div><dt>Due date</dt><dd>{cycle.dueDate || 'No due date'}</dd></div>
      </dl>
      <Link className="detail-link" to="/employee/self-assessments">View self-assessments <Icon name="arrowRight" size={16} /></Link>
    </article>
  )
}

function ReportingManager({ manager }) {
  if (!manager || !manager.managerName) {
    return (
      <article className="detail-card">
        <CardHeading icon="userCheck" tone="sky">Reporting Manager</CardHeading>
        <p className="detail-card-empty">No reporting manager is currently assigned to you.</p>
      </article>
    )
  }

  return (
    <article className="detail-card">
      <CardHeading icon="userCheck" tone="sky">Reporting Manager</CardHeading>
      <dl className="cycle-details">
        <div><dt>Name</dt><dd>{manager.managerName}</dd></div>
        {manager.employeeCode && (
          <div><dt>Manager code</dt><dd>{manager.employeeCode}</dd></div>
        )}
      </dl>
    </article>
  )
}

function LatestPublishedResult({ result }) {
  if (!result) {
    return (
      <article className="detail-card">
        <CardHeading icon="award" tone="emerald">Latest published result</CardHeading>
        <p className="detail-card-empty">No published result is available yet.</p>
      </article>
    )
  }

  return (
    <article className="detail-card">
      <CardHeading icon="award" tone="emerald">Latest published result</CardHeading>
      <dl className="cycle-details">
        <div><dt>Cycle</dt><dd>{result.cycle?.cycleName || 'Cycle information unavailable'}</dd></div>
        <div><dt>Score</dt><dd>{result.score ?? 'Score unavailable'}</dd></div>
        <div><dt>Published</dt><dd>{formatTimestamp(result.publishedAt) || 'Publication date unavailable'}</dd></div>
        {result.cycle?.startDate && (
          <div><dt>Cycle start</dt><dd>{result.cycle.startDate}</dd></div>
        )}
        {result.cycle?.endDate && (
          <div><dt>Cycle end</dt><dd>{result.cycle.endDate}</dd></div>
        )}
      </dl>
      <Link className="detail-link" to="/employee/results">View published results <Icon name="arrowRight" size={16} /></Link>
    </article>
  )
}

export default function EmployeeDashboardPage() {
  const { data, error, isLoading, retry } = useDashboardData(getEmployeeDashboard)

  return (
    <section aria-labelledby="dashboard-title">
      <header className="welcome-panel">
        <Wave />
        <p className="dashboard-eyebrow">Employee workspace</p>
        <DashboardGreeting />
        <h1 id="dashboard-title">Dashboard</h1>
        <p className="dashboard-intro">Your current assessment and published performance result.</p>
      </header>
      <DashboardRequestState error={error} isLoading={isLoading} onRetry={retry} />
      {data && !error && (
        <div className="detail-grid">
          <CurrentCycle cycle={data.currentCycle} />
          <ReportingManager manager={data.reportingManager} />
          <LatestPublishedResult result={data.latestPublishedResult} />
        </div>
      )}
    </section>
  )
}
