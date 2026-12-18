import Icon from './Icon.jsx'

/**
 * Table pagination controls. Renders nothing when every record fits on one
 * page so compact lists stay uncluttered.
 */
export default function Pagination({
  page,
  pageCount,
  total,
  pageSize,
  onPageChange,
  itemLabel = 'records',
}) {
  if (!total || total <= pageSize || pageCount <= 1) {
    return null
  }

  const start = (page - 1) * pageSize + 1
  const end = Math.min(total, page * pageSize)

  return (
    <div className="pagination" role="navigation" aria-label="Pagination">
      <p className="pagination-summary">
        Showing <strong>{start}</strong>–<strong>{end}</strong> of <strong>{total}</strong> {itemLabel}
      </p>
      <div className="pagination-controls">
        <button
          type="button"
          className="pagination-button"
          onClick={() => onPageChange(page - 1)}
          disabled={page <= 1}
          aria-label="Previous page"
        >
          <Icon name="arrowLeft" size={16} />
        </button>
        <span className="pagination-position" aria-live="polite">
          Page {page} of {pageCount}
        </span>
        <button
          type="button"
          className="pagination-button"
          onClick={() => onPageChange(page + 1)}
          disabled={page >= pageCount}
          aria-label="Next page"
        >
          <Icon name="arrowRight" size={16} />
        </button>
      </div>
    </div>
  )
}
