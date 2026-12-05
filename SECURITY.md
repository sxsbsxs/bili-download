# Security Policy

## Supported versions

Security fixes are applied to the current development branch. No stable release series is currently designated as supported.

## Reporting a vulnerability

Please do not publish exploitable details, credentials, session cookies, or private video links in a public issue.

Use GitHub's **Report a vulnerability** action in the repository Security tab when private vulnerability reporting is available. If that option is unavailable, open a minimal issue asking for a private reporting channel without including exploit details.

Include:
- affected commit or app version;
- Android version and device class;
- impact and reproducible steps;
- a minimal proof of concept that does not expose real accounts or credentials.

Do not test against accounts, devices, or infrastructure you do not own or have permission to test.

## Credential and privacy expectations

- Never attach Bilibili Cookie headers, access tokens, QR authorization payloads, or account identifiers to public reports.
- Redact authorization headers and signed CDN query parameters from logs.
- Report suspected credential leakage or insecure storage privately.
- The app's encrypted local Cookie store is not a guarantee against a compromised or rooted device.
