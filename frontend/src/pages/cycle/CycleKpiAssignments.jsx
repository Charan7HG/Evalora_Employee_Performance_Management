import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import {
  configureCycleKpis,
  getCycleById,
  getCycleKpis,
} from '../../api/cycleApi.js'
import { getApiErrorMessage } from '../../api/axiosInstance.js'
import { getKpis } from '../../api/kpiApi.js'
import ManagementRequestState from '../../components/ManagementRequestState.jsx'
import { useApiResource } from '../../hooks/useApiResource.js'
import { getJobCategoryLabel } from '../../data/kpiCategories.js'

function formatWeightage(weightage) {
  return weightage == null ? 'Unweighted' : `${Number(weightage).toFixed(2)}%`
}

function centsFor(value) {
  const [whole, fraction = ''] = value.split('.')
  return Number(whole) * 100 + Number(fraction.padEnd(2, '0'))
}

function validateWeightage(value) {
  if (!value) {
    return 'Enter a weightage for every selected KPI.'
  }
  if (!/^\d+(?:\.\d{1,2})?$/.test(value)) {
    return 'Weightage must be a number with at most 2 decimal places.'
  }
  const cents = centsFor(value)
  if (cents <= 0 || cents > 10000) {
    return 'Weightage must be greater than 0 and no greater than 100.'
  }
  return ''
}

function summarizeWeightages(assignedKpis) {
  if (assignedKpis.length === 0) {
    return 'No weightage mode configured.'
  }
  return 'Manager KPI weights must total 75%; HR KPI weights must total 25% for each job category.'
}

