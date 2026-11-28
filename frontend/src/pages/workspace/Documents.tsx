import { useRef, useState, type DragEvent, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { api } from '../../api'
import { formatDate } from '../../lib/format'
import { keys, useDocuments, useRequirements } from '../../lib/queries'
import type { DocumentInfo, DocumentKind } from '../../types'
import { ClipboardPaste, Trash2, Upload as UploadIcon } from 'lucide-react'
import { ErrorNotice, Field, Skeleton } from '../../components/ui'
import { RunLauncher } from '../../components/RunLauncher'
import type { StationProps } from './Workspace'

const kindLabels: Record<DocumentKind, string> = { SRS: 'SRS', USER_STORIES: 'User stories', OTHER: 'Other specification' }
const MAX_BYTES = 15 * 1024 * 1024

export function DocumentsStation({ projectId, runs }: StationProps) {
  const documents = useDocuments(projectId)
  const requirements = useRequirements(projectId)
  const queryClient = useQueryClient()
  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: keys.documents(projectId) })
    queryClient.invalidateQueries({ queryKey: keys.projects })
  }
  const remove = useMutation({
    mutationFn: (id: string) => api(`/documents/${id}`, { method: 'DELETE' }),
    onSuccess: refresh,
  })

  const analysed = !!requirements.data?.length
  return (
    <>
      <div className="page-head">
        <h1>Documents</h1>
        <p>
          Upload the SRS, user stories or any other specification of this system. TestLoom reads PDF,
          Word, Markdown and plain text files up to 15 MB each. A scanned PDF needs OCR first.
        </p>
      </div>

      <Upload projectId={projectId} onDone={refresh} />

      <ErrorNotice error={documents.error ?? remove.error} />
      {documents.isPending && <Skeleton rows={2} label="Loading documents" />}
      {!!documents.data?.length && (
        <ul className="sheet rows">
          {documents.data.map((doc: DocumentInfo) => (
            <li key={doc.id} className="row cols-project">
              <span className="row-title">{doc.filename}</span>
              <span className="soft small">
                {kindLabels[doc.kind]}, {doc.charCount.toLocaleString('en')} characters, added {formatDate(doc.createdAt)}
              </span>
              <button className="btn btn-quiet btn-small btn-danger" disabled={remove.isPending}
                onClick={() => remove.mutate(doc.id)}>
                <Trash2 className="icon" aria-hidden="true" />Remove<span className="visually-hidden"> {doc.filename}</span>
              </button>
            </li>
          ))}
        </ul>
      )}

      <section className="sheet sheet-pad stack">
        <div className="prose stack-tight">
          <h2>{analysed ? 'Analyse again' : 'Analyse the documents'}</h2>
          <p className="soft">
            {analysed
              ? <>This replaces the current requirements and every test case built from them. To keep them,
                  go to <Link to={`/projects/${projectId}/requirements`}>Requirements</Link> instead.</>
              : 'TestLoom splits the documents into numbered requirements, classifies each one, and lists anything ambiguous, contradictory or not testable. You review the result before any test is designed.'}
          </p>
        </div>
        <RunLauncher projectId={projectId} label={analysed ? 'Replace and analyse again' : 'Analyse documents'}
          request={{ kind: 'ANALYSE', replace: analysed }} busy={runs.active} onStarted={runs.setRun}
          blocked={documents.data?.length ? undefined : 'Upload a document first.'} />
      </section>
    </>
  )
}

function Upload({ projectId, onDone }: { projectId: string; onDone: () => void }) {
  const [kind, setKind] = useState<DocumentKind>('SRS')
  const [over, setOver] = useState(false)
  const [pasting, setPasting] = useState(false)
  const [title, setTitle] = useState('')
  const [text, setText] = useState('')
  const [tooLarge, setTooLarge] = useState('')
  const input = useRef<HTMLInputElement>(null)

  const upload = useMutation({
    mutationFn: async (files: File[]) => {
      // One request per file so a single bad file does not hide which ones were accepted.
      for (const file of files) {
        const body = new FormData()
        body.append('file', file)
        body.append('kind', kind)
        await api(`/projects/${projectId}/documents`, { method: 'POST', body })
      }
    },
    onSettled: onDone,
  })
  const paste = useMutation({
    mutationFn: () => api(`/projects/${projectId}/documents/text`, { method: 'POST', json: { title, kind, text } }),
    onSuccess: () => { setTitle(''); setText(''); setPasting(false); onDone() },
  })

  function send(list: FileList | null) {
    const files = Array.from(list ?? [])
    const big = files.find((file) => file.size > MAX_BYTES)
    setTooLarge(big ? `${big.name} is larger than 15 MB. Split it or paste the relevant sections as text.` : '')
    if (!big && files.length) upload.mutate(files)
  }
  function onDrop(event: DragEvent) {
    event.preventDefault()
    setOver(false)
    send(event.dataTransfer.files)
  }
  function onPaste(event: FormEvent) {
    event.preventDefault()
    paste.mutate()
  }

  return (
    <section className="stack" aria-label="Add documents">
      <div className={`dropzone${over ? ' over' : ''}`} onDrop={onDrop}
        onDragOver={(e) => { e.preventDefault(); setOver(true) }} onDragLeave={() => setOver(false)}>
        <div className="form-actions">
          <button className="btn" onClick={() => input.current?.click()} disabled={upload.isPending} aria-busy={upload.isPending}>
            <UploadIcon className="icon" aria-hidden="true" />
            {upload.isPending ? 'Uploading' : 'Choose files'}
          </button>
          <label className="cluster small soft" htmlFor="doc-kind">
            Document type
            <select id="doc-kind" className="select" style={{ width: 'auto' }} value={kind}
              onChange={(e) => setKind(e.target.value as DocumentKind)}>
              {Object.entries(kindLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
            </select>
          </label>
          <button className="btn btn-quiet" onClick={() => setPasting((open) => !open)} aria-expanded={pasting}>
            <ClipboardPaste className="icon" aria-hidden="true" />
            Paste text instead
          </button>
        </div>
        <p className="small soft">Or drop files here.</p>
        <input ref={input} type="file" hidden multiple accept=".pdf,.docx,.md,.txt"
          aria-label="Choose files to upload" onChange={(e) => { send(e.target.files); e.target.value = '' }} />
      </div>
      {tooLarge && <ErrorNotice error={new Error(tooLarge)} />}
      <ErrorNotice error={upload.error} title="A file was not added." />

      {pasting && (
        <form className="sheet sheet-pad stack" onSubmit={onPaste}>
          <Field label="Title" htmlFor="paste-title">
            <input id="paste-title" className="input" value={title} required maxLength={160}
              onChange={(e) => setTitle(e.target.value)} />
          </Field>
          <Field label="Text" htmlFor="paste-text" hint="User stories, acceptance criteria or sections of a specification.">
            <textarea id="paste-text" className="textarea" style={{ minHeight: 200 }} value={text} required
              onChange={(e) => setText(e.target.value)} />
          </Field>
          <ErrorNotice error={paste.error} />
          <div className="form-actions">
            <button className="btn btn-primary" disabled={paste.isPending}>Add as document</button>
            <button type="button" className="btn btn-quiet" onClick={() => setPasting(false)}>Cancel</button>
          </div>
        </form>
      )}
    </section>
  )
}
