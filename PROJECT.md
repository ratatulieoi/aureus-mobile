# Aureus Android project

Aureus uses Kotlin, Jetpack Compose, and Material 3. The application ID and namespace are `com.aureus.moneytracking`. The first release is [Aureus 0.1.0](https://github.com/ratatulieoi/aureus-mobile/releases/tag/v0.1.0-2005060). See the [user guide](behavior.md) for setup and financial rules.

## Source layout

The paths below start at `android/app/src/main/java/com/aureus/moneytracking/`.

| Path | Responsibility |
| --- | --- |
| `contract/NativeContracts.kt` | Ledger records, file versions, repository operations, and query types. |
| `domain/` | Validation, financial calculations, subscriptions, reminders, voice input parsing, backup and CSV formats. |
| `storage/` | Internal ledger, verified writes, folder access, and automatic file updates. |
| `ui/` | Compose screens, navigation, feedback, and coordination of ledger writes and reminder scheduling. |
| `platform/` | Android speech recognition, document access, sharing, alarms, and notifications. |
| `update/` | GitHub release metadata, APK verification, and the Android installation prompt. |

The mockups and artwork in `mockups/` and `public/brand/` are design references. Node.js runs repository tooling only.

## Demo build

From `android/`, run `bash gradlew :app:installDemo` to install Aureus Demo (`com.aureus.moneytracking.demo`). It creates sample records on first launch and keeps your changes on subsequent launches. The demo has its own app data. Debug and release builds exclude the sample records.

## Interaction sounds

The app plays the nine `bencho_*.wav` files in `android/app/src/main/res/raw/` with Android SoundPool. The source revision and both MIT notices are in [bencho_license.txt](android/app/src/main/res/raw/bencho_license.txt). No web code runs in the app.

To regenerate the files, use Node.js 22.22.3, Chromium and FFmpeg. Save [Bencho's pinned sounds.ts](https://github.com/cabralorenzo/bencho/blob/53e336cf19234bfd145efec7172b885182e14640/sounds/sounds.ts) locally. From the repository root, run `node scripts/render-bencho-sounds.mjs /path/to/sounds.ts`. The script checks the source hash before rendering and writes mono 48 kHz PCM16 files. Pass a second argument to render into another directory.

## Financial data

Use the process-wide repository from `LedgerRepositoryFactory.create`. Forms submit the generation they opened against. A restore requires the exact ledger state that the user reviewed. Restoring a file creates a new generation, even if every record matches. Report a save only after `WriteResult.Committed`. A failed reminder or folder update does not undo that commit.

The internal file is `noBackupFilesDir/aureus/ledger.json`. Its schema 2 envelope contains a generation, a version 7 ledger, and a SHA-256 checksum. `LedgerFiles` verifies staged bytes and the previous revision before an atomic rename. The repository reads the result back before publishing it. Only a foreground launch can create a new ledger. A missing established ledger or failed verification opens recovery instead. Android cloud backup and device transfer are disabled.

Amounts use whole rupiah in `Long` values. Totals use `BigInteger`. Transaction dates are instants. Subscription due dates and recording activity use local dates. `SubscriptionEngine` uses the subscription ID and due date to avoid duplicate renewal expenses.

## Files and recovery

With a connected folder, `LocalStorage` writes `Data.aureus` and regenerates `Transaksi.csv` for all months. Android document providers must support persistent read and write access and file renames. Folder replacement is not atomic across providers. `LedgerFolder` stages and verifies files and checks for conflicting revisions before replacement.

`BackupCodec` accepts backup format `7.0`. File operations limit UTF-8 backups to 16 MiB. A confirmed restore replaces the ledger and disables subscription notifications. The daily recording reminder has its own setting. Neither the full CSV nor a monthly report can restore a ledger. Treat all files as private. Checksums do not encrypt data.

The two non-exported file providers grant temporary read access to separate cache paths. Shared exports use `aureus-exports/`. The Android installer can read verified APKs under `aureus-update/verified/`.

## GitHub Actions

[Android quality gates](.github/workflows/android-build.yml) runs on branch pushes except changes limited to the listed documentation paths. CI uses Java 21, JVM target 17, minimum API 24, target and compile API 36, and Build Tools 36.0.0.

1. The quality job uses Node.js 22.22.3 and npm 10.9.8. It runs `npm ci` and `npm run check` for release policy tests, branding, Android sources, and workflows. The npm audits, lockfile check, and SBOM cover tooling only.
2. Gradle runs unit tests, lint, assembly, and manifest processing for debug and unsigned release builds. CI checks both merged manifests and APKs. The debug APK uses a different signer from the public APK.
3. The [emulator job](.github/workflows/emulator.yml) checks startup, file handling, the updater, financial flows, persistence after restart, and reminders on API 36. The [manual preview](.github/workflows/android-preview.yml) is separate. It cannot publish a release.

## Release procedure

Obtain release approval before pushing application changes to `main`. Only a push to that branch in `ratatulieoi/aureus-mobile` can sign and publish. A tag or preview does not start a release.

The display version comes from `AUREUS_VERSION_NAME` in `android/gradle.properties`. Android compares version codes, not display versions. Gradle defaults to `2005061`. CI calculates `2005060 + GITHUB_RUN_NUMBER` and uses the tag `v<versionName>-<versionCode>`.

1. The signing job checks the current main commit and the tested unsigned APK digest. It signs that APK without rebuilding it and verifies the package, version, signer, alignment, and contents.
2. The upgrade job verifies the latest public APK and its metadata. It saves a transaction, restarts the app, installs the signed candidate in place, and checks the transaction after the update and another restart.
3. Only the publication job has repository write access. It rechecks the main commit, the tested release tag and APK digest, version order, and release assets. It publishes `aureus.apk` and `update.json` on [GitHub Releases](https://github.com/ratatulieoi/aureus-mobile/releases).
