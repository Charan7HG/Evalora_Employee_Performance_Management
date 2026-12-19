import Wave from '../../components/Wave.jsx'
import { Link } from 'react-router-dom'
import { getHrDashboard } from '../../api/dashboardApi.js'
import DashboardGreeting from '../../components/DashboardGreeting.jsx'
import DashboardRequestState from '../../components/DashboardRequestState.jsx'
import Icon from '../../components/Icon.jsx'
import { useDashboardData } from '../../hooks/useDashboardData.js'

/**
 * Every card that represents a real HR section links to that section's page.
 * Cards without a path are genuinely informational counters and stay plain.
 */
const statistics = [
  { label: 'Active employees', field: 'totalActiveEmployees', path: '/hr/employees', icon: 'users', tone: 'indigo' },
  { label: 'Active managers', field: 'totalActiveManagers', path: '/hr/managers', icon: 'userCheck', tone: 'sky' },
  { label: 'Performance cycles', field: 'totalPerformanceCycles', path: '/hr/cycles', icon: 'calendar', tone: 'violet' },
  { label: 'Published cycles', field: 'totalPublishedCycles', path: '/hr/cycles?status=PUBLISHED', icon: 'checkCircle', tone: 'emerald' },
  { label: 'Awaiting self-assessment', field: 'employeesAwaitingSelfAssessment', path: '/hr/assessment-status/self-assessment-pending', icon: 'clock', tone: 'amber' },
  { label: 'Pending manager reviews', field: 'employeesAwaitingManagerReview', path: '/hr/assessment-status/manager-review-pending', icon: 'clipboard', tone: 'amber' },
  { label: 'Pending HR reviews', field: 'employeesAwaitingHrReview', path: '/hr/assessment-status/hr-review-pending', icon: 'shield', tone: 'rose' },
  { label: 'Completed assessments', field: 'completedAssessments', path: '/hr/assessment-status/completed', icon: 'clipboardCheck', tone: 'emerald' },
  { label: 'Published results', field: 'publishedResults', path: '/hr/results/browse', icon: 'award', tone: 'indigo' },
]

function StatisticCard({ label, value, path, icon, tone }) {
  const content = (
    <>
      <div className="statistic-card-head">
        <span className={`statistic-icon tone-${tone}`} aria-hidden="true">
          <Icon name={icon} size={20} />
        </span>
        {path && <span className="statistic-card-action" aria-hidden="true"><Icon name="arrowRight" size={17} /></span>}
      </div>
      <p className="statistic-value">{value}</p>
      <h2>{label}</h2>
    </>
  )

  if (!path) {
    return <article className="statistic-card">{content}</article>
  }

  return (
    <Link className="statistic-card statistic-card-link" to={path}>
      {content}
    </Link>
  )
}

export default function HrDashboardPage() {
  const { data, error, isLoading, retry } = useDashboardData(getHrDashboard)

  return (
    <section aria-labelledby="dashboard-title">
      <header className="welcome-panel">
        <Wave />
        <p className="dashboard-eyebrow">HR workspace</p>
        <DashboardGreeting />
        <h1 id="dashboard-title">Dashboard</h1>
        <p className="dashboard-intro">Organization-wide performance activity.</p>
      </header>
      <DashboardRequestState error={error} isLoading={isLoading} onRetry={retry} />
      {data && !error && (
        <div className="statistics-grid">
          {statistics.map(({ field, ...stat }) => (
            <StatisticCard key={field} {...stat} value={data[field]} />
          ))}
        </div>
      )}
    </section>
  )
}
