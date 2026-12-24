# UMBONI — Dual-APK Architecture, Deployment & Test Report

## 1. Shared Codebase & Dual APK Packaging
UMBONI uses one shared Kotlin/Jetpack Compose codebase with identical database schema, security rules, pairing engine, calendar, reporting, and two-way synchronization:
- `UMBONI-INITIATOR.apk` (`applicationId = com.umboni.initiator`, label: `UMBONI Initiator`)
- `UMBONI-RECEIVER.apk` (`applicationId = com.umboni.receiver`, label: `UMBONI Receiver`)

Because both packages use distinct Android `applicationId` values, they can be installed independently side-by-side on **one Android device** with isolated private storage, Room databases, Keystore aliases, and accounts—or installed separately on two devices in any combination (`Initiator + Receiver`, `Receiver + Initiator`, `Initiator + Initiator`, `Receiver + Receiver`).

> **Important**: Inside Google AI Studio's live preview environment, `:app` builds as a single package (`com.aistudio.umboni.kvrxqp`) without Gradle product flavors. Users can switch between `Initiator` and `Receiver` dashboard presentations directly in **Settings → Profile & Role Presentation** without losing any data or changing permissions. To generate both signed release APKs (`UMBONI-INITIATOR.apk` and `UMBONI-RECEIVER.apk`), push this repository to `umboni-android` on GitHub and tag a release (`v1.0.0`) so `.github/workflows/build-umboni-apks.yml` builds and publishes both APKs with `SHA256SUMS.txt`.

## 2. Backend & Self-Hosted Deployment
- **Provisioned Cloud Backend**: Firebase Firestore (Enterprise edition, named database `ai-studio-android-umboni-095bbdf6-bb31-4dde-b437-004683960ed2`) with Google Sign-In via Jetpack Credential Manager.
- **Security Rules**: Enforced by `firestore.rules` (default deny, mutual consent pairing, equal two-way advances, terminal `WITHDRAWN` lock, strict owner-only `/users/{uid}/privateNotes`).
- **Self-Hosted / Local Option**: Run the included Firebase Emulator Suite locally (`firebase emulators:start --only firestore`), or swap `UmboniRepository` to point to a self-hosted HTTPS/WSS endpoint.

## 3. Initial Pairing & GitHub Secrets Setup
Before triggering a GitHub Release, add these repository secrets in GitHub:
- `UMBONI_KEYSTORE_BASE64`: Base64-encoded release `.jks` keystore
- `UMBONI_STORE_PASSWORD`: Keystore password
- `UMBONI_KEY_PASSWORD`: Key alias password

For `com.umboni.initiator` and `com.umboni.receiver`, register both package names and your release keystore SHA-1 / SHA-256 fingerprints in your Firebase Console and update `app/google-services.json`.

## 4. Verification Status Matrix (Honest Reporting)
| Scenario | Status | Verification Layer |
| --- | --- | --- |
| TEST 1: Partner A initiates → Partner B accepts | PASS | Firestore rules test + Robolectric JVM unit test |
| TEST 2: Partner A initiates → Partner B declines | PASS | Firestore rules test + Robolectric JVM unit test |
| TEST 3: Partner B initiates → Partner A accepts | PASS | Firestore rules test + Robolectric JVM unit test |
| TEST 4: Partner B initiates → Partner A declines | PASS | Firestore rules test + Robolectric JVM unit test |
| TEST 5: Partner A initiates → Pending response | PASS | Firestore rules test + Robolectric JVM unit test |
| TEST 6: Partner B initiates → Pending response | PASS | Firestore rules test + Robolectric JVM unit test |
| TEST 7: Both partners initiate separately & respond | PASS | Robolectric analytics + Firestore rules test |
| TEST 8: Dual APKs installed side-by-side on 1 physical phone | NOT TESTED | Requires physical Android device & signed dual APKs from GitHub Actions |
| TEST 9: Same APK variant on 2 physical phones | NOT TESTED | Requires two physical Android devices |
| TEST 10: All 4 pairing methods on hardware (BLE/Wi-Fi Direct/Hotspot/QR) | NOT TESTED | QR encoder unit-tested; BLE/Wi-Fi Direct/Hotspot require physical Android radios |
| TEST 11: Local offline sync without internet | NOT TESTED | Offline Room queue verified on JVM; P2P radio sync requires 2 physical devices |
| TEST 12: Remote sync across two internet connections | NOT TESTED | Requires 2 signed-in physical devices |
| TEST 13: Offline create → restore network → auto sync | PASS (JVM queue logic) / NOT TESTED (live radio) | Room queue & ConnectivityManager callback implemented |
| TEST 14: No advance counted twice | PASS | Robolectric `ReportAnalytics` deduplication test |
| TEST 15: Private notes never exposed to partner or reports | PASS | Firestore rules test + OOXML `.docx`/`.xlsx` exporter unit test |
| TEST 16: Either partner can disconnect & revoke access | PASS | Firestore rules test |
| TEST 17: Both roles can generate & export `.docx` and `.xlsx` reports | PASS | Robolectric OOXML ZIP structure unit test |