function AssignmentList({ assignedKpis }) {
  if (assignedKpis.length === 0) {
    return <p className="management-empty">No KPIs are assigned to this cycle.</p>
  }

  return (
    <>
      <p className="cycle-weightage-summary">{summarizeWeightages(assignedKpis)}</p>
      <div className="staff-table-wrap">
        <table className="staff-table record-table cycle-kpi-table">
          <thead>
            <tr>
              <th scope="col">KPI</th>
              <th scope="col">Job category</th>
              <th scope="col">KPI group</th>
              <th scope="col">Assessment</th>
              <th scope="col">Description</th>
              <th scope="col">Weightage</th>
            </tr>
          </thead>
          <tbody>
            {assignedKpis.map((kpi) => (
              <tr key={kpi.kpiId}>
                <td data-label="KPI">{kpi.name}</td>
                <td data-label="Job category">{getJobCategoryLabel(kpi.jobCategory)}</td>
                <td data-label="Category">{kpi.category || '—'}</td>
                <td data-label="Assessment">{kpi.kpiType === 'HR' ? 'HR assessed' : 'Manager assessed'}</td>
                <td data-label="Description" className="cycle-kpi-description">{kpi.description || '—'}</td>
                <td data-label="Weightage">{formatWeightage(kpi.weightage)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  )
}

export default function CycleKpiAssignments({
  cycleId,
  cycleStatus,
  assignedEmployees,
  openRequest,
  onCycleConflict,
  onAssignmentsChanged,
}) {
  const [editor, setEditor] = useState({ request: 0, open: false })
  const manageOpen = editor.request !== openRequest || editor.open
  function setManageOpen(open) {
    setEditor({ request: openRequest, open })
  }
  const ready = assignedEmployees?.length > 0 && assignedEmployees.every((employee) => employee.jobCategory)
  const sectionRef = useRef(null)
  const assignedLoader = useCallback(() => getCycleKpis(cycleId), [cycleId])
  const {
    data: assignedKpis,
    error: assignedError,
    isLoading: assignedLoading,
    retry: retryAssigned,
  } = useApiResource(assignedLoader, `cycle-kpis:${cycleId}`)

  useEffect(() => {
    if (openRequest > 0 && ready && editor.request !== openRequest) {
      sectionRef.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
    }
  }, [openRequest, ready, editor.request])

  async function handleConflict() {
    retryAssigned()
    await onCycleConflict()
  }

  return (
    <section className="cycle-kpi-section" aria-labelledby="assigned-kpis-title" ref={sectionRef}>
      <div className="cycle-section-heading">
        <div>
          <p className="dashboard-eyebrow">Cycle configuration</p>
          <h2 id="assigned-kpis-title">Assigned KPIs</h2>
        </div>
        {cycleStatus === 'DRAFT' && (
          <button
            className="secondary-button"
            type="button"
            disabled={!ready || assignedLoading || Boolean(assignedError)}
            onClick={() => setManageOpen(!manageOpen)}
          >
            {manageOpen ? 'Close KPI manager' : 'Manage KPIs'}
          </button>
        )}
        {manageOpen && cycleStatus !== 'DRAFT' && (
          <button
            className="secondary-button"
            type="button"
            onClick={() => setManageOpen(false)}
          >
            Close KPI manager
          </button>
        )}
      </div>

      <ManagementRequestState
        error={assignedError}
        isLoading={assignedLoading}
        onRetry={retryAssigned}
      />
      {!assignedLoading && !assignedError && (
        <AssignmentList assignedKpis={Array.isArray(assignedKpis) ? assignedKpis : []} />
      )}
      {cycleStatus === 'DRAFT' && !ready && (
        <div className="field-hint">
          Save employees with job categories first to see matching KPIs.
          {assignedEmployees?.filter((row) => !row.jobCategory).map((row) => (
            <p key={row.employeeId}>
              <Link to={'/hr/employees/' + row.employeeId + '/edit'}>Set job category for {row.employeeName}</Link>
            </p>
          ))}
        </div>
      )}
      {manageOpen && ready && Array.isArray(assignedKpis) && (
        <CycleKpiEditor
          key={cycleId}
          cycleId={cycleId}
          assignedKpis={Array.isArray(assignedKpis) ? assignedKpis : []}
          assignedEmployees={Array.isArray(assignedEmployees) ? assignedEmployees : []}
          isEditable={cycleStatus === 'DRAFT'}
          onConflict={handleConflict}
          onSaved={retryAssigned}
          onAssignmentsChanged={onAssignmentsChanged}
        />
      )}
    </section>
  )
}

function CycleKpiEditor({
  cycleId,
  assignedKpis,
  assignedEmployees,
  isEditable,
  onConflict,
  onSaved,
  onAssignmentsChanged,
}) {
  const activeKpiLoader = useCallback(() => getKpis(true), [])
  const {
    data: activeKpis,
    error: activeKpiError,
    isLoading: activeKpiLoading,
    retry: retryActiveKpis,
  } = useApiResource(activeKpiLoader, 'active-kpis-for-cycle')
  const initialSelection = Object.fromEntries(assignedKpis.map((kpi) => [
    String(kpi.kpiId),
    {
      kpiId: kpi.kpiId,
      weightage: kpi.weightage == null ? '' : String(kpi.weightage),
    },
  ]))
  const [selection, setSelection] = useState(initialSelection)
  const [isSaving, setIsSaving] = useState(false)
  const [errorMessage, setErrorMessage] = useState('')
  const [successMessage, setSuccessMessage] = useState('')
  const availableKpis = Array.isArray(activeKpis) ? activeKpis : []
  const assignedJobCategories = new Set(
    assignedEmployees.map((employee) => employee.jobCategory || 'OTHER'),
  )
  const eligibleKpis = availableKpis.filter((kpi) => assignedJobCategories.has(kpi.jobCategory || 'OTHER'))
  const assignedByKpiId = new Map(assignedKpis.map((kpi) => [String(kpi.kpiId), kpi]))
  const availableByKpiId = new Map(availableKpis.map((kpi) => [String(kpi.id), kpi]))
  const eligibleByKpiId = new Map(eligibleKpis.map((kpi) => [String(kpi.id), kpi]))
  const categoryByKpiId = new Map(availableKpis.map((kpi) => [
    String(kpi.id),
    kpi.jobCategory || 'OTHER',
  ]))
  assignedKpis.forEach((kpi) => categoryByKpiId.set(String(kpi.kpiId), kpi.jobCategory || 'OTHER'))
  const options = [
    ...assignedKpis
      .filter((kpi) => !eligibleByKpiId.has(String(kpi.kpiId)))
      .map((kpi) => ({
        id: kpi.kpiId,
        name: kpi.name,
        category: kpi.category,
        jobCategory: kpi.jobCategory || 'OTHER',
        kpiType: kpi.kpiType,
        active: false,
        description: kpi.description,
      })),
    ...eligibleKpis,
  ]
  const selectedIds = Object.keys(selection)
  const weightageErrors = Object.fromEntries(
    selectedIds.map((id) => [id, validateWeightage(selection[id].weightage)]),
  )
  const allWeightagesValid = Object.values(weightageErrors).every((message) => !message)
  const weightageTotals = new Map()
  selectedIds.forEach((id) => {
    const category = categoryByKpiId.get(id) || 'OTHER'
    const type = availableByKpiId.get(id)?.kpiType
      || assignedByKpiId.get(id)?.kpiType
      || 'MANAGER'
    const key = `${category}:${type}`
    const value = selection[id].weightage && !weightageErrors[id]
      ? centsFor(selection[id].weightage)
      : 0
    weightageTotals.set(key, (weightageTotals.get(key) || 0) + value)
  })
  const categoriesToValidate = assignedJobCategories.size > 0
    ? assignedJobCategories
    : new Set(selectedIds.map((id) => categoryByKpiId.get(id) || 'OTHER'))
  const requiredTotals = Array.from(categoriesToValidate).flatMap((category) => (
    ['MANAGER', 'HR'].map((type) => ({
      category,
      type,
      total: weightageTotals.get(`${category}:${type}`) || 0,
      expected: type === 'MANAGER' ? 7500 : 2500,
    }))
  ))
  const allCategoryTotalsValid = requiredTotals.length > 0
    && requiredTotals.every(({ total, expected }) => total === expected)
  const missingKpiTypes = Array.from(assignedJobCategories).flatMap((category) => (
    ['MANAGER', 'HR']
      .filter((type) => !availableKpis.some((kpi) => (
        (kpi.jobCategory || 'OTHER') === category
        && (kpi.kpiType || 'MANAGER') === type
      )))
      .map((type) => ({ category, type }))
  ))

  function toggleKpi(kpi, checked) {
    setErrorMessage('')
    setSuccessMessage('')
    setSelection((current) => {
      const next = { ...current }
      const key = String(kpi.id)
      if (checked) {
        const existingWeightage = assignedByKpiId.get(key)?.weightage
        next[key] = {
          kpiId: kpi.id,
          weightage: existingWeightage != null
            ? String(existingWeightage)
            : kpi.defaultWeightage == null
              ? ''
              : String(kpi.defaultWeightage),
        }
      } else {
        delete next[key]
      }
      return next
    })
  }

  function updateWeightage(kpiId, weightage) {
    setErrorMessage('')
    setSuccessMessage('')
    setSelection((current) => ({
      ...current,
      [String(kpiId)]: { ...current[String(kpiId)], weightage },
    }))
  }

  async function saveAssignments(event) {
    event.preventDefault()
    if (!isEditable) {
      return
    }
    setErrorMessage('')
    setSuccessMessage('')

    if (selectedIds.length === 0) {
      setErrorMessage('Select at least one KPI before saving.')
      return
    }

    if (assignedJobCategories.size > 0 && selectedIds.some((id) => (
      !assignedJobCategories.has(categoryByKpiId.get(id) || 'OTHER')
    ))) {
      setErrorMessage('Choose KPIs that match the job categories selected for employees.')
      return
    }

    const inactiveSelection = selectedIds.find((id) => !availableByKpiId.has(id))
    if (inactiveSelection) {
      setErrorMessage('Remove currently assigned KPIs that are no longer active before saving.')
      return
    }

    if (!allWeightagesValid) {
      setErrorMessage(Object.values(weightageErrors).find(Boolean))
      return
    }
    if (!allCategoryTotalsValid) {
      setErrorMessage('Set manager KPI weights to 75% and HR KPI weights to 25% for each selected job category.')
      return
    }

    setIsSaving(true)
    try {
      const currentCycle = await getCycleById(cycleId)
      if (currentCycle.status !== 'DRAFT') {
        setErrorMessage('This cycle is no longer a draft and cannot be changed.')
        await onConflict()
        return
      }

      const kpis = selectedIds.map((id) => ({
        kpiId: selection[id].kpiId,
        weightage: Number(selection[id].weightage),
      }))
      await configureCycleKpis(cycleId, kpis)
      setSuccessMessage('Cycle KPI assignments saved successfully.')
      onSaved()
      // Refresh the publish summary immediately, so the Publish Cycle button
      // reflects the saved configuration without a page reload.
      onAssignmentsChanged?.()
    } catch (requestError) {
      setErrorMessage(getApiErrorMessage(requestError))
      if (requestError?.response?.status === 409) {
        await onConflict()
      }
    } finally {
      setIsSaving(false)
    }
  }

  return (
    <form className="cycle-kpi-editor" onSubmit={saveAssignments} noValidate>
      <div className="cycle-kpi-editor-heading">
        <h3>Manage cycle KPIs</h3>
        <p className="cycle-user-instructions">
          Choose KPIs for this cycle. Saving replaces the current selection.
        </p>
      </div>

      {errorMessage && <p className="management-message management-error" role="alert">{errorMessage}</p>}
      {successMessage && <p className="management-message management-success" role="status">{successMessage}</p>}
      {!isEditable && (
        <p className="management-message management-error" role="status">
          This cycle is no longer a draft. Assigned KPIs are read-only; your unsaved selection is preserved below.
        </p>
      )}

      {assignedJobCategories.size > 0 && (
        <p className="cycle-user-instructions">
          Only KPIs matching the employees&apos; saved job categories can be selected.
          Set manager KPI weights to 75% and HR KPI weights to 25% in each category.
        </p>
      )}

      {missingKpiTypes.map(({ category, type }) => (
        <p className="management-message management-error" key={`${category}:${type}`}>
          No {type === 'HR' ? 'HR-assessed' : 'manager-assessed'} KPI is available for{' '}
          {getJobCategoryLabel(category)}.{' '}
          <Link state={{ cycleId }} to={`/hr/kpis/new?jobCategory=${category}&kpiType=${type}`}>
            Add a {type === 'HR' ? 'HR' : 'manager'} KPI
          </Link>
        </p>
      ))}

      <ManagementRequestState
        error={activeKpiError}
        isLoading={activeKpiLoading}
        onRetry={retryActiveKpis}
      />
      {!activeKpiLoading && !activeKpiError && (
        options.length === 0
          ? <p className="management-empty">No active KPIs are available to assign.</p>
          : (
            <div className="cycle-kpi-options">
              {options.map((kpi) => {
                const key = String(kpi.id)
                const selected = selection[key] != null
                const isActive = availableByKpiId.has(key)
                const isRelevant = eligibleByKpiId.has(key)
                return (
                  <div className="cycle-kpi-option" key={key}>
                    <label className="cycle-kpi-choice">
                      <input
                        type="checkbox"
                        checked={selected}
                        disabled={!isEditable || isSaving || (!isRelevant && !selected)}
                        onChange={(event) => toggleKpi(kpi, event.target.checked)}
                      />
                      <span>
                        <strong>{kpi.name}</strong>
                        <small>{getJobCategoryLabel(kpi.jobCategory)}</small>
                        {kpi.category && <small>{kpi.category}</small>}
                        <small>{kpi.kpiType === 'HR' ? 'HR assessed' : 'Manager assessed'}</small>
                        {assignedByKpiId.has(key) && isActive && <small>Already assigned</small>}
                        {!isActive && <small className="cycle-kpi-inactive">Currently assigned; no longer active. Remove to update.</small>}
                        {!isRelevant && isActive && (
                          <small className="cycle-kpi-inactive">
                            Does not match an employee&apos;s saved job category. Remove it before saving.{' '}
                            <Link to={`/hr/kpis/${kpi.id}/edit`}>Edit KPI category</Link>
                          </small>
                        )}
                      </span>
                    </label>
                    {selected && (
                      <label className="cycle-weightage-field">
                        Weightage (%)
                        <input
                          type="text"
                          inputMode="decimal"
                          value={selection[key].weightage}
                          aria-label={`${kpi.name} weightage`}
                          aria-invalid={Boolean(weightageErrors[key])}
                          disabled={!isEditable || isSaving || !isActive}
                          onChange={(event) => updateWeightage(kpi.id, event.target.value)}
                        />
                        {weightageErrors[key] && <small className="field-error">{weightageErrors[key]}</small>}
                      </label>
                    )}
                  </div>
                )
              })}
            </div>
          )
      )}

      {selectedIds.length > 0 && (
        <div className="cycle-weightage-total" aria-live="polite">
          {requiredTotals.map(({ category, type, total, expected }) => (
            <div className="cycle-weightage-category-total" key={`${category}:${type}`}>
              <span>{getJobCategoryLabel(category)} — {type === 'HR' ? 'HR' : 'Manager'}: {(total / 100).toFixed(2)}%</span>
              <strong className={total === expected ? 'valid-total' : 'invalid-total'}>
                {total === expected ? `${expected / 100}% set` : `Must equal ${expected / 100}%`}
              </strong>
            </div>
          ))}
        </div>
      )}
      <div className="management-actions">
        <button
          className="primary-button"
          type="submit"
          disabled={!isEditable || isSaving || activeKpiLoading || Boolean(activeKpiError)}
        >
          {isSaving ? 'Saving…' : 'Save KPI assignments'}
        </button>
      </div>
    </form>
  )
}
