# UMBONI 2.3 — Combined Initiator & Receiver Architecture, Security & Test Report

## 1. Shared Codebase & Dual APK Packaging (v2.3 / versionCode 7)
UMBONI uses one shared Kotlin/Jetpack Compose codebase with preserved package IDs, existing Room database (non-destructive `MIGRATION_2_3`), Firebase/Firestore backward compatibility, role authority, calendar, reporting, and one-way synchronization (`INITIATOR -> RECEIVER`):

| Artifact | Application ID | Launcher Label | Role | Size | SHA-256 |
| --- | --- | --- | --- | --- | --- |
| `apk-distribution/UMBONI-INITIATOR.apk` | `com.umboni.initiator` | `UMBONI Initiator` | Primary authoritative writer | `8,248,805` bytes (`8.25 MB` / `7.87 MiB`) | `db47e8baf071a15c3668bc2061f743c2a2302a5407741774ff20534f817fc0cb` |
| `apk-distribution/UMBONI-RECEIVER.apk` | `com.umboni.receiver` | `UMBONI Receiver` | Strict read-only spouse companion | `8,248,801` bytes (`8.25 MB` / `7.87 MiB`) | `92a7ca7086a61232878642fe11b7f12619ffcbbccd5eccc49bc3f9078f7f1d32` |

Both packages are signed with APK Signature Scheme v2 (`debug.keystore`), verified with `aapt2`, `apksigner`, `unzip -tq`, and `sha256sum`, contain zero broad storage permissions (`READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE`), and are well below the 15 MB target.

## 2. New in v2.3
- **Automatic 3-Attempt-Per-Method Pairing (`AutoPairOrchestrator.kt`):**
  - Cycles across `BLE -> Wi-Fi Direct -> Local Wi-Fi / Hotspot -> QR Code -> Invite Code -> Google Sign-In` with bounded retry delays.
  - Retries each method up to **3 times** before switching.
  - Immediately stops all alternative attempts once verified authenticated pairing succeeds and prevents duplicate active pairings.
- **QR Gallery Picker (Zero Storage Permission):**
  - Uses Android's `ActivityResultContracts.PickVisualMedia(ImageOnly)` inside `Pair Device -> QR Code` with no broad storage permission requested.
  - *Transparency note:* Offline image-bitmap QR decoding is not bundled (avoids adding large ML/ZXing binaries that bloat APK size); users enter the displayed code under Invitation Code.
- **Offline-First Private Chat (`ChatScreen.kt` + `PairingManager.kt` + `UmboniDatabase` v3):**
  - Non-destructive `MIGRATION_2_3` adds `chat_messages` while preserving all existing `advances`, `daily_activities`, `offline_sync_queue`, and `pair_connections` records.
  - Pair-scoped history, delivery badges (`Queued`, `Sent`, `Delivered`, `Failed`), optional activity-linked message context ("Chat" action on advance items), and direct offline Wi-Fi/Hotspot TCP relay on port `47833`.
- **Optional Supabase Cloud Sync (`SupabaseSyncClient.kt` + `supabase/schema.sql`):**
  - Uses zero-bloat `HttpURLConnection` + `org.json` against PostgREST.
  - Reads ONLY `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` via `BuildConfig` (from `.env` / AI Studio Secrets panel / GitHub Actions secrets).
  - Actively rejects any `sb_secret_*` or `service_role` key at both Gradle build time and runtime.
  - Dedicated PostgreSQL schema + RLS policies enforcing Initiator write authority, Receiver read-only access, owner-only private notes, and pair-scoped private chat are provided in `supabase/schema.sql`.
  - When unconfigured, both APKs gracefully remain in full local offline mode with zero crashes.

## 3. Supabase Setup Instructions (For Live Cloud Sync)
Configured default public project URL: `https://fskbodpyuismkuehnxfy.supabase.co` (verified reachable — HTTP `401` without key).
1. In your dedicated UMBONI Supabase project, open the **SQL Editor** and run `supabase/schema.sql`.
2. Add `SUPABASE_PUBLISHABLE_KEY` (never the Secret or `service_role` key) to:
   - The **AI Studio Secrets panel** (for local/preview builds), and
   - **GitHub Actions Repository Secrets** (for CI APK builds in `.github/workflows/publish-apk.yml`).
3. Rebuild both APKs to embed the publishable key and tap **Settings → Check Supabase Connection**.

## 4. GitHub Release URLs (After Push)
- `https://github.com/interconnart-debug/UMBONI/releases/download/umboni-initiator-v2.3/UMBONI-INITIATOR.apk`
- `https://github.com/interconnart-debug/UMBONI/releases/download/umboni-receiver-v2.3/UMBONI-RECEIVER.apk`

## 5. Honest Verification Status Matrix (v2.3)
| Check / Scenario | Status | Evidence |
| --- | --- | --- |
| Auto-pair 3-attempt switching, stop-on-success, duplicate skip | **PASS** | `UmboniCoreTest` (Robolectric JVM) |
| Supabase secret/`service_role` key blocking & unconfigured offline fallback | **PASS** | `UmboniCoreTest` + repo grep check |
| Supabase endpoint reachability (`fskbodpyuismkuehnxfy.supabase.co`) | **PASS** | Unauthenticated `curl` returned HTTP `401` (live PostgREST endpoint) |
| Deduplication, OOXML exports, QR matrix, role enforcement, local PIN/password/profile, 7 methods | **PASS** | `./gradlew :app:testDebugUnitTest` (13/13 total tests passed) |
| Dual APK build, `< 15 MB`, `aapt2`, `apksigner` v2, `unzip -tq`, `sha256sum`, zero broad storage perms | **PASS** | Both v2.3 APKs verified (`8.25 MB` each, code 7) |
| Default preview package build (`compile_applet`) | **PASS** | Compiled cleanly |
| Live Supabase SQL apply, Auth, RLS & remote sync round-trip | **NOT TESTED** | `SUPABASE_PUBLISHABLE_KEY` must be configured via Secrets panel / CI secrets |
| Physical dual-device pairing, BLE, Wi-Fi Direct, Hotspot LAN chat, QR scan, biometrics | **NOT TESTED** | No Android emulator, ADB, or physical radios in container |
| GitHub push & live v2.3 GitHub Releases publication | **NOT TESTED** | No `.git`/`gh` in container; push via AI Studio GitHub panel |
