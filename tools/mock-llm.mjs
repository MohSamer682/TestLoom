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


// ---- Business analyst and test manager flow ----

const fn = (id, name, description, sourceRef, businessRules = [], actor = 'Employee') =>
  ({ id, name, description, actor, sourceRef, businessRules })

function businessAnalysis() {
  return {
    summary: 'A leave system where employees request days off and managers decide on the requests.',
    modules: [
      { id: 'new', name: 'Leave requests', description: 'Everything an employee does to ask for leave.', features: [
        { id: 'new', name: 'Submit leave', description: 'An employee asks for days off.', likelihood: 'MEDIUM', impact: 'HIGH', functionalities: [
          fn('new', 'Submit a leave request', 'The employee submits a request for a number of working days; it is saved as Pending.', '3.1', ['A request is for 1 to 20 working days']),
          fn('new', 'Refuse an out-of-range request', 'The system refuses a request for fewer than 1 or more than 20 working days and says why.', '3.1', ['1 to 20 working days']),
        ] },
      ] },
      { id: 'new', name: 'Approvals', description: 'Managers deciding on pending requests.', features: [
        { id: 'new', name: 'Decide on a request', description: 'A manager approves or rejects a pending request.', likelihood: 'HIGH', impact: 'HIGH', functionalities: [
          fn('new', 'Approve or reject a pending request', 'The manager approves or rejects a pending request and the employee sees the decision.', '3.2', [], 'Manager'),
          fn('new', 'Refuse a second decision', 'A request that was already decided cannot be decided again.', '3.2', ['Only pending requests can be decided'], 'Manager'),
        ] },
      ] },
      { id: 'new', name: 'Reporting', description: 'Seeing requests at a glance.', features: [
        { id: 'new', name: 'Request list', description: 'Lists requests for managers.', likelihood: 'LOW', impact: 'MEDIUM', functionalities: [
          fn('new', 'Load the request list', 'The list of requests loads within 2 seconds for 500 requests.', '4.1', ['2 seconds for 500 requests'], 'Manager'),
        ] },
      ] },
    ],
    openQuestions: ['Who decides on a request when the manager is on leave?', 'Do weekends and public holidays count as working days?'],
  }
}

/** The compact JSON that follows a label line in the prompt. */
function jsonAfter(prompt, label) {
  const start = prompt.indexOf(label)
  if (start < 0) return null
  const line = prompt.slice(start).split('\n').find((l) => l.startsWith('{'))
  return line ? JSON.parse(line) : null
}

function comments(prompt) {
  return [...prompt.matchAll(/^- (C\d+) on (the whole draft|\S+): (.*)$/gm)].map(([, key, target, body]) => ({ key, target: target === 'the whole draft' ? null : target, body }))
}

function reviseAnalysis(prompt) {
  const doc = jsonAfter(prompt, 'Current draft:')
  const resolutions = []
  for (const c of comments(prompt)) {
    const feature = doc.modules.flatMap((m) => m.features).find((f) => f.id === c.target)
    if (feature) {
      const name = c.body.replace(/^(add|please add)\s+/i, '').replace(/\.$/, '')
      feature.functionalities.push(fn('new', name.charAt(0).toUpperCase() + name.slice(1), `The system lets the actor ${name.toLowerCase()}, as the tester asked.`, 'Reviewer comment'))
      resolutions.push({ comment: c.key, change: `Added the functionality "${name}" to ${feature.id} ${feature.name}.` })
    } else {
      resolutions.push({ comment: c.key, change: `Reviewed ${c.target ?? 'the analysis'} against the comment and kept it as it is.` })
    }
  }
  return { document: doc, resolutions }
}

function planHeader() {
  return {
    objective: 'Show that employees can request leave within the rules and that managers can decide on it, before release.',
    scope: 'In scope: leave requests, approvals and the request list. Out of scope: payroll.',
    approach: 'System-level functional tests, HIGH priority features first and with negative and boundary cases; the open questions are raised with the product owner before their tests are run.',
    entryCriteria: ['The business analysis is approved', 'A test environment with sample employees and managers is ready'],
    exitCriteria: ['Every HIGH priority test case has passed', 'No open defect of high severity'],
  }
}

/** An unlikely situation that suits the functionality, and why users rarely reach it. */
function edgeFor(f) {
  if (/list|load/i.test(f.name)) return ['open it with no requests, then with 10,000', 'A new company has none, and few teams ever reach that many.', 'An empty list says so; the long one is paged and stays usable', ['UI', 'PERFORMANCE']]
  if (/approve|decision/i.test(f.name)) return ['two managers decide on the same request at the same moment', 'A request normally has one manager looking at it.', 'The first decision is kept; the second manager is told it was already decided', ['API', 'INTEGRATION']]
  if (/out-of-range/i.test(f.name)) return ['change the number of days in the browser tools after the check has passed', 'Ordinary users never edit the page source.', 'The server refuses the request as well, and nothing is saved', ['API', 'SECURITY']]
  return ['press Submit twice quickly while the connection drops', 'It takes a double press and a lost connection in the same second.', 'One request is saved, not two', ['UI', 'API']]
}

