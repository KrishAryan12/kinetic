# Security policy

Kinetic stores sensitive health data, so security reports are taken seriously.

## Supported versions

Only the latest version on `main` gets fixes.

## Reporting a vulnerability

Please **don't open a public issue**. Use GitHub's
[private vulnerability reporting](../../security/advisories/new) instead, and include:

- what an attacker could do, and what they would need (physical access, another app on the device, network position)
- steps to reproduce, or a proof of concept
- the app version and Android version

Expect an acknowledgement within a week. Fixes ship in a new version, and the advisory is published once users have had
time to update.

## Scope

In scope: the encrypted database and its key handling, encrypted backups, exported files, deep links and exported
components (widget, tile, shortcuts), OAuth token handling, and any path by which data could leave the phone.

Out of scope: rooted devices, and issues in Google Health, Gemini Nano/AICore or Open Food Facts themselves.

## Design notes

- Database: SQLCipher (AES-256), keyed with 32 random bytes used as a raw key, wrapped by the Android Keystore.
- Backups: PBKDF2-SHA256 (310,000 iterations) and AES-256-GCM, with a passphrase only the user knows.
- No backend, analytics or crash reporting.
