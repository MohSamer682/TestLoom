import { useEffect, useState } from 'react'
import { Command } from 'cmdk'
import { useLocation, useNavigate } from 'react-router-dom'
import { ClipboardCheck, Code2, FileCheck2, FileText, FolderKanban, Grid3x3, KeyRound, ListChecks, Moon, NotebookPen, Search, type LucideIcon } from 'lucide-react'
import { useProjects } from '../lib/queries'

const stations: [slug: string, name: string, Icon: LucideIcon][] = [
  ['documents', 'Documents', FileText], ['requirements', 'Requirements', ListChecks], ['plan', 'Test plan', NotebookPen],
  ['tests', 'Test cases', ClipboardCheck], ['coverage', 'Coverage', Grid3x3], ['automation', 'Automation', Code2],
  ['report', 'Test report', FileCheck2],
]

const isMac = () => /Mac|iPhone|iPad/.test(navigator.userAgent)

/** Search button plus a Ctrl/Cmd K menu to jump to any project, station or setting. */
export function CommandMenu({ onToggleTheme }: { onToggleTheme: () => void }) {
  const [open, setOpen] = useState(false)
  const navigate = useNavigate()
  const projectId = useLocation().pathname.match(/^\/projects\/([^/]+)/)?.[1]
  const projects = useProjects()

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setOpen((current) => !current)
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])

  const run = (action: () => void) => { setOpen(false); action() }

  return (
    <>
      <button type="button" className="search-trigger" onClick={() => setOpen(true)}>
        <Search className="icon" aria-hidden="true" />
        <span className="hide-narrow">Search…</span>
        <kbd className="hide-narrow">{isMac() ? '⌘K' : 'Ctrl K'}</kbd>
      </button>
      <Command.Dialog open={open} onOpenChange={setOpen} label="Search TestLoom"
        overlayClassName="cmdk-overlay" contentClassName="cmdk">
        <div className="cmdk-input">
          <Search className="icon" aria-hidden="true" />
          <Command.Input placeholder="Search projects, stations and settings" />
        </div>
        <Command.List>
          <Command.Empty>Nothing matches. Try a project name or a station such as Coverage.</Command.Empty>
          {projectId && (
            <Command.Group heading="This project">
              {stations.map(([slug, name, Icon]) => (
                <Command.Item key={slug} value={`station ${name}`} onSelect={() => run(() => navigate(`/projects/${projectId}/${slug}`))}>
                  <Icon className="icon" aria-hidden="true" />{name}
                </Command.Item>
              ))}
            </Command.Group>
          )}
          {!!projects.data?.length && (
            <Command.Group heading="Projects">
              {projects.data.map((project) => (
                <Command.Item key={project.id} value={`project ${project.name} ${project.id}`}
                  onSelect={() => run(() => navigate(`/projects/${project.id}/documents`))}>
                  <FolderKanban className="icon" aria-hidden="true" />{project.name}
                </Command.Item>
              ))}
            </Command.Group>
          )}
          <Command.Group heading="Go to">
            <Command.Item value="all projects" onSelect={() => run(() => navigate('/'))}><FolderKanban className="icon" aria-hidden="true" />All projects</Command.Item>
            <Command.Item value="ai keys settings" onSelect={() => run(() => navigate('/settings'))}><KeyRound className="icon" aria-hidden="true" />AI keys</Command.Item>
            <Command.Item value="switch theme dark light" onSelect={() => run(onToggleTheme)}><Moon className="icon" aria-hidden="true" />Switch theme</Command.Item>
          </Command.Group>
        </Command.List>
      </Command.Dialog>
    </>
  )
}
