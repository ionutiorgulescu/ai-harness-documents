import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    // Every workspace app with a vitest config is its own project.
    projects: ['apps/*', 'contracts'],
    passWithNoTests: true,
    coverage: {
      provider: 'v8',
      include: ['apps/*/src/**/*.{ts,tsx}', 'contracts/case-types/**/*.ts'],
      exclude: ['**/*.test.{ts,tsx}', '**/*.d.ts', '**/main.tsx', 'apps/*/src/test/**'],
      reporter: ['text', 'html', 'lcov'],
    },
  },
});
