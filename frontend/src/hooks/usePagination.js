import { useCallback, useMemo, useState } from 'react'

/**
 * Client-side pagination for already filtered lists. Resets to the first page
 * when the resetKey or pageSize changes and clamps the page when the list
 * shrinks, without needing extra render effects.
 */
export default function usePagination(items, { pageSize = 10, resetKey = '' } = {}) {
  const list = useMemo(() => (Array.isArray(items) ? items : []), [items])
  const key = `${resetKey}|${pageSize}`
  const [state, setState] = useState({ key, page: 1 })
  const pageCount = Math.max(1, Math.ceil(list.length / pageSize))
  const requestedPage = state.key === key ? state.page : 1
  const page = Math.min(Math.max(1, requestedPage), pageCount)

  const setPage = useCallback(
    (nextPage) => {
      setState((current) => {
        const currentPage = current.key === key ? current.page : 1
        const resolved = typeof nextPage === 'function' ? nextPage(currentPage) : nextPage
        return { key, page: resolved }
      })
    },
    [key],
  )

  const visibleItems = useMemo(() => {
    const start = (page - 1) * pageSize
    return list.slice(start, start + pageSize)
  }, [list, page, pageSize])

  return {
    page,
    setPage,
    pageCount,
    visibleItems,
    total: list.length,
    pageSize,
  }
}
