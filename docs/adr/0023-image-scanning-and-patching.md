# 0023. Images: pinned by digest, scanned by Trivy, patched at build

- **Status:** Accepted
- **Date:** 2026-12-15

## Context

The project runs five images: our own two (the Java API and the model gateway), and Postgres,
LocalStack and Keycloak. Keycloak holds every password and signs every token, so a known
vulnerability in it matters as much as one in our code. Until now, nothing told us about one:
Dependabot proposes new image versions weekly, but waits 14 days after a release
([0018](0018-ci-and-dependency-updates.md)), and GitHub's advisories don't cover images named in a
Compose file. The first scan of our own images found fixable HIGH vulnerabilities in both: glibc
in the base images, OpenSSL and zstd in the Python one, and old libraries bundled inside pip,
which the gateway never uses.

## Options considered

How strict a scan is:

1. **Fail on every fixable HIGH or CRITICAL, in any image.** Good: nothing slips through. Bad: a
   Keycloak or LocalStack finding, which only their next release can fix, would block unrelated
   pull requests.
2. **Report only.** Good: no friction. Bad: easy to ignore.
3. **Split by owner.** Our own images fail CI on fixable HIGH and CRITICAL findings; third-party
   images are reported in GitHub's Security tab.

How our images get fixes:

1. **Wait for rebuilt base images** (Dependabot bumps the digest), listing findings in
   `.trivyignore` meanwhile. Good: builds stay byte-for-byte reproducible. Bad: fixes wait for
   Eclipse and Docker, then for Dependabot's 14 days.
2. **Patch at build.** The runtime stage installs the distribution's security updates.

## Decision

- **Every image is pinned by tag and digest**, in the Compose file as in the Dockerfiles. The
  Java tests read their images from the Compose file, so the two can't drift apart.
- **Trivy scans every image** (option 3 of the first question). In CI, our own images fail on
  any HIGH or CRITICAL vulnerability that has a fix. A separate workflow, `image-scan.yml`, scans
  all five and reports to the Security tab without failing. It runs on pull requests that change
  an image and every Monday, so new advisories appear even when nothing changes.
- **Our runtime images are patched at build** (option 2 of the second question): the runtime
  stage runs `apt-get upgrade`. The gateway's runtime also drops pip: it runs from its own
  virtual environment and installs nothing.
- **Dependabot security updates are on**, so known-vulnerable npm, Gradle and Python
  dependencies get a pull request at once, without the 14-day wait.
- The Trivy action is pinned by commit, like every action, and the Trivy version is set
  explicitly, so a moved tag can't change what runs.

## Why

Security fixes should reach our images within a build, not within weeks; the scan proves they
did. Third-party images get the same visibility without letting someone else's release schedule
block our work.

## Trade-offs accepted

- Two builds a week apart can differ in OS patch level: the base digest is pinned, the updates on
  top are not. The scan of the result is what we rely on.
- A new HIGH advisory can fail CI on a pull request that didn't touch the image. The fix is a
  rebuild (it picks up the patch) or, if no fix exists yet, nothing: unfixed findings don't fail.
- Trivy's vulnerability database is downloaded on each run; a rate limit there can fail a scan.

## Consequences

- An image added to the Compose file is also added to `image-scan.yml`'s list.
- Watching Keycloak's security advisories on GitHub (Watch, then Custom, then Security alerts)
  is the earliest signal; the weekly scan is the backstop.

## Revisit when

The images are deployed and a registry scans them (then the weekly job may move there), or
builds must be reproducible byte for byte.
