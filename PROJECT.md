# Aureus agent codebase reference

This file describes the current source, data rules, and validation status. [behavior.md](behavior.md) describes the native interface in Indonesian. The [native rewrite contract](.pi/plans/native-rewrite-contract.md) records the approved scope and release gates. Source and configuration settle implementation details. Approval, implemented source, and verified behavior are different states.

## Release and implementation status

`v2.5.6` is the last released Aureus application. It uses React and Capacitor. The current uncommitted Kotlin and Jetpack Compose rewrite is unreleased. It has not been compiled or verified on an Android device in this implementation environment. Existing users must not be described as already using the native application.

Native financial code, Compose screens, migration capture, Android services, and build configuration are present. Core, UI, migration, and services review findings are resolved by source inspection. Cross-module source inspection verified declarations, callers, imports, manifest, and resources without finding a concrete source-level blocker. This is not compilation approval. These are source-review results, not native execution or release acceptance.

The approved application is Android-only. It keeps the Aureus name, original logo artwork, `com.aureus.moneytracking` namespace and application ID, and existing release-signing configuration. Signing-certificate continuity and an upgrade-compatible version code still need evidence. The checked-in defaults remain `2.5.6` and `2005006`; those defaults do not identify a new native release.

The native scope includes manual and Indonesian voice transactions, categories, period summaries, searchable history, editing, deletion, and compatible JSON backups. There are no CSV, monthly-report, subscription-management, or reminder-management screens. Subscription and reminder records remain in storage and backups, with their engines retained. No notification-enable control is part of this rewrite.

Financial data stays on the device. There is no backend, account, cloud sync, analytics, or telemetry. Android cloud backup and device transfer remain disabled. Speech recognition can use the installed recognition service and a network connection.

## Runtime and source map

The native entry path is:

```text
MainActivity.kt, ComponentActivity
└── LedgerRepositoryFactory.create(applicationContext)
    └── AureusApp(repository)
        ├── AureusViewModel
        ├── migration or recovery UI until LedgerState.Ready
        └── Ringkasan, Riwayat, Pengaturan
```

Kotlin paths in this table are relative to `android/app/src/main/java/com/aureus/moneytracking/`.

| Path | Responsibility |
| --- | --- |
| `contract/NativeContracts.kt` | Shared records, `LedgerState`, `WriteResult`, repository and service interfaces. |
| `domain/Validation.kt`, `CalendarDates.kt`, `Categories.kt` | Exact amounts, strings, IDs, local dates, instants, and category rules. |
| `domain/LedgerQueries.kt` | `summary`, `history`, and `recent` queries. |
| `domain/LedgerJson.kt`, `BackupCodec.kt` | Record validation and backup versions 2.0 through 6.0. |
| `domain/SubscriptionEngine.kt`, `NotificationPlanner.kt` | Renewal catch-up and reminder planning. |
| `domain/VoiceParser.kt` | Transcript-to-amount-and-description parsing. |
| `storage/LedgerRepositoryFactory.kt` | One process-scoped repository. |
| `storage/AtomicLedgerRepository.kt`, `NativeLedgerCodec.kt` | Serialized full-ledger writes and native envelope validation. |
| `migration/LegacyWebStorageReader.kt`, `LegacyMigration.kt` | Raw legacy capture and strict conversion. |
| `ui/AureusApp.kt`, `AureusViewModel.kt` | Composition, lifecycle refresh, write results, backup coordination, and warnings. |
| `ui/OverviewScreen.kt`, `HistoryScreen.kt`, `TransactionSheet.kt` | Summary, history, manual entry, voice review, editing, and deletion. |
| `ui/SettingsScreen.kt`, `CategoryScreen.kt`, `MigrationScreen.kt` | Settings, categories, backup confirmation, migration review, and recovery. |
| `ui/AureusTheme.kt`, `UiComponents.kt` | Theme, Rupiah formatting, and date controls. |
| `platform/AndroidVoiceInput.kt`, `BackupFiles.kt` | Android speech recognition, document import, and private JSON sharing. |
| `platform/AndroidReminderScheduler.kt`, `ReminderState.kt`, reminder receivers | Inexact alarms, scheduling journal, delivery, and rescheduling. |
| `platform/legacy/LegacyNotificationCleanup.kt` | Legacy alarm compatibility and journalled takeover. |

