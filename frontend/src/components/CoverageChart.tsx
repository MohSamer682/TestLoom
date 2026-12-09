import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'

export interface ChartRow { name: string; covered: number; open: number }

/** Coverage items per technique, with and without a test. Loaded on demand: the chart library is large. */
export default function CoverageChart({ rows }: { rows: ChartRow[] }) {
  return (
    <ResponsiveContainer width="100%" height="100%">
      <BarChart data={rows} layout="vertical" margin={{ top: 4, right: 16, bottom: 0, left: 0 }} barSize={16}>
        <CartesianGrid horizontal={false} stroke="var(--line)" />
        <XAxis type="number" allowDecimals={false} tickLine={false} axisLine={false} tick={{ fill: 'var(--ink-faint)' }} />
        <YAxis type="category" dataKey="name" width={170} tickLine={false} axisLine={false} tick={{ fill: 'var(--ink-soft)' }} />
        <Tooltip cursor={{ fill: 'var(--surface-hover)' }}
          contentStyle={{ background: 'var(--surface)', border: '1px solid var(--line)', borderRadius: 8, color: 'var(--ink)', fontSize: 13 }} />
        <Bar dataKey="covered" name="Covered" stackId="items" fill="var(--thread)" radius={[4, 0, 0, 4]} />
        <Bar dataKey="open" name="No test yet" stackId="items" fill="var(--gap)" radius={[0, 4, 4, 0]} />
      </BarChart>
    </ResponsiveContainer>
  )
}