function casesFor(f, priority) {
  const [situation, edgeReason, outcome, edgeTypes] = edgeFor(f)
  const core = priority === 'HIGH' ? ['SMOKE', 'REGRESSION'] : ['REGRESSION']
  const cases = [{ id: 'new', title: f.name, functionalityIds: [f.id], type: 'POSITIVE', testTypes: [...core, /load/i.test(f.name) ? 'PERFORMANCE' : 'UI', 'ACCEPTANCE'], technique: 'EQUIVALENCE_PARTITIONING', priority, preconditions: `Signed in as ${f.actor || 'a user'}`,
    testData: f.businessRules[0] ?? '', steps: [{ action: `Do: ${f.name.toLowerCase()}`, expected: f.description }] }]
  for (const rule of f.businessRules) {
    cases.push({ id: 'new', title: `${f.name}: break the rule "${rule}"`, functionalityIds: [f.id], type: /\d/.test(rule) ? 'BOUNDARY' : 'NEGATIVE',
      testTypes: ['REGRESSION', 'API'],
      technique: /\d/.test(rule) ? 'BVA_2_VALUE' : 'EQUIVALENCE_PARTITIONING', priority,
      preconditions: `Signed in as ${f.actor || 'a user'}`, testData: `Values just outside: ${rule}`,
      steps: [{ action: 'Try it with values just outside the rule', expected: 'The system refuses it and says which rule was broken' }] })
  }
  cases.push({ id: 'new', title: `${f.name}: ${situation}`, functionalityIds: [f.id], type: 'EDGE', testTypes: edgeTypes, edgeReason, technique: 'ERROR_GUESSING',
    priority: 'MEDIUM', preconditions: `Signed in as ${f.actor || 'a user'}`, testData: '', steps: [{ action: situation.charAt(0).toUpperCase() + situation.slice(1), expected: outcome }] })
  return cases
}

/** One case that hands data to the next feature, so the integration run has something in it. */
function handOver(f, analysis) {
  const all = analysis.modules.flatMap((m) => m.features)
  const next = all[all.findIndex((x) => x.id === f.id) + 1]
  if (!next) return []
  const [from, to] = [f.functionalities[0], next.functionalities[0]]
  return [{ id: 'new', title: `${from.name}, then ${to.name.charAt(0).toLowerCase() + to.name.slice(1)}`, functionalityIds: [from.id, to.id], type: 'POSITIVE',
    testTypes: ['INTEGRATION', 'END_TO_END', 'REGRESSION'], technique: 'STATE_TRANSITION', priority: f.priority, preconditions: 'An employee and their manager can sign in', testData: '5 working days',
    steps: [{ action: from.name, expected: from.description }, { action: to.name, expected: to.description }] }]
}

function planSuites(prompt) {
  const module = jsonAfter(prompt, 'Write the suites for module')
  const analysis = jsonAfter(prompt, 'Approved business analysis, for context:')
  return { suites: module.features.map((f) => ({ id: 'new', featureId: f.id, name: `${f.name} suite`, description: f.description,
    cases: [...f.functionalities.flatMap((n) => casesFor(n, f.priority)), ...handOver(f, analysis)] })) }
}

function revisePlan(prompt) {
  const analysis = jsonAfter(prompt, 'Approved business analysis (the plan must cover it).')
  const doc = jsonAfter(prompt, 'Current draft:')
  const features = analysis.modules.flatMap((m) => m.features)
  const covered = new Set(doc.suites.flatMap((s) => s.cases.flatMap((c) => c.functionalityIds)))
  for (const f of features) {
    let suite = doc.suites.find((s) => s.featureId === f.id)
    if (!suite) doc.suites.push(suite = { id: 'new', featureId: f.id, name: `${f.name} suite`, description: f.description, cases: [] })
    for (const n of f.functionalities) if (!covered.has(n.id)) suite.cases.push(...casesFor(n, f.priority))
  }
  const resolutions = []
  for (const c of comments(prompt)) {
    const testCase = doc.suites.flatMap((s) => s.cases).find((t) => t.id === c.target)
    if (testCase) {
      testCase.steps.push({ action: 'Also: ' + c.body.replace(/\.$/, ''), expected: 'The result asked for in the review is shown' })
      resolutions.push({ comment: c.key, change: `Added a step to ${testCase.id} for "${c.body}".` })
    } else {
      resolutions.push({ comment: c.key, change: `Reviewed ${c.target ?? 'the plan'} against the comment.` })
    }
  }
  return { document: doc, resolutions }
}

function reply(system, user) {
  if (system.includes('revising your analysis')) return JSON.stringify(reviseAnalysis(user))
  if (system.includes('revising your test plan')) return JSON.stringify(revisePlan(user))
  if (system.includes('senior business analyst')) return JSON.stringify(businessAnalysis())
  if (system.includes("Write the plan's")) return JSON.stringify(planHeader())
  if (system.includes('write one suite for each feature')) return JSON.stringify(planSuites(user))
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
