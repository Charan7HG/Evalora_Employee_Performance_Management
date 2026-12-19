const localTime = new Intl.DateTimeFormat('en-GB', {
  dateStyle: 'medium',
  timeStyle: 'short',
})

// Leave calendar-only dates alone so they cannot shift across time zones.
export function formatTimestamp(value) {
  if (!value || !/^\d{4}-\d{2}-\d{2}T/.test(value)) return value
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : localTime.format(date)
}
