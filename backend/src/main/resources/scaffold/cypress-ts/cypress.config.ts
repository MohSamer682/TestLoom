import { defineConfig } from 'cypress'
import dev from './cypress/config/dev.json'
import staging from './cypress/config/staging.json'

const configs: Record<string, { baseUrl: string; defaultCommandTimeout: number }> = { dev, staging }
const env = process.env.TEST_ENV ?? 'dev'
if (!configs[env]) throw new Error(`Unknown TEST_ENV "${env}". Use one of: ${Object.keys(configs).join(', ')}`)

export default defineConfig({
  // One JUnit XML file per spec in results/. Import them on the Report page of TestLoom to record the run.
  reporter: 'junit',
  reporterOptions: { mochaFile: 'results/junit-[hash].xml', testCaseSwitchClassnameAndName: false },
  e2e: {
    baseUrl: configs[env].baseUrl,
    defaultCommandTimeout: configs[env].defaultCommandTimeout,
    specPattern: 'cypress/e2e/**/*.cy.ts',
    supportFile: 'cypress/support/e2e.ts',
    screenshotOnRunFailure: true,
    video: false,
  },
})
