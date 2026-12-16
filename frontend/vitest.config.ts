import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    unstubGlobals: true,
    css: { include: [/.+/], modules: { classNameStrategy: 'non-scoped' } },
    setupFiles: ['./test/setup.ts'],
    coverage: {
      provider: 'v8',
      include: ['src/**'],
      exclude: ['src/main.tsx', 'src/vite-env.d.ts', 'src/**/*.test.*', 'src/api/tipos.ts'],
      thresholds: { lines: 80, branches: 80 },
    },
  },
})
