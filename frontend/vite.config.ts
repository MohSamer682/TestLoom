import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

// Dev: /api goes to the Spring Boot app (8080) or the stand-in API (npm run mock-api, 8787).
const apiTarget = process.env.TESTLOOM_API ?? 'http://localhost:8080'

export default defineConfig({
  plugins: [react()],
  server: { proxy: { '/api': { target: apiTarget, changeOrigin: false } } },
  test: { environment: 'jsdom', setupFiles: ['src/test/setup.ts'], css: false },
})
