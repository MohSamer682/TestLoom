import { coverageText, percent, plural } from '../lib/format'
import type { CoverageReport, Ratio } from '../types'

/** A short bar of how many coverage items have a test; amber until every one does. */
export function Weave({ items }: { items: { covered: boolean }[] }) {
  if (items.length === 0) return <span className="weave-text">Not designed yet</span>
  const covered = items.filter((item) => item.covered).length
  return (
    <span className="weave-wrap">
      <span className={`weave${covered < items.length ? ' partial' : ''}`} aria-hidden="true">
        <span style={{ width: `${(covered / items.length) * 100}%` }} />
      </span>
      <span className="weave-text">
        {covered} of {items.length}<span className="visually-hidden"> coverage items covered</span>
      </span>
    </span>
  )
}

export function Meter({ label, ratio }: { label: string; ratio: Ratio }) {
  const value = percent(ratio)
  return (
    <div className="meter">
      <div className="spread small">
        <span>{label}</span>
        <span className="soft">{coverageText(ratio)}</span>
      </div>
      {value !== null && (
        <div className="meter-track" role="progressbar" aria-label={label}
          aria-valuenow={value} aria-valuemin={0} aria-valuemax={100}>
          <div className={`meter-fill${value < 100 ? ' partial' : ''}`} style={{ width: `${value}%` }} />
        </div>
      )}
    </div>
  )
}

/** Requirements down, test cases across. A square marks a test that covers the requirement. */
export function TraceMatrix({ report }: { report: CoverageReport }) {
  const columns = report.testCaseCodes
  return (
    <div className="matrix-wrap" tabIndex={0} role="group" aria-label="Traceability matrix, scrollable">
      <table className="matrix">
        <thead>
          <tr>
            <th className="matrix-corner" scope="col">Requirement</th>
            {columns.map((code) => <th key={code} scope="col"><span>{code}</span></th>)}
            <th scope="col"><span className="visually-hidden">Tests</span></th>
          </tr>
        </thead>
        <tbody>
          {report.matrix.map((row) => {
            const linked = new Set(row.testCaseCodes)
            return (
              <tr key={row.code} className={linked.size ? undefined : 'uncovered'}>
                <th scope="row" title={row.title}>
                  <span className="code-id">{row.code}</span> {row.title}
                </th>
                {columns.map((code) => (
                  <td key={code} className={linked.has(code) ? 'hit' : undefined}>
                    {linked.has(code) && <span className="visually-hidden">Covered by {code}</span>}
                  </td>
                ))}
                <td className="matrix-total">
                  {linked.size
                    ? <span className="soft">{plural(linked.size, 'test')}</span>
                    : <span className="badge badge-gap">No test</span>}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
