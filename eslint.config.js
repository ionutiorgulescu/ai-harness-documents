// @ts-check
import js from '@eslint/js';
import prettier from 'eslint-config-prettier';
import reactHooks from 'eslint-plugin-react-hooks';
import globals from 'globals';
import tseslint from 'typescript-eslint';

export default tseslint.config(
  {
    // ESLint (unlike Prettier) doesn't read .gitignore, so generated and vendored trees are listed here.
    ignores: [
      '**/dist/**',
      '**/coverage/**',
      '.local/**',
      '**/.venv/**',
      '**/build/**', // Gradle output
      '**/.gradle/**',
      'apps/web/src/api/schema.d.ts', // generated from the API contract
    ],
  },

  js.configs.recommended,
  ...tseslint.configs.strictTypeChecked,
  ...tseslint.configs.stylisticTypeChecked,

  {
    languageOptions: {
      globals: globals.node,
      parserOptions: {
        projectService: { allowDefaultProject: ['vitest.config.ts'] },
        tsconfigRootDir: import.meta.dirname,
      },
    },
    rules: {
      '@typescript-eslint/consistent-type-imports': 'error',
      '@typescript-eslint/no-unused-vars': [
        'error',
        { argsIgnorePattern: '^_', varsIgnorePattern: '^_' },
      ],
      '@typescript-eslint/restrict-template-expressions': ['error', { allowNumber: true }],
      eqeqeq: ['error', 'always'],
      'no-console': 'error',
    },
  },

  // The web app runs in the browser, and React's hook rules apply (including the React Compiler
  // checks in eslint-plugin-react-hooks 7: no setState during render, pure components).
  {
    files: ['apps/web/src/**/*.{ts,tsx}'],
    languageOptions: { globals: globals.browser },
    ...reactHooks.configs.flat['recommended-latest'],
  },

  // Plain JS config files are not part of any tsconfig, so skip type-aware rules.
  {
    files: ['**/*.js', '**/*.mjs', '**/*.cjs'],
    ...tseslint.configs.disableTypeChecked,
  },

  // Must stay last: turns off stylistic rules that Prettier owns.
  prettier,
);
