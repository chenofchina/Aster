# Security Policy

## Reporting a vulnerability

Please report security issues privately through GitHub's **Security → Report a vulnerability** flow for this repository. Do not open a public issue containing credentials, subscription URLs, tokens, private IPs, or exploit details.

Include:

- Affected Aster version and commit.
- Android version/device or emulator ABI.
- Reproduction steps and impact.
- Whether the issue exposes subscription data, VPN traffic, local files, or signing material.

## Scope notes

- Aster embeds Mihomo and AndroidLibClashLite. Vulnerabilities in those upstream projects should also be reported to their maintainers; this repository can track the dependency update.
- The app downloads user-supplied subscription URLs. It intentionally allows cleartext HTTP for subscriptions because many providers still serve HTTP; users should prefer HTTPS links.
- Debug builds are signed with the Android debug keystore and must not be distributed as production releases.
- Subscription URLs and provider credentials are user data. They must never be committed or attached to issues.

## Supported versions

Only the latest tagged release is supported with security fixes while the project is in prototype status.