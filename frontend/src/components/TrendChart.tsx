import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'

export interface TrendRow { build: string; passed: number; failed: number; blocked: number; notRun: number }

/** Results per build, oldest on the left. Loaded on demand: the chart library is large. */
export default function TrendChart({ rows }: { rows: TrendRow[] }) {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <BarChart data={rows} margin={{ top: 4, right: 8, bottom: 0, left: -16 }} barSize={22}>
        <CartesianGrid vertical={false} stroke="var(--line)" />
        <XAxis dataKey="build" tickLine={false} axisLine={false} tick={{ fill: 'var(--ink-soft)' }} />
        <YAxis allowDecimals={false} tickLine={false} axisLine={false} tick={{ fill: 'var(--ink-faint)' }} />
        <Tooltip cursor={{ fill: 'var(--surface-hover)' }}
          contentStyle={{ background: 'var(--surface)', border: '1px solid var(--line)', borderRadius: 8, color: 'var(--ink)', fontSize: 13 }} />
        <Bar dataKey="passed" name="Passed" stackId="r" isAnimationActive={false} fill="var(--ok)" />
        <Bar dataKey="failed" name="Failed" stackId="r" isAnimationActive={false} fill="var(--bad)" />
        <Bar dataKey="blocked" name="Blocked" stackId="r" isAnimationActive={false} fill="var(--gap)" />
        <Bar dataKey="notRun" name="Not run" stackId="r" isAnimationActive={false} fill="var(--control-edge)" radius={[4, 4, 0, 0]} />
      </BarChart>
    </ResponsiveContainer>
  )
}
