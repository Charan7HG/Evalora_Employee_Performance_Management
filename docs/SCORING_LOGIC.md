# Scoring logic

## Assessment groups

The backend calculates scores in `PerformanceScoreCalculator` from the KPI snapshots frozen at publication.
Self-ratings and comments provide context and carry no weight. Managers rate all KPIs. HR also rates the
HR-assessed ones.

| Group | Score for each KPI | Share of overall score |
| --- | --- | --- |
| Manager | Manager rating | 75% |
| HR | Arithmetic mean of manager and HR ratings | 25% |

## Calculation

New cycles require positive weights with up to two decimal places. For each job category, manager KPIs must
total 75 and HR KPIs 25. The service calculates each group mean as the sum of the scores multiplied by their
weights, divided by the group's weight total. It uses decimal arithmetic and rounds group means to four
decimal places. The overall score is the manager group mean multiplied by 0.75 plus the HR group mean
multiplied by 0.25, rounded to two decimal places with `HALF_UP`.

For example, a manager KPI rated 4 scores 4.00. An HR KPI rated 4 by the manager and 5 by HR scores 4.50.
With one KPI in each group, the overall score is 4.125, which rounds to **4.13**.

Historical snapshots with all weights absent use the arithmetic mean within each group. When only one group
exists in a historical review, its mean supplies the entire score. These compatibility rules do not allow HR
to create a new unweighted or single-group cycle.

### Rejected configurations

Finalization fails for an empty KPI set, mixed or partially missing weights,
zero or negative weights, weights above 100, or a weighted total other than
exactly 100.00. All rating and weight validation occurs before result
persistence.

## Grade scale

The grade is assigned from the overall score after its final two-decimal
rounding. Thresholds are inclusive floors:

| Overall score | Grade |
|---:|---|
| 4.50–5.00 | `OUTSTANDING` |
| 4.00–4.49 | `EXCELLENT` |
| 3.50–3.99 | `VERY_GOOD` |
| 3.00–3.49 | `GOOD` |
| 2.00–2.99 | `NEEDS_IMPROVEMENT` |
| 1.00–1.99 | `UNSATISFACTORY` |

## Persistence

The overall score, grade and calculation mode are written to
`performance_results`. Each KPI's frozen name/weight, submitted ratings and
exact per-KPI score are written to `performance_result_items`. After HR
finalization the result status is `DRAFT` and publication fields are `NULL`.
Phase 3I publication changes the result status and publication metadata only;
it never recalculates scores or changes result items. The Phase 3J employee
dashboard reads the persisted overall score only after publication and does
not calculate or expose a draft result. See
[Performance workflow](./PERFORMANCE_WORKFLOW.md) and
[database design](./DATABASE_DESIGN.md) for lifecycle and schema details.