Other relevant paths are:

| Path | Responsibility |
| --- | --- |
| `android/app/src/main/assets/migration/legacy-webstorage.html` | App-owned, read-only capture document. |
| `android/app/src/main/java/com/capacitorjs/plugins/localnotifications/` | Platform-only compatibility receivers for old PendingIntents, not a Capacitor runtime. |
| `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/res/xml/` | Permissions, receivers, backup exclusions, and FileProvider policy. |
| `android/build.gradle`, `android/settings.gradle`, `android/variables.gradle`, `android/app/build.gradle` | Native dependencies, identity, versions, and signing properties. |
| `scripts/`, `.github/workflows/` | Static policies, version derivation, native build jobs, and APK handoff. |
| `src/domain/` | Development-only TypeScript compatibility reference and existing oracle tests. |

Approved cleanup removed the React frontend, browser tooling, and disconnected generated Capacitor Gradle files. Original brand and native artwork remain. `src/domain/` remains development-only. The active Gradle graph includes only `:app`, not Capacitor plugin projects. It excludes obsolete web assets from APK packaging, and CI checks actual APK entries for web bundles. The native app has no browser runtime, normal-runtime WebView, localStorage persistence, or Capacitor bridge. The temporary migration reader is the sole WebView exception.

## Financial records and queries

`LedgerSnapshot` keeps transactions, subscriptions, categories, notifications, and notification preferences together. Every financial change uses `LedgerRepository`; a transaction-only save must not discard hidden records.

- Transaction amounts are `Long` whole Rupiah values from `1` through `999_999_999_999_999`. JSON numbers use exact decimal parsing before range checks. Monetary sums use `BigInteger`, not floating point.
- Transaction IDs have at most 128 characters from `[A-Za-z0-9._~:+-]`. New IDs use `tx_` plus `UUID.randomUUID()`, with at most 32 collision attempts. Migration preserves imported IDs.
- Required category and description limits are 100 and 500 UTF-16 code units after compatible normalization.
- Transactions store `Instant`. Compatible JSON writes use UTC, exactly three millisecond digits, and `Z`, within years 0001 through 9999.
- Forms use `LocalDate` and the current device `ZoneId`. New entries combine the selected day with the current local clock. Editing preserves the instant when the day is unchanged, or the original local clock when the day changes. Manual entry rejects future days without deleting imported future records.
- Subscription dates are local calendar days. Amount zero is valid. Cycle length is 1 through 36,600 days. Subscription IDs allow at most 109 characters so renewal IDs fit.
- Category names use NFKC, collapsed whitespace, and Indonesian case-folded uniqueness per type. Categories support add and delete, not rename. Deletion leaves transaction history unchanged. Expense category `Langganan` is reserved for automatic records.

`LedgerQueries.summary` supports 1, 7, 14, 30, 90, 180, and 365 inclusive local days, all through today, or a calendar month. Category amounts and counts use that period. Category order uses lifetime frequency, with catalog order for ties.

`LedgerQueries.history` filters month, type, category, and Indonesian case-folded description or category text. It sorts newest instants first and retains ledger order for ties. An absent month includes all stored history, including imported future records.

`LedgerQueries.recent` returns at most ten distinct amount-and-normalized-description pairs for the same type and category. It ignores the summary period and excludes `Langganan`.

## Native storage and legacy migration

`AtomicLedgerRepository` uses one mutex for initialization, migration acceptance, mutations, restore, and reconciliation. Its private authoritative file is `Context.noBackupFilesDir/aureus/ledger.json`. `NativeLedgerCodec` stores `nativeSchemaVersion: 1`, a complete integer-version-6 ledger, and migration provenance. This envelope is not a portable backup.

