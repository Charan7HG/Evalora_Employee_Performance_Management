import { useCallback, useState } from 'react'
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import {
  createKpis,
  getKpiById,
  getKpis,
  updateKpi,
} from '../../api/kpiApi.js'
import { getApiErrorMessage } from '../../api/axiosInstance.js'
import ManagementRequestState from '../../components/ManagementRequestState.jsx'
import { useApiResource } from '../../hooks/useApiResource.js'
import {
  getJobCategoryLabel,
  KPI_JOB_CATEGORIES,
  KPI_SUGGESTIONS,
} from '../../data/kpiCategories.js'

const EMPTY_CUSTOM_KPI = {
  name: '',
  description: '',
  category: '',
  defaultWeightage: '',
  kpiType: 'MANAGER',
}

function validateKpi(form) {
  const name = form.name.trim()
  const category = form.category.trim()
  const weightage = form.defaultWeightage.trim()

  if (!name) {
    return 'Enter a KPI name.'
  }
  if (name.length > 150) {
    return 'KPI name must be 150 characters or less.'
  }
  if (category.length > 80) {
    return 'KPI group must be 80 characters or less.'
  }
  if (weightage && !validateWeightage(weightage)) {
    return ''
  }
  if (weightage) {
    return validateWeightage(weightage)
  }
  return ''
}

function validateWeightage(value) {
  if (!value || !/^\d+(?:\.\d{1,2})?$/.test(value)) {
    return 'Enter a weight greater than 0 and no greater than 100, with up to 2 decimal places.'
  }
  const parsed = Number(value)
  if (!Number.isFinite(parsed) || parsed <= 0 || parsed > 100) {
    return 'Enter a weight greater than 0 and no greater than 100.'
  }
  return ''
}

function weightageInCents(value) {
  if (!value || !/^\d+(?:\.\d{1,2})?$/.test(value)) {
    return 0
  }
  const [whole, fraction = ''] = value.split('.')
  return Number(whole) * 100 + Number(fraction.padEnd(2, '0'))
}

function validateBuilder(selectedKpis, jobCategory, existingKpis) {
  if (selectedKpis.length === 0) {
    return 'Choose at least one KPI.'
  }

  const names = selectedKpis.map((kpi) => kpi.name.trim().toLocaleLowerCase())
  if (new Set(names).size !== names.length) {
    return 'Remove duplicate KPI names before saving.'
  }
  if (selectedKpis.some((item) => existingKpis.some((existing) => (
    existing.active !== false
    && (existing.jobCategory || 'OTHER') === jobCategory
    && existing.name.trim().toLocaleLowerCase() === item.name.trim().toLocaleLowerCase()
  )))) {
    return 'This KPI already exists for the selected job category.'
  }

  for (const kpi of selectedKpis) {
    const weightError = validateWeightage(kpi.defaultWeightage)
    if (weightError) {
      return `${kpi.name}: ${weightError}`
    }
  }

  for (const [type, expected] of [['MANAGER', 7500], ['HR', 2500]]) {
    const existingTotal = existingKpis
      .filter((kpi) => (
        kpi.active !== false
        && (kpi.jobCategory || 'OTHER') === jobCategory
        && (kpi.kpiType || 'MANAGER') === type
      ))
      .reduce((sum, kpi) => sum + weightageInCents(String(kpi.defaultWeightage ?? '')), 0)
    const selectedTotal = selectedKpis
      .filter((kpi) => kpi.kpiType === type)
      .reduce((sum, kpi) => sum + weightageInCents(kpi.defaultWeightage), 0)
    const actual = existingTotal + selectedTotal
    if (actual !== expected) {
      return `${getJobCategoryLabel(jobCategory)} ${type === 'HR' ? 'HR' : 'manager'} KPI weights must total ${expected / 100}%. Current total: ${(actual / 100).toFixed(2)}%.`
    }
  }
  return ''
}

function makePayload(form) {
  const weightage = form.defaultWeightage.trim()
  return {
    name: form.name.trim(),
    description: form.description.trim() || null,
    category: form.category.trim() || null,
    jobCategory: form.jobCategory,
    defaultWeightage: weightage ? Number(weightage) : null,
    kpiType: form.kpiType,
  }
}

