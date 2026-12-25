# Atlas Motion 0.1.1 — Android / GrapheneOS field-test preview

Atlas is a personal motion journal, not a monitoring agent. It runs only after the person holding the phone explicitly starts a visible recording session. Nothing has been installed or recorded on your phone. The preview has been smoke-tested on an isolated API 36 emulator with synthetic data, not a physical Pixel: **use synthetic data for the first trial; do not rely on it as your only location history.**

## What changed in 0.1.1

Atlas does not arm its sensors until its foreground notification is posted. Swiping the notice away or tapping Stop ends the current session. Actions address only their original session; a stray or stale dismissal cannot start another recorder. Atlas does not repost a dismissed notice. It checks that the notification and permissions remain present before new data writes and periodically while armed.

A graceful stop writes a reason and, for an active burst, a best-effort interrupted marker stating whether GPS ever acquired a fix. Abrupt process death may preclude a closing record; the history then says the end time is unknown instead of inventing one. Detecting no movement is not proof the phone stayed still. The on-screen history refreshes on changes while visible.

## What the app does

* Waits for significant motion without holding GPS on. A trigger opens a GPS burst (requested interval 10 seconds). Linear acceleration, acceleration deviation, or a confident speed reading extends the burst; 75 seconds without qualifying movement ends it. There is no promise to capture every movement. A wake-up significant-motion sensor is preferred; a fallback acceleration sensor can miss movement while the phone sleeps. Small movements can be missed, and vibration can trigger a false positive.
* Stores time and monotonic device timing, session ID, GPS latitude/longitude and accuracy/speed/bearing/altitude when available, and timestamped acceleration summaries. Motion with no GPS fix is recorded as such; no coordinates are invented. The UI shows recent events and a local north-up scatter sketch of up to the latest 150 records, not a tile map.
* Requires precise foreground location, enabled GPS, and visible notifications. It has no Internet permission, no background-location permission, no receiver on boot, no microphone, no analytics, no automatic export, and no server. Tap **Stop** in the notification or app. OS force-stop/reboot ends recording; resume manually.
* Keeps history until you delete it.
* Asks about jumps of more than 100 miles (as the crow flies) between two good fixes. If both are within 6 km of airports with scheduled flights it suggests that flight; otherwise it asks whether you flew, drove, took a train or something else. Nothing is added until you confirm. Flights can also be added by hand. Flights are drawn as dashed great-circle curves between the airports and other journeys as straight dashes: these are estimates, stored as encrypted `journey` records marked `"estimated": true`, and are not counted in the recorded distance. Airports come from OurAirports (public domain) through `tools/mkairports.py`, and are built into the app.
* AES-256-GCM encrypts each payload under a non-exported Android Keystore key with an independent provider-generated IV. SQLite retains coarse day, order, and ciphertext length in clear. Android OS/filesystem metadata may reveal use times. Android Keystore is not an independent app lock: the unlocked phone owner, a compromised OS, or a live app process is outside this protection. The app disables screenshots and opts out of backup; hardware backing on your handset is unverified.
* Stop recording for an encrypted export, enter a strong unique passphrase (12 characters minimum), then choose the file. **Delete all local history** destroys the local key and rows; exported copies remain. There is no automatic cloud sync or restore.

## Build and identity

Java, native Android views, LocationManager, SensorManager and SQLite. No runtime third-party dependencies. App ID: `dev.three2four.atlas`, min SDK 33, target/compile SDK 35. Import this Gradle project in Android Studio (AGP 8.8.2, compatible Gradle 8.10.2, JDK 17+); no wrapper binary is bundled. Or use a JDK with the compiler and jar tool, Python 3, OpenSSL-compatible Java security, and Google SDK Platform 35 + Build Tools 35.0.0:

    ANDROID_HOME=/path/to/sdk bash build-preview.sh

The command compiles resources/Java/DEX, zipaligns, creates a **local preview key**, signs and verifies the APK, displays packaged permissions and runs JVM tests. Set ANDROID_JAR and BUILD_TOOLS if installed outside standard SDK folders. Preview key stored in build/preview only; not included in this archive. For regular use provision your own stable signing key on a trusted machine **before collecting real data**. APKs signed with a different key cannot update the preview in place; export first or uninstalling will lose local records. The project includes no production signing credentials.

## Reading an encrypted export

Use a private local terminal with JDK 17+:

    java tools/ReadArchive.java local.atlas new-output.ndjson

The reader prompts for the passphrase (never a command-line argument), authenticates the whole archive, then creates a **new plaintext** file. Use a private, non-synced destination; do not share raw routes. Max reader input 256 MiB. Keep encrypted exports and passphrases separate. Format: ATLAS001 (8 bytes), random salt (16), random IV (12), then AES-GCM ciphertext including 16-byte tag; 36-byte header as AAD. PBKDF2-HMAC-SHA256 with 600,000 iterations. UTF-8 NDJSON payload: one event per line. A forgotten passphrase cannot be recovered.

## Verification performed

* Successfully compiled Android resources and Java, converted to DEX, aligned APK, verified APK v3 signature. Manifest inspection: fine/coarse location, post notifications, foreground service, foreground location service; nothing else.
* JVM assertions passed: no activation before movement, debounce expiry/extension, acceleration threshold including NaN, speed uncertainty, archive-reader synthetic roundtrip and modified-ciphertext rejection. No real locations or device data were used.
* API 36 ARM emulator, 18 December 2026: installed preview, launched through its activity, armed via visible Start/confirmation, injected synthetic motion, actual swipe in the notification shade, verified service removal and interrupted/session-end records. Six records before and after additional synthetic motion and GPS while stopped. Explicit restart worked. Revoking notification permission removed the service and reopening the app did not restart recording.
* Prior 0.1.0 API 36 emulator trial separately covered synthetic GPS/acceleration recording, in-app Stop, and reboot while armed. Reboot was not re-run for 0.1.1.
* Not verified: a real Pixel, Android Keystore hardware backing, Doze/wake-sensor behavior, field detection sensitivity and battery use, abrupt real-world interruptions or the on-device export picker. No private routes were inspected.
* The included preview for emulator testing uses the same test signer as the earlier preview. It is not a production release; do not entrust real routes to this signing identity.

## First Pixel / GrapheneOS acceptance pass

1. Open in a **secondary profile with synthetic locations or an explicit short test**, notifications and Sensors enabled. No data should appear with recording off. Try approximate-only location and notifications denied: Start must refuse.
2. Start visibly. Confirm the system's active foreground-service notification, no location while stationary until motion, then timestamps/accuracy outdoors and acceleration summaries. Verify a no-fix burst indoors does not invent a point. Check locked-screen walk, short hand movement and steady vehicle ride. Note missed intervals; test false positives at a stationary desk.
3. Swipe away the notification and, in a separate session, use notification Stop. Move again: records must not grow. Disable GPS and notification permission while running, revoke location, force-stop and reboot. No unexpected restart; gaps must be legible.
4. Export a small synthetic session, decrypt offline, test a wrong passphrase and tampered last byte (must yield no plaintext). Delete all local records, check file unreadability/unusability from app and that the explicitly saved export still decrypts.
5. Before daily use measure stationary vs walking battery delta against the same phone with recording off over matched intervals, and verify screen-off wake/gap rate. Tune the 75 s tail and sensor threshold from measurements. Never export your real routes just to share a bug report.

## Platform references

[Foreground-service start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), [location permissions](https://developer.android.com/develop/sensors-and-location/location/permissions), [Android motion sensors](https://developer.android.com/develop/sensors-and-location/sensors/sensors_motion), [Android Keystore parameters](https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec).
