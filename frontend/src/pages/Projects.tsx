import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { api } from '../api'
import { formatDate } from '../lib/format'
import { keys, useProjects } from '../lib/queries'
import type { Project } from '../types'
import { Plus, Trash2 } from 'lucide-react'
import { ConfirmDialog, Empty, ErrorNotice, Field, Skeleton } from '../components/ui'

export function ProjectsPage() {
  const projects = useProjects()
  const [creating, setCreating] = useState(false)
  const [toDelete, setToDelete] = useState<Project | null>(null)
  const queryClient = useQueryClient()

  const remove = useMutation({
    mutationFn: (id: string) => api(`/projects/${id}`, { method: 'DELETE' }),
    onSuccess: () => {
      toast.success(`Deleted ${toDelete?.name ?? 'the project'}`)
      setToDelete(null)
      return queryClient.invalidateQueries({ queryKey: keys.projects })
    },
  })

  return (
    <main className="page" id="main" tabIndex={-1}>
      <div className="page-head spread">
        <div>
          <h1>Projects</h1>
          <p>One project per system under test: its test basis and everything designed from it.</p>
        </div>
        {!creating && <button className="btn btn-primary" onClick={() => setCreating(true)}><Plus className="icon" aria-hidden="true" />New project</button>}
      </div>

      <div className="stack">
        {creating && <NewProject onClose={() => setCreating(false)} />}
        <ErrorNotice error={projects.error ?? remove.error} />
        {projects.isPending && <Skeleton rows={3} label="Loading projects" />}
        {projects.data?.length === 0 && !creating && (
          <div className="sheet">
            <Empty title="No projects yet"
              action={<button className="btn btn-primary" onClick={() => setCreating(true)}><Plus className="icon" aria-hidden="true" />New project</button>}>
              A project holds one system's documents and everything generated from them. Create one,
              then upload its SRS or user stories.
            </Empty>
          </div>
        )}
        {!!projects.data?.length && (
          <ul className="sheet rows">
            {projects.data.map((project) => (
              <li key={project.id} className="row cols-project">
                <Link to={`/projects/${project.id}/documents`} className="row-link stack-tight">
                  <span className="row-title">{project.name}</span>
                  {project.description && <span className="soft small break">{project.description}</span>}
                  <span className="soft small">Created {formatDate(project.createdAt)}</span>
                </Link>
                <dl className="project-counts">
                  <div><dt>Documents</dt><dd>{project.counts.documents}</dd></div>
                  <div><dt>Requirements</dt><dd>{project.counts.requirements}</dd></div>
                  <div><dt>Test cases</dt><dd>{project.counts.testCases}</dd></div>
                </dl>
                <button className="btn btn-quiet btn-small btn-danger" onClick={() => setToDelete(project)}>
                  <Trash2 className="icon" aria-hidden="true" />Delete<span className="visually-hidden"> {project.name}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>

      <ConfirmDialog open={!!toDelete} title={`Delete ${toDelete?.name ?? 'project'}?`}
        body="Its documents, requirements, test cases and automation projects are removed for good."
        confirmLabel="Delete project" busy={remove.isPending}
        onConfirm={() => toDelete && remove.mutate(toDelete.id)} onCancel={() => setToDelete(null)} />
    </main>
  )
}

function NewProject({ onClose }: { onClose: () => void }) {
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [sutNotes, setSutNotes] = useState('')
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  const create = useMutation({
    mutationFn: () => api<Project>('/projects', { method: 'POST', json: { name: name.trim(), description, sutNotes } }),
    onSuccess: async (project) => {
      toast.success(`Created ${project.name}`)
      await queryClient.invalidateQueries({ queryKey: keys.projects })
      navigate(`/projects/${project.id}/documents`)
    },
  })

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    if (name.trim()) create.mutate()
  }

  return (
    <form className="sheet sheet-pad stack" onSubmit={onSubmit}>
      <h2>New project</h2>
      <Field label="Name" htmlFor="project-name" hint="The system or module under test, for example “Leave management”.">
        <input id="project-name" className="input" value={name} required maxLength={120} autoFocus
          onChange={(e) => setName(e.target.value)} />
      </Field>
      <Field label="Description (optional)" htmlFor="project-description">
        <input id="project-description" className="input" value={description} maxLength={300}
          onChange={(e) => setDescription(e.target.value)} />
      </Field>
      <Field label="About the application under test (optional)" htmlFor="project-sut"
        hint="Base URL, page names, element IDs or test IDs. The more of this you give, the fewer locators you fix by hand in generated automation code.">
        <textarea id="project-sut" className="textarea" value={sutNotes} onChange={(e) => setSutNotes(e.target.value)} />
      </Field>
      <ErrorNotice error={create.error} />
      <div className="form-actions">
        <button className="btn btn-primary" disabled={!name.trim() || create.isPending} aria-busy={create.isPending}>Create project</button>
        <button type="button" className="btn btn-quiet" onClick={onClose}>Cancel</button>
      </div>
    </form>
  )
}