export default function KpiFormPage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const isEditing = Boolean(id)
  const requestedCategory = searchParams.get('jobCategory')
  const initialJobCategory = KPI_JOB_CATEGORIES.some((category) => category.value === requestedCategory)
    ? requestedCategory
    : 'OTHER'
  const requestedType = searchParams.get('kpiType')
  const initialKpiType = requestedType === 'HR' ? 'HR' : 'MANAGER'
  const loader = useCallback(
    () => (isEditing ? getKpiById(id) : getKpis(true)),
    [id, isEditing],
  )
  const {
    data: kpi,
    error: loadError,
    isLoading,
    retry,
  } = useApiResource(loader, `kpi-form:${id || 'new'}`)

  if (isEditing && (isLoading || loadError || !kpi)) {
    return (
      <section aria-labelledby="kpi-form-title">
        <div className="management-page-heading">
          <div>
            <p className="dashboard-eyebrow">HR workspace</p>
            <h1 id="kpi-form-title">Edit KPI</h1>
          </div>
          <Link className="secondary-button button-link" to={`/hr/kpis/${id}`}>
            Cancel
          </Link>
        </div>
        <ManagementRequestState error={loadError} isLoading={isLoading} onRetry={retry} />
      </section>
    )
  }

  if (!isEditing && (isLoading || loadError || !Array.isArray(kpi))) {
    return (
      <section aria-labelledby="kpi-form-title">
        <div className="management-page-heading">
          <div>
            <p className="dashboard-eyebrow">HR workspace</p>
            <h1 id="kpi-form-title">Build KPIs</h1>
          </div>
          <Link className="secondary-button button-link" to="/hr/kpis">Cancel</Link>
        </div>
        <ManagementRequestState error={loadError} isLoading={isLoading} onRetry={retry} />
      </section>
    )
  }

  return (
    <KpiEditor
      key={id || 'new'}
      id={id}
      kpi={isEditing ? kpi : null}
      existingKpis={isEditing ? [] : kpi}
      initialJobCategory={initialJobCategory}
      initialKpiType={initialKpiType}
    />
  )
}