Writes use Android `AtomicFile`, explicit `output.fd.sync()`, directory `Os.fsync`, and a strict reread. A changed snapshot publishes `LedgerState.Ready` or returns `WriteResult.Committed` only after a verified commit. A failed or uncertain commit blocks further normal writes through recovery instead of reporting success.

`readLegacyWebStorage(context)` uses a temporary platform WebView in the default process and default profile. It intercepts `https://localhost/_migration.html` to preserve the old `https://localhost` origin. It does not run the React app. Network requests, navigation, file access, and content access are blocked. The reader uses `evaluateJavascript`, not a JavaScript interface bridge, and destroys the WebView after capture.

The reader captures all raw localStorage key/value strings, including unknown keys, theme, malformed values, and stale mirrors. Its 16 KiB ASCII chunks use CRC32 and completion checks. The canonical archive is `Context.noBackupFilesDir/aureus/legacy-archive.json`. The reader writes an AtomicFile envelope with the exact capture payload and its SHA-256 digest, syncs the file descriptor and directories, and verifies the reread. Retries reuse this verified archive. A corrupt archive blocks recapture rather than replacing evidence with a later empty store.

`LegacyMigration.prepare` selects the highest present authoritative key, `aureusLedgerV6` down through `aureusLedgerV3`. Malformed authoritative data never falls back to stale mirrors. Only when no authoritative key exists can `transactions` and `subscriptions` supply the ledger. An empty result is valid only after complete successful capture.

Missing or duplicate IDs, invalid records, unsupported fields, and lossy automatic conversion block migration. Known conversions produce `LedgerState.MigrationReview` with field paths and Indonesian explanations. The user accepts that review before commit. Capture or validation failures show `LedgerState.Recovery`, not an empty successful summary.

Recovery offers retry, raw archive sharing, and explicit replacement from a validated backup. There is no automatic reset or partial salvage. The reader owns the canonical archive; the repository consumes it without rewriting it. Migration never clears old WebStorage, old plugin preferences, or the archive. Native storage becomes authoritative after commit, with no dual writes or downgrade guarantee.

Background receivers call `initialize(allowLegacyMigration = false)`. They may load an existing native file but cannot capture WebView storage or create an empty ledger. Same-signature, in-place upgrade, archive durability, and process-death behavior remain release gates, not verified device facts.

## Retained engines and platform services

`SubscriptionEngine.reconcile` creates due positive expenses with deterministic IDs `renewal_<subscriptionId>_<YYYY-MM-DD>`, category `Langganan`, description `Perpanjangan: <name>`, and local noon on the scheduled date. Zero-cost occurrences advance the checkpoint without a transaction. More than 1,000 due occurrences leave that subscription unchanged, with no partial history and a visible warning. Renewals and checkpoints commit in the same snapshot. Editing or deleting a renewal does not reset its checkpoint.

The visible lifecycle coordinator refreshes on launch, foreground, local midnight, date change, clock change, and timezone change. The approved order is initialization, migration review and commit if needed, reconciliation, then `scheduler.sync`. Services own all legacy cleanup and handoff inside serialized synchronization; the UI must not call cleanup independently. Receiver and lifecycle race safety, same-signature upgrade, and reminder delivery remain unverified.

Reminder source retains channel `aureus-reminders`, `{name}`, `{amount}`, and `{due}` templates, a 64-pending limit, permission checks without prompts, and inexact AlarmManager delivery. `ReminderState.kt` records native schedules and takeover state. Compatibility receivers preserve the old component names before takeover. Cleanup cancels old alarm PendingIntents and keeps raw `NOTIFICATION_STORE` preferences. Cleanup or scheduling failures produce retry warnings. Exactly-once delivery across arbitrary crashes is not promised.

