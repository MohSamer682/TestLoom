import { describe, expect, it } from 'vitest'
import { coverageText, percent, techniqueLabel } from './format'

describe('percent', () => {
  it('rounds to a whole percentage', () => expect(percent({ covered: 2, total: 3 })).toBe(67))
  it('is null when there is nothing to cover', () => expect(percent({ covered: 0, total: 0 })).toBeNull())
  it('never shows 100 while something is uncovered', () => expect(percent({ covered: 999, total: 1000 })).toBe(99))
  it('never shows 0 once something is covered', () => expect(percent({ covered: 1, total: 1000 })).toBe(1))
})

describe('coverageText', () => {
  it('states the count and the percentage', () =>
    expect(coverageText({ covered: 3, total: 4 })).toBe('3 of 4 covered (75%)'))
  it('does not print NaN for an empty total', () =>
    expect(coverageText({ covered: 0, total: 0 })).toBe('Nothing to cover yet'))
})

describe('techniqueLabel', () => {
  it('names techniques as the ISTQB syllabus does', () => {
    expect(techniqueLabel('BVA_3_VALUE')).toBe('Boundary value analysis (3-value)')
    expect(techniqueLabel('EQUIVALENCE_PARTITIONING')).toBe('Equivalence partitioning')
  })
})
