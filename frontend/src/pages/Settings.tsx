import { useState, type FormEvent } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { api } from '../api'
import { providerLabel } from '../lib/format'
import { keys, useProviderKeys } from '../lib/queries'
import type { KeyTestResult, NewProviderKey, Provider, ProviderKey } from '../types'
import { PlugZap, Trash2 } from 'lucide-react'
import { ConfirmDialog, Empty, ErrorNotice, Field, Skeleton } from '../components/ui'

const providers: Provider[] = ['ANTHROPIC', 'OPENAI', 'GEMINI', 'OPENAI_COMPATIBLE']

export function SettingsPage() {
  const providerKeys = useProviderKeys()
  const [toDelete, setToDelete] = useState<ProviderKey | null>(null)
  const queryClient = useQueryClient()
  const remove = useMutation({
    mutationFn: (id: string) => api(`/provider-keys/${id}`, { method: 'DELETE' }),
    onSuccess: () => {
      toast.success('AI key removed')
      setToDelete(null)
      return queryClient.invalidateQueries({ queryKey: keys.providerKeys })
    },
  })

  return (
    <main className="page" id="main" tabIndex={-1}>
      <div className="page-head">
        <h1>AI keys</h1>
        <p>
          TestLoom sends your documents to the AI provider you choose, using your key. Keys are encrypted
          on the server and never shown again; only the last four characters stay visible.
        </p>
      </div>

      <div className="stack">
        <ErrorNotice error={providerKeys.error ?? remove.error} />
        {providerKeys.isPending && <Skeleton rows={2} label="Loading keys" />}
        {providerKeys.data?.length === 0 && (
          <div className="sheet">
            <Empty title="No AI key yet">Add a key below. You need one before TestLoom can analyse a document.</Empty>
          </div>
        )}
        {!!providerKeys.data?.length && (
          <ul className="sheet rows">
            {providerKeys.data.map((key) => <KeyRow key={key.id} providerKey={key} onDelete={() => setToDelete(key)} />)}
          </ul>
        )}
        <AddKey />
      </div>

      <ConfirmDialog open={!!toDelete} title={`Delete the key “${toDelete?.label ?? ''}”?`}
        body="Runs that are in progress with this key will fail. Finished results are kept."
        confirmLabel="Delete key" busy={remove.isPending}
        onConfirm={() => toDelete && remove.mutate(toDelete.id)} onCancel={() => setToDelete(null)} />
    </main>
  )
}

function KeyRow({ providerKey, onDelete }: { providerKey: ProviderKey; onDelete: () => void }) {
  const test = useMutation({
    mutationFn: () => api<KeyTestResult>(`/provider-keys/${providerKey.id}/test`, { method: 'POST' }),
  })
  return (
    <li className="row">
      <div className="spread">
        <div className="stack-tight">
          <span className="row-title">{providerKey.label}</span>
          <span className="soft small break">
            {providerLabel(providerKey.provider)}, model {providerKey.model}, key ending in {providerKey.last4}
            {providerKey.baseUrl && <>, at {providerKey.baseUrl}</>}
          </span>
        </div>
        <div className="form-actions">
          <button className="btn btn-small" onClick={() => test.mutate()} disabled={test.isPending} aria-busy={test.isPending}>
            <PlugZap className="icon" aria-hidden="true" />
            {test.isPending ? 'Testing' : 'Test connection'}
          </button>
          <button className="btn btn-quiet btn-small btn-danger" onClick={onDelete}>
            <Trash2 className="icon" aria-hidden="true" />Delete<span className="visually-hidden"> {providerKey.label}</span>
          </button>
        </div>
      </div>
      <div aria-live="polite">
        {test.data && (
          <span className={`badge ${test.data.ok ? 'badge-ok' : 'badge-bad'}`}>
            {test.data.ok ? `Connected in ${test.data.latencyMs} ms` : test.data.message}
          </span>
        )}
        {test.error && <span className="badge badge-bad">{test.error.message}</span>}
      </div>
    </li>
  )
}

const blank: NewProviderKey = { label: '', provider: 'ANTHROPIC', model: '', apiKey: '', baseUrl: '' }

function AddKey() {
  const [form, setForm] = useState<NewProviderKey>(blank)
  const queryClient = useQueryClient()
  const custom = form.provider === 'OPENAI_COMPATIBLE'
  const set = (patch: Partial<NewProviderKey>) => setForm((current) => ({ ...current, ...patch }))

  const add = useMutation({
    mutationFn: () => api<ProviderKey>('/provider-keys', {
      method: 'POST', json: { ...form, baseUrl: custom ? form.baseUrl : undefined },
    }),
    onSuccess: () => {
      toast.success(`Saved the ${form.label || 'new'} key`)
      setForm(blank)
      return queryClient.invalidateQueries({ queryKey: keys.providerKeys })
    },
  })

  function onSubmit(event: FormEvent) {
    event.preventDefault()
    add.mutate()
  }

  return (
    <form className="sheet sheet-pad stack" onSubmit={onSubmit}>
      <h2>Add a key</h2>
      <div className="form-grid">
        <Field label="Provider" htmlFor="key-provider">
          <select id="key-provider" className="select" value={form.provider}
            onChange={(e) => set({ provider: e.target.value as Provider })}>
            {providers.map((p) => <option key={p} value={p}>{providerLabel(p)}</option>)}
          </select>
        </Field>
        <Field label="Name for this key" htmlFor="key-label" hint="Only you see this, for example “Team key”.">
          <input id="key-label" className="input" value={form.label} required maxLength={80}
            onChange={(e) => set({ label: e.target.value })} />
        </Field>
        <Field label="Model" htmlFor="key-model" hint="The model ID exactly as your provider lists it.">
          <input id="key-model" className="input" value={form.model} required maxLength={120}
            autoCapitalize="off" spellCheck={false} onChange={(e) => set({ model: e.target.value })} />
        </Field>
        {custom && (
          <Field label="Base URL" htmlFor="key-url" hint="The endpoint that serves /chat/completions, for example http://localhost:11434/v1 for Ollama.">
            <input id="key-url" type="url" className="input" value={form.baseUrl} required
              onChange={(e) => set({ baseUrl: e.target.value })} />
          </Field>
        )}
      </div>
      <Field label="API key" htmlFor="key-secret">
        <input id="key-secret" type="password" className="input" value={form.apiKey} required
          autoComplete="off" spellCheck={false} onChange={(e) => set({ apiKey: e.target.value })} />
      </Field>
      <ErrorNotice error={add.error} />
      <div className="form-actions">
        <button className="btn btn-primary" disabled={add.isPending} aria-busy={add.isPending}>Save key</button>
      </div>
    </form>
  )
}
