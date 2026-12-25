# Cadence Rules

## Style & Behavior
- Short, direct answers. No fluff or verbosity.
- Do exactly what the prompt asks. Do not suggest or add unrequested features (only suggest technical fixes that make your job easier).
- Single-user app for Jeff only. No multi-user features, no inbox screen on `:wear`.
- Preserve existing persistence keys, schemas, and wire contracts unless explicitly asked to change them.

## Scope & Hardware
- Modules: `:app`, `:wear`, and `:island-sdk`.
- Pre-authorized within the requested module: Kotlin/Compose UI, ViewModels, state, persistence, Watchtower rules/receivers/workers, and `AndroidManifest.xml`.
- Target devices ONLY:
  - Phone: Samsung Galaxy S25 Ultra (`SM-S938W`, serial `R3CY509CN3E`)
  - Watch: Samsung Galaxy Watch 8 (44mm)
- Never suggest other phone/watch sizes or generic form factors.

## Build, Git & Device Safety
- Never commit, release, push, or reset Git history unless explicitly told.
- Never touch `debug.keystore` or edit files outside `Cadence`. Only edit signing configs if explicitly requested.
- Never push the wrong APK to the wrong device (`:app` -> S25 Ultra, `:wear` -> Watch 8). If a prompt sounds like a cross-push, STOP and double-check with Jeff first.
- After every edit, compile and run unit tests for the edited module only (`:app:testDebugUnitTest :app:assembleDebug` or `:wear:testDebugUnitTest :wear:assembleDebug`).
- Never run `adb install` or push to a device unless explicitly asked. Do not run `adb kill-server`.