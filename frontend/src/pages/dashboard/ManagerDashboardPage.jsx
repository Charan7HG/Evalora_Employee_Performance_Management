import Wave from '../../components/Wave.jsx'
import { Link } from 'react-router-dom'
import { getManagerDashboard } from '../../api/dashboardApi.js'
import DashboardGreeting from '../../components/DashboardGreeting.jsx'
import DashboardRequestState from '../../components/DashboardRequestState.jsx'
import Icon from '../../components/Icon.jsx'
import { useDashboardData } from '../../hooks/useDashboardData.js'

/**
 * Every workload counter opens a list scoped to the authenticated manager.
 */
const statistics = [
  { label: 'Active direct reports', field: 'totalActiveDirectReports', path: '/manager/direct-reports', icon: 'users', tone: 'indigo' },
  { label: 'Employees awaiting self-assessment', field: 'employeesAwaitingSelfAssessment', path: '/manager/assessment-status/self-assessment-pending', icon: 'clock', tone: 'amber' },
  {
    label: 'Assessments awaiting manager review',
    field: 'assessmentsAwaitingManagerReview',
    path: '/manager/assessment-status/manager-review-pending',
    icon: 'clipboard',
    tone: 'sky',
  },
  { label: 'Assessments awaiting HR review', field: 'assessmentsAwaitingHrReview', path: '/manager/assessment-status/hr-review-pending', icon: 'shield', tone: 'rose' },
  { label: 'Completed assessments', field: 'completedAssessments', path: '/manager/assessment-status/completed', icon: 'clipboardCheck', tone: 'emerald' },
  { label: 'Published results', field: 'publishedResults', path: '/manager/results', icon: 'award', tone: 'violet' },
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

export default function ManagerDashboardPage() {
  const { data, error, isLoading, retry } = useDashboardData(getManagerDashboard)

  return (
    <section aria-labelledby="dashboard-title">
      <header className="welcome-panel">
        <Wave />
        <p className="dashboard-eyebrow">Manager workspace</p>
        <DashboardGreeting />
        <h1 id="dashboard-title">Dashboard</h1>
        <p className="dashboard-intro">Your current team and assessment workload.</p>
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
