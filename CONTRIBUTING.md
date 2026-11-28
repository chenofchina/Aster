# Contributing to Aster

Thanks for taking a look at Aster. This is an AI-assisted prototype, not a finished commercial product. Small, focused changes are much easier to review than large rewrites.

## Reporting a bug

Open a GitHub Issue and include:

- Aster version (Settings → About) and APK ABI (`arm64-v8a` or `x86_64`).
- Android version, device model, and whether the VPN is connected.
- Steps to reproduce, expected result, and actual result.
- The exact error text shown in the app. Do **not** paste subscription tokens, node credentials, or full subscription URLs; mask them.
- `adb logcat` excerpts only if they contain no tokens/personal data.

Subscription-import problems should say whether the link is a Clash/Mihomo YAML or a Shadowrocket/Surge-style node list, and which error appears (HTTP status, encoding, first-line, etc.).

## Pull requests

- Keep the existing Material 3 direction and Chinese UI copy unless the change is specifically about them.
- Do not replace the embedded Mihomo/AndroidLibClashLite binaries or add a second proxy core.
- Do not reformat unrelated files or split working code just for aesthetics.
- Add or update a unit test when changing subscription normalization, node conversion, or config patching.
- Run before opening a PR:

```bash
./gradlew :app:testReleaseUnitTest
./gradlew :app:assembleRelease
```

- Explain the user-visible behavior and the verification you actually ran. If something was not tested on a real device, say so.

## Security

Never commit keystores, signing passwords, real subscription URLs, node credentials, private IPs, or logs containing them. If you discover a leak, follow `SECURITY.md` instead of opening a public issue with the secret.

## License

By contributing you agree that your contribution is licensed under the repository's GPL-3.0 license.