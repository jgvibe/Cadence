# Project Rules

- Always target `Cadence.app` and phone `R3CY509CN3E`.
- Don't mess with `debug.keystore`.
- Keep settings collapsed by default.
- Tell me before pushing if something broke.

## Project Scope

- Subprojects: `:app` and `:island-sdk`.
- Target device: `SM-S938W` (`R3CY509CN3E`).
- Single-user, portrait-only Android app (API 34+).

## ADB & Push Policy

- Default to wireless ADB over TCP (`adb tcpip 5555` / `adb connect <host>:5555` as needed; target `-s R3CY509CN3E` or the active TCP endpoint such as `adb-R3CY509CN3E-*._adb-tls-connect._tcp`).
- Do not prompt before reusing an existing TCP target.
- Never run `adb kill-server` or disconnect unrelated devices unless explicitly requested.

## Pre-Authorized Areas

Standing approval (no confirmation prompts required) for:
- Kotlin/Compose UI, ViewModels, state, and navigation.
- `AndroidManifest.xml` notification and package-visibility updates.
- Watchtower rule, history, and persistence code.
- `./gradlew :app:compileDebugKotlin`, unit tests, debug APK builds, and TCP `adb install -r` to `R3CY509CN3E`.

## Hard Gates

Always ask before:
- File or directory deletions.
- Git history rewrites, force pushes, branch resets, or remote pushes.
- Edits outside `Cadence-main`.
- New dependencies or signing/release configuration changes.
