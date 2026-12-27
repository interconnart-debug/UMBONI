# UMBONI 2.1 — Flo-Style Dual-APK Architecture, Security & Test Report

## 1. Shared Codebase & Dual APK Packaging (v2.1 / versionCode 5)
UMBONI uses one shared Kotlin/Jetpack Compose codebase with identical database schema, security rules, pairing engine, calendar, reporting, and one-way synchronization (`INITIATOR -> RECEIVER`):

| Artifact | Application ID | Launcher Label | Role | Size | SHA-256 |
| --- | --- | --- | --- | --- | --- |
| `apk-distribution/UMBONI-INITIATOR.apk` | `com.umboni.initiator` | `UMBONI Initiator` | Primary authoritative writer | `8,150,501` bytes (`8.15 MB` / `7.77 MiB`) | `6893d49edf7ddd86bd17b148e42dc2fd14319c13a2b96475815223c0a91477da` |
| `apk-distribution/UMBONI-RECEIVER.apk` | `com.umboni.receiver` | `UMBONI Receiver` | Strict read-only spouse companion | `8,150,497` bytes (`8.15 MB` / `7.77 MiB`) | `2918ea883398418fdedf070cc706bfd3585d7de582c3b2d95818d00bfaccbb83` |

Both packages are signed with APK Signature Scheme v2 (`debug.keystore` SHA-1: `c48c5012f03d9bae02c50d2fe4969ffbe95946f6`), verified with `aapt2`, `apksigner`, `unzip -tq`, and `sha256sum -c`. Both are well below the 15 MB target.

Because each APK has a distinct `applicationId`, they can be installed side-by-side on one Android device (isolated Room DB, Keystore, preferences, and accounts) or on two separate devices.

> **Preview Note:** Inside Google AI Studio's live preview environment, `:app` builds as `com.aistudio.umboni.kvrxqp`. The active role is strictly governed by `/pairs/{pairId}.initiatorUid` when paired (or `BuildConfig.DEFAULT_ROLE` when unpaired).

## 2. Entry Security & Optional Email Pairing (New in v2.1)
- **No Email Sign-In on Launch:** Opening either app never displays an email login or registration screen. Users go straight into their workspace using a stable local identity (`local_<16hex>`), while existing installations already signed into Firebase keep their exact UID, paired devices, history, and settings without migration loss.
- **Local App-Entry Security (`UmboniSecurityManager`):** Supports **No lock**, **PIN** (4–8 digits), or **Password** (6–64 characters) stored with salted PBKDF2WithHmacSHA256 + Android Keystore AES-256-GCM encryption, plus optional native **BiometricPrompt** unlock where supported.
- **Six Pairing Methods (`PairingSheet.kt`):**
  1. **QR Code** (no email required)
  2. **Invitation Code** (no email required)
  3. **Wi-Fi Direct** (no email required)
  4. **Bluetooth / BLE** (no email required)
  5. **Local Wi-Fi / Mobile Hotspot** (no email required)
  6. **Email (Optional)** — Used strictly to identify and verify the intended partner via free Google OAuth; never auto-grants access and always requires mutual approval plus an invite code.
- **Seamless Local-to-Cloud Upgrade:** If a local-mode user optionally verifies their email inside Pairing, `migrateLocalRecordsFrom()` preserves existing local Room records when switching to the verified cloud scope.
- **Paid API / SMTP Limitation:** No paid email-verification APIs, subscription auth providers, or mandatory email gateways are used. Sending automated verification emails directly would require a user-hosted SMTP server; the built-in optional Email Pairing flow uses free Google OAuth to verify email ownership.

## 3. Flo-Style Authority & Security Model
- **Authoritative Primary App (`INITIATOR`):** Full CRUD for advances (accepted, declined, pending, withdrawn), shared daily activity logs (no-advance, not-interested), calendar edits/deletes, weekly/monthly/annual reports, `.docx`/`.xlsx` exports, pairing invite creation, and privacy/security controls.
- **Read-Only Companion App (`RECEIVER`):** Enforced across **three independent layers**:
  1. **Firestore Security Rules (`firestore.rules`, deployed to `gen-lang-client-0027526360`):** `isActivePairInitiator(pairId)` restricts `create`, `update`, and `delete` on `/advances` and shared `/dailyActivities` to the active Initiator UID. Receiver gets read-only access to shared records (`shareWithPartner == true` for daily logs). Unilateral role swaps are rejected. `EMAIL_PAIRING` enforces verified `creatorEmail` and `targetEmail`, while non-email invites never require email claims.
  2. **Repository Layer (`UmboniRepository.kt`):** Guarded write methods reject Receiver calls and run cleanly in local-only mode when not signed into optional email pairing.
  3. **UI Layer (`MainActivity.kt`, `HomeScreen.kt`, `RecordScreen.kt`, `CalendarScreen.kt`, `PairingSheet.kt`, `SettingsScreen.kt`):** `RECORD` tab is removed on Receiver, `AuthScreen` is removed from startup, and Settings shows `Disconnect Optional Email` only when verified.