function KpiEditor({ id, kpi, existingKpis, initialJobCategory, initialKpiType }) {
  const navigate = useNavigate()
  const { state } = useLocation()
  const cycleId = state?.cycleId
  const returnToCycle = /^\d+$/.test(cycleId)
  const isEditing = Boolean(id)
  const [form, setForm] = useState(() => (kpi ? {
    name: kpi.name || '',
    description: kpi.description || '',
    category: kpi.category || '',
    jobCategory: kpi.jobCategory || 'OTHER',
    defaultWeightage: kpi.defaultWeightage == null ? '' : String(kpi.defaultWeightage),
    kpiType: kpi.kpiType === 'HR' ? 'HR' : 'MANAGER',
  } : {
    name: '',
    description: '',
    category: '',
    jobCategory: initialJobCategory,
    defaultWeightage: '',
    kpiType: initialKpiType,
  }))
  const [selectedKpis, setSelectedKpis] = useState([])
  const [customKpi, setCustomKpi] = useState(() => ({
    ...EMPTY_CUSTOM_KPI,
    kpiType: initialKpiType,
  }))
  const [customOpen, setCustomOpen] = useState(false)
  const [isSaving, setIsSaving] = useState(false)
  const [errorMessage, setErrorMessage] = useState('')

  function updateField(event) {
    const { name, value } = event.target
    setForm((current) => ({ ...current, [name]: value }))
  }

  function updateCustomField(event) {
    const { name, value } = event.target
    setCustomKpi((current) => ({ ...current, [name]: value }))
  }

  function toggleSuggestion(name) {
    setErrorMessage('')
    setSelectedKpis((current) => {
      const alreadySelected = current.some((item) => item.name === name)
      if (alreadySelected) {
        return current.filter((item) => item.name !== name)
      }
      return [...current, {
        name,
        description: '',
        category: '',
        jobCategory: form.jobCategory,
        defaultWeightage: '',
        kpiType: 'MANAGER',
      }]
    })
  }

  function addCustomKpi(event) {
    event.preventDefault()
    setErrorMessage('')
    const name = customKpi.name.trim()
    const fieldError = validateKpi({ ...customKpi, name })
    if (fieldError) {
      setErrorMessage(fieldError)
      return
    }
    if (selectedKpis.some((item) => item.name.toLocaleLowerCase() === name.toLocaleLowerCase())) {
      setErrorMessage('That KPI is already in your selection.')
      return
    }

    setSelectedKpis((current) => [...current, {
      ...customKpi,
      name,
      description: customKpi.description.trim(),
      category: customKpi.category.trim(),
      jobCategory: form.jobCategory,
    }])
    setCustomKpi({ ...EMPTY_CUSTOM_KPI, kpiType: initialKpiType })
    setCustomOpen(false)
  }

  function updateSelectedKpi(name, field, value) {
    setErrorMessage('')
    setSelectedKpis((current) => current.map((item) => (
      item.name === name ? { ...item, [field]: value } : item
    )))
  }

  function removeSelectedKpi(name) {
    setSelectedKpis((current) => current.filter((item) => item.name !== name))
    setErrorMessage('')
  }

  async function handleSubmit(event) {
    event.preventDefault()
    setErrorMessage('')
    const validationMessage = isEditing
      ? validateKpi(form)
      : validateBuilder(selectedKpis, form.jobCategory, existingKpis)
    if (validationMessage) {
      setErrorMessage(validationMessage)
      return
    }

    setIsSaving(true)
    try {
      if (isEditing) {
        await updateKpi(id, makePayload(form))
        navigate(`/hr/kpis/${id}`, {
          replace: true,
          state: { successMessage: 'KPI updated successfully.' },
        })
      } else {
        const savedKpis = await createKpis(selectedKpis.map((item) => ({
          ...item,
          name: item.name.trim(),
          description: item.description.trim() || null,
          category: item.category.trim() || null,
          defaultWeightage: Number(item.defaultWeightage),
          jobCategory: form.jobCategory,
        })))
        navigate(returnToCycle ? '/hr/cycles/' + cycleId : '/hr/kpis', {
          replace: true,
          state: { openKpis: returnToCycle, successMessage: `${savedKpis.length} KPIs created successfully.` },
        })
      }
    } catch (requestError) {
      setErrorMessage(getApiErrorMessage(requestError))
    } finally {
      setIsSaving(false)
    }
  }

  const allSuggestions = KPI_SUGGESTIONS[form.jobCategory] || []
  const suggestions = allSuggestions.filter((name) => !existingKpis.some((item) => (
    item.active !== false
    && (item.jobCategory || 'OTHER') === form.jobCategory
    && item.name.trim().toLocaleLowerCase() === name.toLocaleLowerCase()
  )))
  const existingCategoryKpis = existingKpis.filter((item) => (
    item.active !== false && (item.jobCategory || 'OTHER') === form.jobCategory
  ))
  const categoryTotals = ['MANAGER', 'HR'].map((type) => {
    const existingTotal = existingCategoryKpis
      .filter((item) => (item.kpiType || 'MANAGER') === type)
      .reduce((sum, item) => sum + weightageInCents(String(item.defaultWeightage ?? '')), 0)
    const selectedTotal = selectedKpis
      .filter((item) => item.kpiType === type)
      .reduce((sum, item) => sum + weightageInCents(item.defaultWeightage), 0)
    return {
      type,
      total: existingTotal + selectedTotal,
      target: type === 'MANAGER' ? 7500 : 2500,
    }
  })

  return (
    <section aria-labelledby="kpi-form-title">
      <div className="management-page-heading">
        <div>
          <p className="dashboard-eyebrow">HR workspace</p>
          <h1 id="kpi-form-title">{isEditing ? 'Edit KPI' : 'Build KPIs'}</h1>
        </div>
        <Link className="secondary-button button-link" to={isEditing ? `/hr/kpis/${id}` : '/hr/kpis'}>
          Cancel
        </Link>
      </div>

      <form className="staff-form kpi-form" onSubmit={handleSubmit} noValidate>
        {errorMessage && (
          <p className="management-message management-error" role="alert">{errorMessage}</p>
        )}

        <label className="kpi-job-category-field">
          Job category
          <select
            name="jobCategory"
            value={form.jobCategory}
            onChange={(event) => {
              updateField(event)
              setSelectedKpis([])
              setErrorMessage('')
            }}
          >
            {KPI_JOB_CATEGORIES.map((category) => (
              <option key={category.value} value={category.value}>{category.label}</option>
            ))}
          </select>
        </label>

        {isEditing ? (
          <div className="kpi-form-fields">
            <label>
              <span>KPI name <span className="required-mark" aria-hidden="true">*</span></span>
              <input
                name="name"
                value={form.name}
                onChange={updateField}
                maxLength={150}
                required
              />
            </label>
            <label>
              KPI group (optional)
              <input
                name="category"
                value={form.category}
                onChange={updateField}
                maxLength={80}
              />
            </label>
            <label>
              Assessment type
              <select name="kpiType" value={form.kpiType} onChange={updateField}>
                <option value="MANAGER">Manager assessed — part of the 75% manager score</option>
                <option value="HR">HR assessed — part of the 25% HR score</option>
              </select>
            </label>
            <label>
              Description
              <textarea
                name="description"
                value={form.description}
                onChange={updateField}
                rows={5}
              />
            </label>
            <label>
              Default weight (optional)
              <div className="weightage-input">
                <input
                  name="defaultWeightage"
                  type="number"
                  min="0.01"
                  max="100"
                  step="0.01"
                  value={form.defaultWeightage}
                  onChange={updateField}
                  inputMode="decimal"
                />
                <span>%</span>
              </div>
            </label>
            <AssessmentTypeNotice />
          </div>
        ) : (
          <>
            <p className="kpi-builder-instructions">
              Choose a job category, then select the KPIs for that type of work.
              You can add your own KPI if the suggestions do not fit.
            </p>
            <section className="kpi-suggestion-section" aria-labelledby="kpi-suggestions-title">
              <div className="kpi-builder-section-heading">
                <div>
                  <h2 id="kpi-suggestions-title">
                    Suggested KPIs for {getJobCategoryLabel(form.jobCategory)}
                  </h2>
                  <p>Select one or more suggestions. You can remove them before saving.</p>
                </div>
              </div>
              {suggestions.length > 0 ? (
                <div className="kpi-suggestion-list">
                  {suggestions.map((name) => {
                    const selected = selectedKpis.some((item) => item.name === name)
                    return (
                      <button
                        key={name}
                        className={`kpi-suggestion${selected ? ' kpi-suggestion-selected' : ''}`}
                        type="button"
                        aria-pressed={selected}
                        onClick={() => toggleSuggestion(name)}
                      >
                        <span aria-hidden="true">{selected ? '✓' : '+'}</span>
                        {name}
                      </button>
                    )
                  })}
                </div>
              ) : (
                <p className="management-empty">
                  {allSuggestions.length === 0
                    ? 'No suggestions for this category yet. Add a custom KPI below.'
                    : 'All suggested KPIs are already in the catalogue. You can add a custom KPI below.'}
                </p>
              )}
            </section>
            <div className="kpi-builder-total" aria-live="polite">
              <p>
                For {getJobCategoryLabel(form.jobCategory)}, the manager group must total 75%
                and the HR group must total 25%. Totals include existing active KPIs.
              </p>
              {categoryTotals.map(({ type, total, target }) => (
                <strong
                  className={total === target ? 'valid-total' : 'invalid-total'}
                  key={type}
                >
                  {type === 'HR' ? 'HR' : 'Manager'}: {(total / 100).toFixed(2)}% / {target / 100}%
                </strong>
              ))}
            </div>

            <div className="kpi-custom-action">
              <button
                className="secondary-button"
                type="button"
                aria-expanded={customOpen}
                onClick={() => setCustomOpen((open) => !open)}
              >
                {customOpen ? 'Close custom KPI form' : '+ Add Custom KPI'}
              </button>
            </div>

            {customOpen && (
              <section className="kpi-custom-form" aria-labelledby="custom-kpi-title">
                <h2 id="custom-kpi-title">Add a custom KPI</h2>
                <p>This KPI will be added to {getJobCategoryLabel(form.jobCategory)}.</p>
                <div className="kpi-form-fields">
                  <label>
                    <span>KPI name <span className="required-mark" aria-hidden="true">*</span></span>
                    <input
                      name="name"
                      value={customKpi.name}
                      onChange={updateCustomField}
                      maxLength={150}
                    />
                  </label>
                  <label>
                    KPI group (optional)
                    <input
                      name="category"
                      value={customKpi.category}
                      onChange={updateCustomField}
                      maxLength={80}
                    />
                  </label>
                  <label>
                    Description
                    <textarea
                      name="description"
                      value={customKpi.description}
                      onChange={updateCustomField}
                      rows={3}
                    />
                  </label>
                  <label>
                    Assessment type
                    <select
                      name="kpiType"
                      value={customKpi.kpiType}
                      onChange={updateCustomField}
                    >
                      <option value="MANAGER">Manager assessed — part of the 75% manager score</option>
                      <option value="HR">HR assessed — part of the 25% HR score</option>
                    </select>
                  </label>
                  <label>
                    <span>Default weight (%) <span className="required-mark" aria-hidden="true">*</span></span>
                    <input
                      name="defaultWeightage"
                      type="number"
                      min="0.01"
                      max="100"
                      step="0.01"
                      value={customKpi.defaultWeightage}
                      onChange={updateCustomField}
                      inputMode="decimal"
                    />
                  </label>
                </div>
                <button className="secondary-button" type="button" onClick={addCustomKpi}>
                  Add to selection
                </button>
              </section>
            )}

            {selectedKpis.length > 0 && (
              <section className="kpi-selected-section" aria-labelledby="selected-kpis-title">
                <div className="kpi-builder-section-heading">
                  <div>
                    <h2 id="selected-kpis-title">Selected KPIs ({selectedKpis.length})</h2>
                    <p>Set each weight so this job category totals 75% for managers and 25% for HR.</p>
                  </div>
                </div>
                <div className="kpi-selected-list">
                  {selectedKpis.map((item) => (
                    <div className="kpi-selected-item" key={item.name}>
                      <div className="kpi-selected-name">
                        <strong>{item.name}</strong>
                        <button
                          className="table-action-danger"
                          type="button"
                          aria-label={`Remove ${item.name}`}
                          onClick={() => removeSelectedKpi(item.name)}
                        >
                          Remove
                        </button>
                      </div>
                      <label>
                        Assessment type
                        <select
                          value={item.kpiType}
                          onChange={(event) => updateSelectedKpi(item.name, 'kpiType', event.target.value)}
                        >
                          <option value="MANAGER">Manager assessed — 75% score category</option>
                          <option value="HR">HR assessed — 25% score category</option>
                        </select>
                      </label>
                      <label>
                        Weight (%)
                        <input
                          type="text"
                          inputMode="decimal"
                          value={item.defaultWeightage}
                          aria-label={`${item.name} weight`}
                          onChange={(event) => updateSelectedKpi(
                            item.name,
                            'defaultWeightage',
                            event.target.value,
                          )}
                        />
                      </label>
                    </div>
                  ))}
                </div>
                <p className="field-hint">
                  These weights set how much each KPI counts within its assessment group.
                  Manager scores make up 75% and HR scores make up 25% of the final result.
                  Employee self-ratings are not scored.
                </p>
              </section>
            )}
          </>
        )}

        <div className="management-actions">
          <button className="primary-button" type="submit" disabled={isSaving}>
            {isSaving ? 'Saving…' : isEditing ? 'Save changes' : 'Create selected KPIs'}
          </button>
        </div>
      </form>
    </section>
  )
}

function AssessmentTypeNotice() {
  return (
    <span className="assessment-type-info" role="note">
      Managers and HR each rate only their own KPIs. Manager
      KPIs make up 75% of the final score, and HR KPIs make up 25%. Employee
      self-ratings are not scored.
    </span>
  )
}
