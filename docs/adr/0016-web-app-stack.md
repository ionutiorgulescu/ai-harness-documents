# 0016. Web app: React and Vite, Mantine for the UI, TanStack Query for server data

- **Status:** Accepted
- **Date:** 2026-12-14

## Context

The web app ([0002](0002-stack-and-service-split.md)) has two audiences. Applicants fill in a
form and upload PDFs ([0009](0009-applicant-accounts.md)); admins review applications in tables
with filters, look at documents and approve or reject. Both are form- and table-heavy, must be
accessible, and talk only to the Java API. There is no need for server rendering or SEO: every
page is behind a login.

## Options considered

UI:

1. **CSS Modules and our own components** (as in `ai-harness-lab`). Good: full control, no
   library to learn. Bad: every input, file drop zone, table, dialog and notification is built
   and made accessible by hand.
2. **Mantine.** A React component library with forms, file drop zones, tables, modals and
   notifications, accessible by default. Good: fastest for form- and table-heavy pages. Bad: one
   more dependency and its conventions; its look unless themed.
3. **Tailwind with shadcn/ui.** Utility CSS plus accessible components copied into the repo
   (Radix). Good: popular, components are ours to change. Bad: more setup, class-heavy markup.

Framework: React + Vite (client only), as in `ai-harness-lab`, rather than Next.js: no server
rendering is needed, and a Node server next to the Java one would add nothing.

## Decision

- **React 19 + Vite + TypeScript** (strict), client only. In development Vite serves the app on
  port 5174 and forwards `/api/*` to the Java API, so the browser sees one origin (no CORS).
- **Mantine 9** for components and styling (option 2), with its PostCSS preset for our own CSS
  modules where needed.
- **TanStack Query** for server data: caching, refetching (the health badge refreshes every
  10 seconds) and loading and error states.
- **Vitest + Testing Library** in jsdom; the tests render components inside the same providers as
  the app.

## Why

Mantine is the fastest way to build the many forms, uploads and tables this app needs, with
accessibility built in rather than added by hand.

## Trade-offs accepted

- The app's look follows Mantine's unless themed; theming is done in one file (`theme.ts`).
- Mantine's CSS adds about 40 kB (gzipped) to the bundle; acceptable for a logged-in app.
- jsdom lacks two browser APIs Mantine uses (`matchMedia`, `ResizeObserver`); the test setup
  stubs them, as Mantine's documentation does.

## Consequences

- Components come from Mantine first; a custom one is written only when Mantine has none.
- Routing (React Router) and login (OIDC with Keycloak) are added in phase 2.

## Revisit when

Mantine gets in the way of a page more than it helps, or the app needs server rendering.