- **Private Notes Isolation:** Strictly owner-only under `/users/{uid}/privateNotes/{noteId}` and excluded from reports/exports.
- **Gender-Neutral Design:** Both apps offer Neutral, Masculine-inspired, Feminine-inspired, and Custom themes, Light/Dark modes, custom accent colors, and font scaling. Optional gender selection never affects permissions.

## 4. Secure Mutual-Approval Role Transfer
Role Transfer swaps `initiatorUid` / `receiverUid` (and `partnerARole` / `partnerBRole`) **only** when:
1. Initiator or Receiver exports/confirms a local JSON backup (`Backup JSON` in **Settings → Role Transfer**).
2. A `/roleTransferRequests/{requestId}` document is created with `backupConfirmed = true`, `status = "PENDING"`, and `approvedByUids = [requesterUid]`.
3. The other partner explicitly approves, executing an **atomic Firestore batch** that transitions the request `PENDING -> COMPLETED` and updates `/pairs/{pairId}`.
   - Firestore rules cross-validate with `get()` + `getAfter()` to prevent unilateral swaps or replays.
   - All historical records keep their original `initiatorUid`, `receiverUid`, `pairId`, and `memberUids` attribution.

## 5. GitHub Release & Firebase Console Setup
- **GitHub Releases:** Push this repo to `https://github.com/interconnart-debug/UMBONI` (`main` branch). `.github/workflows/publish-apk.yml` verifies `apk-distribution/UMBONI-INITIATOR.apk` and `UMBONI-RECEIVER.apk`, uploads Actions artifacts, creates/updates releases `umboni-initiator-v2.1` and `umboni-receiver-v2.1`, downloads both back, and verifies ZIP headers and SHA-256 checksums.
  - Expected direct download URLs after push & workflow completion:
    - `https://github.com/interconnart-debug/UMBONI/releases/download/umboni-initiator-v2.1/UMBONI-INITIATOR.apk`
    - `https://github.com/interconnart-debug/UMBONI/releases/download/umboni-receiver-v2.1/UMBONI-RECEIVER.apk`
- **Google Sign-In Note (Optional Email Pairing Only):** For native Credential Manager one-tap sign-in on standalone APKs, register `com.umboni.initiator` and `com.umboni.receiver` with SHA-1 `c48c5012f03d9bae02c50d2fe4969ffbe95946f6` (or your release upload keystore SHA-1) in Firebase Console (`gen-lang-client-0027526360`) and update `app/google-services.json`. Browser OAuth fallback works immediately.
- **Release Signing Secrets (Optional):** To build release-signed APKs in GitHub Actions from source instead of publishing `apk-distribution/`, configure `UMBONI_KEYSTORE_BASE64`, `UMBONI_STORE_PASSWORD`, and `UMBONI_KEY_PASSWORD`.

## 6. Honest Verification Status Matrix (v2.1)
| Check / Scenario | Status | Evidence / Layer |
| --- | --- | --- |
| Unauthenticated access denied across all collections | **PASS** | `firestore.test.js` (Emulator, 8/8 passed) |
| Profile isolation & personalization on both apps | **PASS** | `firestore.test.js` (Emulator) |
| Private notes strictly owner-only & excluded from exports | **PASS** | `firestore.test.js` + `UmboniCoreTest` OOXML test |
| Initiator full CRUD; Receiver strictly read-only on `/advances` & `/dailyActivities` | **PASS** | `firestore.test.js` + `UmboniTab.visibleTabs` unit test |
| Initiator-only invite creation; mutual approval; disconnect/revoke | **PASS** | `firestore.test.js` (Emulator) |
| `INVITE_CODE` requires no email; `EMAIL_PAIRING` enforces verified creator/target emails | **PASS** | `firestore.test.js` Test 8 (Emulator) |
| Unilateral role swap rejected; atomic mutual-approval Role Transfer preserves history | **PASS** | `firestore.test.js` (Emulator) |
| Local PIN/password switching, local profile persistence, stable local ID, 6 pairing methods | **PASS** | `./gradlew :app:testDebugUnitTest` (Robolectric JVM) |
| `AuthScreen` removed from app launch | **PASS** | Verified via `grep -rn AuthScreen app/src/main/java/` |
| Live Firestore rules deployment (`gen-lang-client-0027526360`) | **PASS** | `fax.DeployRules` succeeded |
| Dual APK compilation, `< 15 MB` size, `aapt2`, `apksigner` v2, `unzip -tq`, `sha256sum` | **PASS** | Both APKs verified (`8.15 MB` each, v2.1 / code 5) |
| GitHub push & live GitHub Releases publication (v2.1) | **NOT TESTED** | No `.git`/`gh` in container; user must push via AI Studio GitHub panel |
| Dual APKs installed side-by-side / on 2 physical Android devices | **NOT TESTED** | No Android emulator or ADB available in container |
| Hardware pairing (Wi-Fi Direct, BLE, Local Wi-Fi/Hotspot, camera QR scan) | **NOT TESTED** | Requires physical Android radios & cameras |
| Native BiometricPrompt & live optional Email Pairing OAuth on physical phones | **NOT TESTED** | Requires physical biometric sensor & device browser/Play Services |
| Automated direct email delivery via SMTP | **NOT TESTED / NOT INCLUDED** | No paid email APIs; requires user-hosted SMTP server |
