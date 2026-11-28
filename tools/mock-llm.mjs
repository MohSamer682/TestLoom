// An OpenAI-compatible stand-in model for local end-to-end runs. It answers each TestLoom stage with
// replies built from the codes in the prompt, so the whole pipeline can run without a real AI key.
// Usage: node tools/mock-llm.mjs   (listens on :8799; add a key with provider OPENAI_COMPATIBLE, base URL http://localhost:8799/v1)
import { createServer } from 'node:http'

const PORT = Number(process.env.PORT ?? 8799)

function analyse() {
  const req = (ref, title, statement, extra = {}) => ({ ref, title, statement, type: 'FUNCTIONAL', qualityCharacteristic: null,
    feature: 'Submit leave', likelihood: 'MEDIUM', impact: 'HIGH', priorityRationale: 'Core flow; pay depends on it.', sourceRef: '3.1',
    acceptanceCriteria: [], ...extra })
  return {
    requirements: [
      req('R1', 'Days per request', 'A request is for 1 to 20 working days.', { type: 'BUSINESS_RULE', likelihood: 'HIGH' }),
      req('R2', 'Approval decision', 'A manager approves or rejects a pending request; only pending requests can be decided.',
        { feature: 'Approve leave', acceptanceCriteria: ['The employee sees the decision', 'A decided request cannot be decided again'] }),
      req('R3', 'List loads quickly', 'The request list loads within 2 seconds for 500 requests.',
        { type: 'NON_FUNCTIONAL', qualityCharacteristic: 'PERFORMANCE_EFFICIENCY', feature: 'Request list', likelihood: 'LOW', impact: 'MEDIUM' }),
    ],
    findings: [{ requirementRef: 'R2', category: 'OMISSION', severity: 'MEDIUM', description: 'No rule for a manager on leave.', suggestion: 'Name a deputy.' }],
  }
}

function design(prompt) {
  const codes = [...new Set(prompt.match(/REQ-\d{3}/g) ?? [])]
  const conditions = []
  for (const code of codes) {
    const block = prompt.slice(prompt.indexOf(code))
    if (/PERFORMANCE_EFFICIENCY/.test(block.split('\nREQ-')[0])) {
      conditions.push({ requirementCode: code, description: 'Response time of the list', technique: 'CHECKLIST_BASED', rationale: 'Measurable NFR',
        coverageItems: [{ kind: 'CHECKLIST_ITEM', description: 'List of 500 loads in 2 s or less', testData: '500 requests', expected: 'Loaded in <= 2 s' }] })
    } else if (/approves or rejects/.test(block.split('\nREQ-')[0])) {
      conditions.push({ requirementCode: code, description: 'Request life cycle', technique: 'STATE_TRANSITION', rationale: 'States and events',
        coverageItems: [
          { kind: 'STATE', description: 'Pending', testData: '', expected: '' },
          { kind: 'VALID_TRANSITION', description: 'Pending --approve--> Approved', testData: 'Pending request', expected: 'Status Approved' },
          { kind: 'VALID_TRANSITION', description: 'Pending --reject--> Rejected', testData: 'Pending request', expected: 'Status Rejected' },
          { kind: 'INVALID_TRANSITION', description: 'Approved --approve--> (refused)', testData: 'Approved request', expected: 'Error: already decided' }] })
      conditions.push({ requirementCode: code, description: 'Acceptance criteria', technique: 'ACCEPTANCE_CRITERIA', rationale: 'Stated criteria',
        coverageItems: [
          { kind: 'ACCEPTANCE_CRITERION', description: 'The employee sees the decision', testData: '', expected: 'Decision shown to the employee' },
          { kind: 'ACCEPTANCE_CRITERION', description: 'A decided request cannot be decided again', testData: '', expected: 'Buttons hidden' }] })
    } else {
      conditions.push({ requirementCode: code, description: 'Days requested', technique: 'EQUIVALENCE_PARTITIONING', rationale: 'Ordered range',
        coverageItems: [
          { kind: 'VALID_PARTITION', description: '1 to 20 days', testData: '5', expected: 'Request saved' },
          { kind: 'INVALID_PARTITION', description: 'Below 1', testData: '0', expected: 'Error: at least 1 day' },
          { kind: 'INVALID_PARTITION', description: 'Above 20', testData: '21', expected: 'Error: at most 20 days' }] })
      conditions.push({ requirementCode: code, description: 'Boundaries of the range', technique: 'BVA_2_VALUE', rationale: 'Ordered range',
        coverageItems: [
          { kind: 'BOUNDARY_VALUE', description: '0', testData: '0', expected: 'Error: at least 1 day' },
          { kind: 'BOUNDARY_VALUE', description: '1', testData: '1', expected: 'Request saved' },
          { kind: 'BOUNDARY_VALUE', description: '20', testData: '20', expected: 'Request saved' },
          { kind: 'BOUNDARY_VALUE', description: '21', testData: '21', expected: 'Error: at most 20 days' }] })
    }
  }
  return { conditions }
}