`AndroidVoiceInput` attaches a listener before starting Android `SpeechRecognizer` with `id-ID`. Session generations reject late callbacks. Stop waits for a recognition callback rather than treating `stopListening()` as completion. Closing cancels and destroys the recognizer. The UI requests microphone permission only after an explicit voice action. Recognition never saves a transaction.

`BackupFiles.importIntent` uses `ACTION_OPEN_DOCUMENT`. Reads and validation run off the main thread. Sharing uses JSON files under `cacheDir/aureus-exports/`, `${applicationId}.fileprovider`, temporary read permission, and the Android share sheet. The provider exposes only that cache directory, never the ledger or archive directory directly.

## JSON backup compatibility

`BackupCodec.encode` exports the compatible string-version `6.0` envelope, not the native storage envelope. It includes export date, declared counts, transactions, subscriptions, categories, notifications, and notification preferences.

`BackupCodec.decode` validates before preview. Invalid current records, duplicate record IDs, invalid counts, or unsupported versions reject the file. Documented compatibility conversions produce warnings. Automatic WebStorage migration is stricter than backup compatibility and cannot silently omit unrepresentable records.

| Backup version | Compatibility behavior |
| --- | --- |
| `2.0` | Transactions only. Replacement clears hidden records and custom categories, with an explicit warning. |
| `3.0` | Transactions and subscriptions in file order. Default categories and no reminders. |
| `4.0` | Transactions, subscriptions, and categories. No reminders. |
| `5.0` | Converts supported linked reminder rules. Warnings disclose consolidation, fallback values, and unrepresentable rules skipped by backup compatibility. |
| `6.0` | Complete ledger data. Documented category and notification-link normalization produces warnings. |

Restore shows current and incoming counts plus version warnings, then requires explicit destructive confirmation. `LedgerRepository.restore` revalidates and atomically replaces the full snapshot. It never merges. It retains reminder rules but forces delivery off for every supported version, and keeps the raw migration archive. The UI attempts cancellation before reporting restore completion and distinguishes a saved restore from a failed reminder cancellation.

There are no fixed file-size, collection-count, or JSON-depth policy caps. Whole-file parsing still depends on available device memory and storage. Failed or cancelled file operations do not apply a replacement.

## Native interface and privacy policy

`AureusTheme.kt` defines light primary `#285AA8`, dark primary `#A9C8FF`, light background and surface `#F3F0E9`, and dark background and surface `#141916`. Original logo artwork keeps its original colors. The interface uses Indonesian labels, system sans typography, a 36 sp tabular total, and Material 3 controls. Red denotes destructive actions or errors, not ordinary expenses.

The source uses safe drawing and IME insets and explicit Back handling. Minimum 48 dp touch targets, TalkBack, large fonts, contrast, system animation settings, and IME-first Back still require Android verification. Static source checks do not establish accessibility compliance.

