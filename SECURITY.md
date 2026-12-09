# Security policy

## Supported versions

Tally has not had a public release yet. Once published, security fixes go to the latest `1.x` release (and to the latest
`1.0.0-rc` while it is the newest). Earlier `0.x` tags are internal milestones and are not supported.

## Reporting a vulnerability

Please **do not open a public issue** for a vulnerability. Use GitHub's private reporting:
<https://github.com/kdanzoff/tally-feature-flags/security/advisories/new> ("Report a vulnerability" on the repository's
Security tab).

Include the affected module and version, a description or proof of concept, and the impact you see. You can expect an
acknowledgement within 7 days and a status update within 30 days; fixes are released as patch versions and credited to the
reporter unless you prefer otherwise.

## Scope

In scope: Tally's own code (`tallyff-*` artifacts), including leaks of secrets or user context into logs or messages, context
mix-ups between runtimes, and unsafe defaults. Out of scope: vulnerabilities in PostHog, GrowthBook, OpenFeature, Spring or
other dependencies (report them upstream; tell us if Tally needs a dependency bump). See also
[`docs/guide/security.md`](docs/guide/security.md) for what leaves your process and how secrets are handled.
