import { useState } from 'react'
import { Link } from 'react-router-dom'
import { formatDate, frameworkLabel, plural } from '../../lib/format'
import { useBundle, useBundles, useTestCases } from '../../lib/queries'
import type { Bundle, Framework } from '../../types'
import { Download } from 'lucide-react'
import { ErrorNotice, Notice, Skeleton } from '../../components/ui'
import { RunLauncher } from '../../components/RunLauncher'
import type { StationProps } from './Workspace'

const frameworks: { value: Framework; detail: string }[] = [
  { value: 'SELENIUM_JAVA', detail: 'Maven project with page objects, flows, a single driver per thread, TestNG data providers and a GitHub Actions workflow.' },
  { value: 'CYPRESS_TS', detail: 'Cypress project with page objects, flows, fixtures for test data and a GitHub Actions workflow.' },
]

export function AutomationStation({ projectId, runs }: StationProps) {
  const testCases = useTestCases(projectId)
  const bundles = useBundles(projectId)
  const [framework, setFramework] = useState<Framework>('SELENIUM_JAVA')
  const [picked, setPicked] = useState<string | null>(null)

  if (testCases.isPending || bundles.isPending) return <Skeleton rows={3} label="Loading automation projects" />
  if (testCases.isError || bundles.isError) return <ErrorNotice error={testCases.error ?? bundles.error} />

  const usable = testCases.data.filter((t) => t.status !== 'REJECTED')
  const candidates = usable.filter((t) => t.automationCandidate)
  const selectedId = bundles.data.some((b) => b.id === picked) ? picked! : bundles.data[0]?.id

  return (
    <>
      <div className="page-head">
        <h1>Automation</h1>
        <p>
          TestLoom turns the test cases marked as good automation candidates into a ready-to-open project.
          The framework files come from fixed templates that follow the ISTQB test automation layers:
          test scripts call business logic (flows and page objects), which calls the core library.
        </p>
      </div>

      <section className="sheet sheet-pad stack">
        <h2>Generate a project</h2>
        <fieldset className="choice-row" style={{ border: 0, padding: 0, margin: 0 }}>
          <legend className="visually-hidden">Framework</legend>
          {frameworks.map(({ value, detail }) => (
            <label key={value} className="choice">
              <input type="radio" name="framework" value={value} checked={framework === value} onChange={() => setFramework(value)} />
              <span className="stack-tight">
                <strong>{frameworkLabel(value)}</strong>
                <span className="small soft">{detail}</span>
              </span>
            </label>
          ))}
        </fieldset>
        <p className="small soft">
          {candidates.length} of {plural(usable.length, 'test case')} {candidates.length === 1 ? 'is' : 'are'} marked
          as automation candidates. Change that on the <Link to={`/projects/${projectId}/tests`}>Test cases</Link> step.
        </p>
        <RunLauncher projectId={projectId} label={`Generate ${frameworkLabel(framework)} project`}
          request={{ kind: 'AUTOMATE', framework }} busy={runs.active} onStarted={runs.setRun}
          blocked={candidates.length === 0 ? 'No test case is marked as an automation candidate yet.' : undefined} />
      </section>

      {bundles.data.length > 0 && (
        <section className="sheet">
          <div className="sheet-head">
            <h2>Generated projects</h2>
            <label className="cluster small soft" htmlFor="bundle-pick">
              Showing
              <select id="bundle-pick" className="select" style={{ width: 'auto' }} value={selectedId}
                onChange={(e) => setPicked(e.target.value)}>
                {bundles.data.map((b) => (
                  <option key={b.id} value={b.id}>{frameworkLabel(b.framework)}, {formatDate(b.createdAt)}</option>
                ))}
              </select>
            </label>
          </div>
          <BundleView id={selectedId} />
        </section>
      )}
    </>
  )
}

function BundleView({ id }: { id: string | undefined }) {
  const bundle = useBundle(id)
  const [path, setPath] = useState<string | null>(null)

  if (bundle.isPending) return <div className="sheet-pad"><Skeleton rows={4} label="Loading files" /></div>
  if (bundle.isError) return <div className="sheet-pad"><ErrorNotice error={bundle.error} /></div>

  const data: Bundle = bundle.data
  const generated = data.files.filter((f) => f.generated)
  const template = data.files.filter((f) => !f.generated)
  const file = data.files.find((f) => f.path === path) ?? generated[0] ?? data.files[0]

  return (
    <>
      <div className="sheet-pad stack">
        <div className="spread">
          <p className="small soft">
            {plural(data.fileCount, 'file')}, automating {plural(data.automatedCaseCodes.length, 'test case')}:{' '}
            {data.automatedCaseCodes.join(', ')}
          </p>
          <a className="btn btn-primary btn-small" href={`/api/bundles/${data.id}/download`} download><Download className="icon" aria-hidden="true" />Download zip</a>
        </div>
        <Notice tone="gap" title="Check the locators before you run this.">
          TestLoom has not seen your application's pages. Locators are inferred from the requirements and
          from what you wrote about the application, and each one is marked for you to verify.
        </Notice>
        {data.warnings.length > 0 && (
          <Notice tone="bad" title={`${plural(data.warnings.length, 'check')} did not pass. Fix these before relying on the code.`}>
            <ul className="bullets">{data.warnings.map((warning, index) => <li key={index} className="break">{warning}</li>)}</ul>
          </Notice>
        )}
      </div>
      <div className="split" style={{ borderTop: '1px solid var(--line)' }}>
        <nav className="split-side" aria-label="Files">
          <FileGroup title="Written for these tests" files={generated} current={file?.path} onPick={setPath} />
          <FileGroup title="From the framework template" files={template} current={file?.path} onPick={setPath} />
        </nav>
        {file && (
          <div style={{ minWidth: 0 }}>
            <p className="small soft break code-path">{file.path}</p>
            <pre className="code" tabIndex={0}><code>{file.content}</code></pre>
          </div>
        )}
      </div>
    </>
  )
}

function FileGroup({ title, files, current, onPick }: {
  title: string; files: Bundle['files']; current: string | undefined; onPick: (path: string) => void
}) {
  if (files.length === 0) return null
  return (
    <>
      <span className="side-group">{title}</span>
      {files.map((file) => (
        <button key={file.path} className="side-item" aria-current={file.path === current} title={file.path}
          onClick={() => onPick(file.path)}>
          {file.path.split('/').pop()}
        </button>
      ))}
    </>
  )
}