function write(prompt) {
  const testCases = []
  for (const block of prompt.split(/\n(?=TCN-\d{3} for )/).slice(1)) {
    const req = /for (REQ-\d{3})/.exec(block)[1]
    const technique = /Technique: (\w+)/.exec(block)[1]
    const items = [...block.matchAll(/- (CI-\d{3}) (\w+): ([^|\n]+)(?:\| data: ([^|\n]+))?(?:\| expected: ([^\n]+))?/g)]
      .map(([, code, kind, description, data, expected]) => ({ code, kind, description: description.trim(), data: (data ?? '').trim(), expected: (expected ?? '').trim() }))
    const valid = items.filter((i) => !i.kind.startsWith('INVALID'))
    const groups = [...(valid.length ? [valid] : []), ...items.filter((i) => i.kind.startsWith('INVALID')).map((i) => [i])]
    for (const group of groups) {
      const negative = group.some((i) => i.kind.startsWith('INVALID')) || group.every((i) => /Error/.test(i.expected))
      testCases.push({
        title: `${negative ? 'Refuses' : 'Accepts'}: ${group.map((i) => i.description).join(', ')}`.slice(0, 190),
        objective: `Check ${req} for ${group.map((i) => i.code).join(', ')}`,
        preconditions: 'Signed in as an employee with leave balance', postconditions: negative ? 'Nothing is saved' : 'The request is saved',
        steps: group.map((i) => ({ action: `Enter "${i.data || i.description}" and submit`, testData: i.data, expectedResult: i.expected || `${i.description} is reached` })),
        polarity: negative && group.some((i) => i.kind.startsWith('INVALID')) ? 'NEGATIVE' : 'POSITIVE', technique,
        requirementCodes: [req], coverageItemCodes: group.map((i) => i.code),
        automation: { executionFrequency: technique === 'CHECKLIST_BASED' ? 'LOW' : 'HIGH', featureStability: 'HIGH',
          needsHumanJudgement: technique === 'ACCEPTANCE_CRITERIA', repeatsWithManyDataSets: technique.startsWith('BVA') },
      })
    }
  }
  return { testCases }
}

function automate(prompt) {
  const codes = [...new Set(prompt.match(/TC-\d{3}/g) ?? [])]
  if (/Framework: Cypress/.test(prompt)) {
    return `=== FILE: cypress/pages/LeavePage.ts ===
import { BasePage } from '../support/core/BasePage'

export class LeavePage extends BasePage {
  openPage() { this.open('/leave/new'); return this }
  submit(days: string) { this.type('leave-days', days); this.click('leave-submit'); return this.text('leave-message') }
}
=== FILE: cypress/e2e/leave.cy.ts ===
import { LeavePage } from '../pages/LeavePage'

describe('Leave requests', () => {
${codes.map((c) => `  it('${c}: generated check', () => { new LeavePage().openPage().submit('5').should('contain', 'saved') })`).join('\n')}
})
`
  }
  return `=== FILE: src/main/java/business/pages/LeavePage.java ===
package business.pages;

import core.BasePage;
import org.openqa.selenium.By;

public class LeavePage extends BasePage {
    private static final By DAYS = testId("leave-days");
    private static final By SUBMIT = testId("leave-submit");
    private static final By MESSAGE = testId("leave-message");

    public LeavePage openPage() { open("/leave/new"); return this; }
    public String submit(String days) { type(DAYS, days); click(SUBMIT); return text(MESSAGE); }
}
=== FILE: src/main/java/business/flows/LeaveFlow.java ===
package business.flows;

import business.pages.LeavePage;

public class LeaveFlow {
    public String request(String days) { return new LeavePage().openPage().submit(days); }
}
=== FILE: src/test/java/tests/LeaveTest.java ===
package tests;

import business.flows.LeaveFlow;
import core.BaseTest;
import org.testng.Assert;
import org.testng.annotations.Test;

public class LeaveTest extends BaseTest {
${codes.map((c) => `    @Test(description = "${c}: generated check")
    public void ${c.replace('-', '').toLowerCase()}() { Assert.assertTrue(new LeaveFlow().request("5").contains("saved")); }`).join('\n')}
}
`
}

function reply(system, user) {
  if (system.includes('performance efficiency') || system.includes('perform test analysis')) return JSON.stringify(analyse())
  if (system.includes('derive test conditions')) return JSON.stringify(design(user))
  if (system.includes('writing manual test cases')) return JSON.stringify(write(user))
  if (system.includes('test automation engineer')) return automate(user)
  return 'OK'
}

createServer(async (req, res) => {
  const chunks = []
  for await (const c of req) chunks.push(c)
  const body = chunks.length ? JSON.parse(Buffer.concat(chunks).toString()) : {}
  const system = body.messages?.find((m) => m.role === 'system')?.content ?? ''
  const user = body.messages?.find((m) => m.role === 'user')?.content ?? ''
  const content = reply(system, user)
  res.writeHead(200, { 'Content-Type': 'application/json' })
  res.end(JSON.stringify({ choices: [{ message: { content } }], usage: { prompt_tokens: Math.ceil(user.length / 4), completion_tokens: Math.ceil(content.length / 4) } }))
}).listen(PORT, () => console.log(`Stand-in model on http://localhost:${PORT}/v1`))