The manifest retains `INTERNET`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`, and `RECEIVE_BOOT_COMPLETED`. It removes exact-alarm permissions, disables cleartext traffic and Android backup, and keeps the FileProvider and reminder receivers non-exported. Both backup-rule files exclude cloud backup and device transfer. Financial JSON and transcripts do not belong in logs.

## Toolchain and command reference

The native build uses the checked-in Gradle 8.14.3 wrapper, AGP 8.13.2, Kotlin and Compose compiler plugin 2.3.10, and Compose BOM 2025.10.01. CI uses Temurin 21 with Java and Kotlin bytecode target 17. SDK levels are min 24, compile 36, target 36, with build tools 36.0.0. `android/variables.gradle` holds the remaining fixed dependency pins. Minification and resource shrinking remain disabled.

The root package is `aureus-android-tooling@2.5.6`, with no production dependencies and a development-only lockfile. npm runs policy and reference tooling, not application builds. Node is `>=22 <23`, pinned to 22.22.3 in CI. npm is `>=10 <11`, with `npm@10.9.8`. `vitest.config.ts` uses Node for the nine retained domain suites. The package pins Vitest 4.1.12. Old npm web build, dev, and UI-test scripts are absent.

| Command | Scope |
| --- | --- |
| `npm run check` | Existing release-version policy tests, branding assertions, native source assertions, and workflow validation. No Kotlin compilation. |
| `npm run test:policy` | Existing Node tests for release-version derivation. |
| `npm run brand:assert` | Original artwork, native launch resources, and Compose palette source assertions. |
| `npm run android:assert` | Native build pins, identity, manifest, storage/export restrictions, and adapter source policies. |
| `npm run ci:validate` | Workflow triggers, signing handoff, required gates, and full action SHA pins. |
| `npm run check:legacy-reference` | Nine existing TypeScript domain suites. Development-only compatibility evidence. |
| `npm run audit:prod`, `npm run audit:all` | Retained npm tooling graph, not native dependencies. |
| `npm run ci` | `check` and both npm audits. No Gradle execution. |
| `npm run sbom` | `aureus-tooling-sbom.cdx.json`, not an APK SBOM. |

In a provisioned build environment, the workflows run these commands from `android/`:

```sh
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug processDebugMainManifest
./gradlew --no-daemon testReleaseUnitTest lintRelease assembleRelease processReleaseMainManifest
```

From the repository root, the merged-manifest gates are:

```sh
node scripts/assert-merged-manifest.mjs android/app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml debug
node scripts/assert-merged-manifest.mjs android/app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml release
```

These require real Gradle outputs. A source manifest is not a substitute. The current Android tests are `AppIdentityTest.java` and `AppLaunchInstrumentedTest.java`. No Kotlin finance test ports exist. Running Gradle unit-test tasks alone would not establish native finance coverage.

## CI, releases, and pending evidence

`.github/workflows/android-build.yml` preserves pull-request and push-to-`main` triggers. It runs npm policies, retained-tooling audits, lockfile-drift checks, native debug and release tasks, merged-manifest assertions, and APK packaging checks. It uploads a debug-key diagnostic APK, checksum, and tooling-only SBOM with seven-day retention. It does not run `cap sync` or build the old web app.

`.github/workflows/android-release.yml` preserves tag and manual-dispatch paths. `scripts/derive-version.mjs` validates strict `vMAJOR.MINOR.PATCH` tags and derives `MAJOR * 1_000_000 + MINOR * 1_000 + PATCH`, with minor and patch limited to 999. Manual dispatch accepts `version_name` and positive `version_code` and remains artifact-only. Tag builds hand one signed `aureus-vMAJOR.MINOR.PATCH.apk` to the separate GitHub Release job. Manual APK artifacts have 14-day retention.

Signing still uses `AUREUS_ANDROID_KEYSTORE_BASE64`, `AUREUS_ANDROID_KEYSTORE_PASSWORD`, `AUREUS_ANDROID_KEY_ALIAS`, and `AUREUS_ANDROID_KEY_PASSWORD`. The workflow uses a private temporary keystore, `ORG_GRADLE_PROJECT_AUREUS_*` properties, and `apksigner` verification. These preserved references do not prove the certificate matches the installed release. A future release must verify that identity and use a version code above the actual latest artifact. No workflow, push, tag, or release was triggered for this documentation update.

Previously reported checks include passing npm policies, 140 passing TypeScript oracle tests, and zero vulnerabilities in lockfile audits. Local oracle tests still used installed Vitest 4.1.10, not the patched lockfile's 4.1.12. This consistency pass did not rerun those checks. Cross-module source inspection is complete. Clean-install evidence remains pending. Native dependency resolution, compilation, lint, generated-manifest checks, native finance coverage, and runtime checks remain NOT RUN here.

There is no local JDK or Android SDK. Local tool installation, builds that bootstrap tools, commits, pushes, releases, and device access or installation are outside the current authorization. Open release gates include same-signature upgrade, exact legacy capture, corrupt-data recovery, atomic-write failure and process death, backup round trips, reminder handoff and delivery, speech, document sharing, and Android accessibility and Back behavior. The contract keeps the full acceptance list. Source presence and passing static checks do not close those gates.
