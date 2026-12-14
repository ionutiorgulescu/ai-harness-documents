/** Conventional Commits: https://www.conventionalcommits.org */
export default {
  extends: ['@commitlint/config-conventional'],
  rules: {
    // Scopes name the part of the repository a commit changes, e.g. feat(api): ..., fix(web): ...
    // The scope is optional: leave it out for changes that span several areas.
    'scope-enum': [
      2,
      'always',
      [
        'api', // services/api: Java API, agent harness, worker
        'ai', // services/ai: Python model gateway
        'web', // apps/web: React app (applicant and admin pages)
        'case-types', // case-type definitions and their schema
        'contracts', // contracts/: OpenAPI files
        'evals', // eval sets and runner
        'infra', // infra/: Docker Compose, LocalStack, Keycloak
        'ci', // .github/
        'deps', // dependency updates
        'deps-dev', // development-only dependency updates (Dependabot's scope for them)
        'docs', // docs/, README
      ],
    ],
    'body-max-line-length': [1, 'always', 100],
  },
};
