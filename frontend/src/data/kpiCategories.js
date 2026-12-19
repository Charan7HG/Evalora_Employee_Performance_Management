export const KPI_JOB_CATEGORIES = [
  { value: 'SOFTWARE_DEVELOPER', label: 'Software Developer' },
  { value: 'QA_TESTER', label: 'QA / Tester' },
  { value: 'DEVOPS_ENGINEER', label: 'DevOps Engineer' },
  { value: 'DATA_ANALYST', label: 'Data Analyst' },
  { value: 'UI_UX_DESIGNER', label: 'UI/UX Designer' },
  { value: 'OTHER', label: 'Other' },
]

export const KPI_SUGGESTIONS = {
  SOFTWARE_DEVELOPER: [
    'Code Quality',
    'Feature Delivery',
    'Problem Solving',
    'Debugging Efficiency',
    'Code Review Participation',
    'Technical Documentation',
    'Code Maintainability',
    'Requirement Understanding',
  ],
  QA_TESTER: [
    'Test Case Quality',
    'Test Coverage',
    'Defect Identification',
    'Bug Reporting Quality',
    'Regression Testing',
    'Automation Coverage',
    'Testing Efficiency',
    'Requirement Validation',
  ],
  DEVOPS_ENGINEER: [
    'Deployment Reliability',
    'CI/CD Pipeline Automation',
    'Infrastructure Monitoring',
    'Incident Resolution',
    'System Availability',
    'Cloud Resource Optimization',
    'Security Compliance',
    'Automation Efficiency',
  ],
  DATA_ANALYST: [
    'Data Accuracy',
    'SQL Proficiency',
    'Reporting Quality',
    'Data Visualization',
    'Analytical Insights',
    'Dashboard Development',
    'Data Validation',
    'Business Requirement Understanding',
  ],
  UI_UX_DESIGNER: [
    'User Research',
    'Design Consistency',
    'User Experience Quality',
    'Prototyping',
    'Accessibility',
    'Design Delivery',
    'Usability Testing',
    'Design Collaboration',
  ],
  OTHER: [],
}

const CATEGORY_LABELS = Object.fromEntries(
  KPI_JOB_CATEGORIES.map(({ value, label }) => [value, label]),
)

export function getJobCategoryLabel(value) {
  return CATEGORY_LABELS[value] || CATEGORY_LABELS.OTHER
}
