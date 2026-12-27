# UMBONI 2.2 — Flo-Style Dual-APK Architecture, Security & Test Report

## 1. Shared Codebase & Dual APK Packaging (v2.2 / versionCode 6)
UMBONI uses one shared Kotlin/Jetpack Compose codebase with identical database schema, security rules, pairing engine, calendar, reporting, and one-way synchronization (`INITIATOR -> RECEIVER`):

| Artifact | Application ID | Launcher Label | Role | Size | SHA-256 |
| --- | --- | --- | --- | --- | --- |
| `apk-distribution/UMBONI-INITIATOR.apk` | `com.umboni.initiator` | `UMBONI Initiator` | Primary authoritative writer | `8,166,885` bytes (`8.17 MB` / `7.79 MiB`) | `a82c7ab9912463864ba50df87d651ecd000c3cefef6812a55bf0a7b8bad9f5ee` |
| `apk-distribution/UMBONI-RECEIVER.apk` | `com.umboni.receiver` | `UMBONI Receiver` | Strict read-only spouse companion | `8,166,881` bytes (`8.17 MB` / `7.79 MiB`) | `7ad7c033c207b11c284081db4a84c8f9b2038a26f7443ccfa3fe7b80eb51f828` |

Both packages are signed with APK Signature Scheme v2 (`debug.keystore` SHA-1: `c48c5012f03d9bae02c50d2fe4969ffbe95946f6`), verified with `aapt2`, `apksigner`, `unzip -tq`, and `sha256sum -c`. Both are well below the 15 MB target.

## 2. Entry Security & All 7 Pairing Methods (v2.2)
- **Zero Email, Registration, or Google Sign-In on Launch:** Both apps open straight into the workspace using a persistent local scope (`local_<16hex>`). Existing Firebase-signed-in installs preserve their exact UID, pairs, history, and settings.
- **Local App-Entry Security (`UmboniSecurityManager`):** Supports **No lock**, **PIN** (4–8 digits), or **Password** (6–64 chars) protected with salted PBKDF2WithHmacSHA256 + Android Keystore AES-256-GCM, plus optional native **BiometricPrompt**.
- **7 Distinct Methods inside `Pair Device` (`PairingSheet.kt`):**
  1. **Bluetooth / BLE** — Direct offline nearby discovery & pairing (no account required).
  2. **QR Code** — Temporary 1-hour QR payload (no account required).
  3. **Wi-Fi Network / Mobile Hotspot** — Direct LAN socket handshake (no internet/account required).
  4. **Wi-Fi Direct** — Peer-to-peer radio link with no router or internet (no account required).
  5. **Google Sign-In** — Authenticates Google account strictly to verify pairing partner identity; never auto-grants access.
  6. **Invitation Code** — Cryptographically random `SecureRandom` temporary 1-hour expiring code (no account required).
  7. **Email Identification** — Identifies intended partner by email strictly inside pairing; never used for app login.
- **Hardened Pairing Security:**
  - Explicit mutual approval with partner identity, pairing method, verified email (when present), and remaining expiry countdown displayed before approval.
  - Self-pairing blocked; expired or already-used codes rejected; duplicate active connections blocked until disconnected/revoked.
  - One-tap **Disconnect** and **Revoke Access** controls on both devices.
  - Google Sign-In or Email Identification alone never establishes a connection.
- **Free Tech & Hosting Transparency:**
  - No paid APIs, subscription SDKs, or mandatory email gateways.
  - Bluetooth/BLE, Wi-Fi Direct, and Local Wi-Fi run directly offline.
  - Google Sign-In / Email ID verify identity only and do not themselves transmit records; remote sync uses free-tier Firebase Firestore (or any self-hostable backend). Automated email delivery requires a user-hosted SMTP server.

## 3. GitHub Release URLs (After Push)
- `https://github.com/interconnart-debug/UMBONI/releases/download/umboni-initiator-v2.2/UMBONI-INITIATOR.apk`
- `https://github.com/interconnart-debug/UMBONI/releases/download/umboni-receiver-v2.2/UMBONI-RECEIVER.apk`

## 4. Honest Verification Status Matrix (v2.2)
| Check / Scenario | Status | Evidence |
| --- | --- | --- |
| Firestore security rules (incl. `INVITE_CODE`, `EMAIL_PAIRING`, `GOOGLE_SIGN_IN`) | **PASS** | `firestore.test.js` (Emulator, 8/8 passed) |
| Live Firestore rules deployment (`gen-lang-client-0027526360`) | **PASS** | `fax.DeployRules` succeeded |
| Deduplication, OOXML exports, QR matrix, role enforcement, local PIN/password/profile, all 7 methods | **PASS** | `./gradlew :app:testDebugUnitTest` (Robolectric JVM, 8/8 passed) |
| `AuthScreen` removed from app launch | **PASS** | Verified via `grep -rn AuthScreen app/src/main/java/` |
| Dual APK build, `< 15 MB`, `aapt2`, `apksigner` v2, `unzip -tq`, `sha256sum` | **PASS** | Both APKs verified (`8.17 MB` each, v2.2 / code 6) |
| GitHub push & live v2.2 GitHub Releases publication | **NOT TESTED** | No `.git`/`gh` in container; push via AI Studio GitHub panel |
| Physical dual-device pairing (BLE, Wi-Fi Direct, Local Wi-Fi, QR scan, Google OAuth, biometrics) | **NOT TESTED** | No Android emulator, ADB, or physical radios in container |
| Automated direct email delivery via SMTP | **NOT TESTED / NOT INCLUDED** | Requires user-hosted SMTP server; no paid email APIs |
