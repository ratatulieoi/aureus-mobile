# Aureus codebase reference

[Aureus v2.5.6](https://github.com/ratatulieoi/aureus-mobile/releases/tag/v2.5.6) is the current release. Its Android APK runs React in a Capacitor WebView. This branch starts at `f38ec16` and replaces that runtime with a native Android candidate, **0.1.0**. The candidate has not shipped.

[behavior.md](behavior.md) covers the Indonesian UI, financial and date rules, and recovery steps. Native storage, Compose screens, and the updater are still being integrated. The checks below are release requirements, not passing results.

## Runtime and source boundaries

The Android application ID and namespace remain `com.aureus.moneytracking`. The native UI uses Kotlin, Jetpack Compose, and Material 3. The app keeps financial records on the device. It has no financial backend or account sync. Android cloud backup and device transfer are disabled in the manifest and `res/xml` extraction rules.

The following paths are relative to `android/app/src/main/java/com/aureus/moneytracking/`.

| Path | Responsibility |
| --- | --- |
| `contract/NativeContracts.kt` | Ledger records, state, repository operations, queries, and file format versions. |
| `ui/ScreenContract.kt` and `ui/` | Compose screen state, entry requests, navigation, and actions on the displayed ledger. |
| `domain/` | Validation, calendar conversion, ledger queries, subscription reconciliation, reminder planning, calculator, voice parsing, and file formats. |
| `storage/` | Process-wide repository and native ledger encoding. All financial writes go through `LedgerRepository`. |
| `migration/` | Read the old WebView profile, preserve the source, and select a ledger for conversion. |
| `platform/` | Android speech recognition, document access, file sharing, alarms, and legacy notification cleanup. |

The `com.capacitorjs.plugins.localnotifications` receiver names let Android route pending events from the old APK. They do not load Capacitor. `android/app/build.gradle` stages only native resources and `assets/migration/legacy-webstorage.html`. There is no web build or Capacitor sync step.

`src/domain/` and `src/platform/` retain 33 TypeScript files, including 16 reference suites. They run only in development and CI. They neither ship in the APK nor test Kotlin. To check those counts, run these commands at the repository root:

```sh
git ls-files 'src/domain/*' 'src/platform/*' | wc -l
git ls-files 'src/domain/*.test.ts' 'src/platform/*.test.ts' | wc -l
```

## Ledger and migration

`LedgerRepositoryFactory.create` supplies one repository per process. `LedgerState` distinguishes loading, migration review, recovery, and a ready snapshot. Forms must use the generation they opened against. A restore requires the exact state shown before import. A replacement invalidates earlier drafts and permission callbacks, even if record IDs match. Report a save only after `WriteResult.Committed`. A scheduling failure does not undo a committed write.

`NativeLedgerCodec` separates the storage envelope `nativeSchemaVersion: 2` from the numeric ledger `version: 7`. The envelope includes a generation, migration metadata, and a SHA-256 integrity check. The checksum does not encrypt the data. `LedgerFiles` verifies the staged bytes and checks the previous revision before it replaces `ledger.json` by atomic rename.

`Validation.kt` checks the entire ledger, including IDs, account references, transfer fields, budgets, and reminder assignments. Amounts use `Long` in whole Rupiah. `LedgerQueries` uses `BigInteger` for totals. `CalendarDates` separates transaction instants from local subscription dates. `SubscriptionEngine` uses `renewal_<subscriptionId>_<YYYY-MM-DD>` to prevent duplicate expenses when reconciliation runs again.

The in-place upgrade must preserve the existing installation and its WebView profile:

1. `LegacyWebStorageReader` reads the default `https://localhost` profile in the foreground. The temporary WebView blocks network access. A fresh install with no prior profile needs no WebView.
2. The reader verifies the raw capture in `noBackupFilesDir/aureus/legacy-archive.json`. On retry it compares the archive with the live source. Background receivers must not start migration.
3. `LegacyMigration` selects the newest present key from `aureusLedgerV6` through `aureusLedgerV3`. It uses the `transactions` and `subscriptions` arrays only if no combined ledger exists. A corrupt or unsupported ledger must not fall back to a mirror.
4. If sources conflict, preserve both. If an upgrade finds missing, unreadable, or invalid data, enter recovery instead of writing an empty ledger. Show conversion notices for review before accepting changes. After a verified commit, subsequent launches must use `noBackupFilesDir/aureus/ledger.json`.

## Backup and file boundaries

`BackupCodec` writes JSON `7.0` and accepts `2.0`, `3.0`, `4.0`, `5.0`, `6.0`, and `7.0`. These are file versions, not Android versions. Version `7.0` adds accounts, transfer details, favorites, budgets, the budget start day, and theme. The codec checks the export timestamp and declared counts and decodes its own output before returning it. Reject an invalid file as a whole. Confirmed restore replaces the ledger and disables reminder delivery. In-place migration preserves the stored preference.

`platform/BackupFiles.kt` limits UTF-8 backup imports and exports to 16 MiB. The raw migration archive and monthly CSV are not restorable backups. `CsvExport` quotes cells, uses CRLF and a UTF-8 BOM, and protects text against spreadsheet formulas. Treat all exports as sensitive. The Android document picker needs no broad storage permission. Two non-exported providers grant temporary read access to separate cache paths:

- `res/xml/file_paths.xml` exposes `aureus-exports/` for shared files.
- `res/xml/update_paths.xml` exposes `aureus-update/verified/` for the Android installer.

## Build and release checks

`android/variables.gradle` sets minimum API 24, compile and target API 36, and Build Tools 36.0.0. CI runs the Gradle wrapper with Java 21. Java and Kotlin target JVM 17. `package.json` and `package-lock.json` describe Node tooling only. Their `2.5.6` version does not select the APK version.

The [Android quality gates workflow](.github/workflows/android-build.yml) runs on branch pushes and pull requests. Tags and manual dispatch do not start a release. The workflow requires these checks in order:

1. `quality` uses Node 22.22.3 and npm 10.9.8. `npm run check` covers the reference suites, policy tests, branding, Android source, and workflow validation. The npm audits, lockfile drift check, and tooling SBOM do not cover Android dependencies.
2. The same job runs Gradle unit tests, lint, assembly, and manifest processing for debug and unsigned release builds. `scripts/assert-merged-manifest.mjs` checks both manifests. `scripts/release/verify-apk.sh` checks identity, version, alignment, and packaged assets. The debug APK is diagnostic only.
3. The planned `emulator` gate covers app flows, restarts, screenshots, and a debug upgrade. Review the screenshots before merging. A debug upgrade cannot prove compatibility with the public APK.
4. Only a push to `main` in `ratatulieoi/aureus-mobile` can proceed to `sign`, `upgrade`, and `publish`. The isolated signer checks the current commit and the tested artifact hash. It signs that APK without rebuilding it. Verification requires the same production signer as v2.5.6.
5. `upgrade` must install the signed candidate over the public v2.5.6 APK and verify retained data after relaunch. Only `publish` has repository write access. It checks the current `main` commit, version order, tag, and asset hashes before making a draft public.

The emulator and signed upgrade gates are pending. Do not treat a branch artifact or a successful build as a release.

## Versioning and distribution

`AUREUS_VERSION_NAME` in `android/gradle.properties` sets the visible `versionName` to `0.1.0`. Android orders updates by `versionCode`, not by this label. v2.5.6 used `2005006`. Gradle reserves `2005007` for local builds. `scripts/derive-version.mjs` adds `GITHUB_RUN_NUMBER` to `2005007` for CI. A new public build must exceed every previous public code.

The native release target is [GitHub Releases](https://github.com/ratatulieoi/aureus-mobile/releases), under `v<versionName>-<versionCode>`. `scripts/release/publish.mjs` prepares `aureus.apk` and `update.json`. The metadata identifies the package, version, tag, APK size, SHA-256 digest, and release notes. The APK digest identifies one file. `scripts/release/verify-apk.sh` pins the public signer fingerprint across releases.

v2.5.6 has no in-app updater. Its first native upgrade requires a manual, same-signer APK update. The native updater must compare version codes, then verify the downloaded APK against the metadata and installed signer. Automatic checks must not download or install an APK without user action. Android retains the final installation prompt. End-to-end verification is pending.
