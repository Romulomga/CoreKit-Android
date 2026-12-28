# CLAUDE.md

CoreKit-Android is the non-visual base shared by the owner's Android apps (`~/Canetto-Android`, `~/ReciboJa-Android`,
`~/homer.app.android`). It exists because a method review (2026-11-09) found the same bugs in all three, each fixed by
hand per screen: double-tap saves, form state lost on Activity recreation and process death, "appeared" analytics
counted twice, Pro starting as `false`, the same screen pushed twice, and a navigation/billing/build base copied between
repos that had already diverged. A fix here reaches every app.

The visual twin is DSKit-Android (`~/DSKit-Android`): anything that draws (dialogs, fields, sheets) goes there, never
here. CoreKit does not depend on DSKit.

## Decisions (owner interview, 2026-11-09)

- **Repository**: public, `github.com/Romulomga/CoreKit-Android`, MIT. No secrets, no app-specific code or names.
- **iOS twin by concept** (changed 2026-11-13; it was "Android only"): CoreKit iOS (`~/CoreKit`,
  `github.com/Romulomga/CoreKit`). When a problem exists on both platforms the piece has the same name and the same
  rule on both (`Entitlement` with an unknown state, `ReviewGate`, `CollectionPolicy`, the navigator that doesn't push
  the same destination twice), and a change to a shared concept is evaluated on the other side in the same round.
  Android-only problems (Activity recreation, process death) stay here alone, and that is said.
- **minSdk 26** (owner, 2026-12-21; it was 30), the same as DSKit-Android, so an app can reach Android 8 (Homer does);
  each app keeps its own minimum. compileSdk 37, JDK 21. AGP/Kotlin must match DSKit-Android and the apps (an
  `includeBuild` is one build).
- **Modules**: `:core` (pure Kotlin), `:compose` (Android + Compose), `:testing` (fakes and rules). Pieces that pull a
  heavy SDK get their own module so an app takes only what it uses: `:billing` (Play Billing), `:firebase` (Analytics +
  Crashlytics), `:review` (Play In-App Review), `:database` (the SQLite open-helper factory that keeps a corrupted file
  instead of letting Android delete it), `:backup` (the backup file) and `:reminders` (local notifications), both since
  2026-12-26 (owner): three apps had their own.
- **v0.1 scope**: the base pieces below, Play Billing (`ProStore`), the analytics sink with the "debug never collects"
  rule, the store review prompt, and the common ktlint script (apps apply `CoreKit-Android/ktlint.gradle` instead of
  keeping a copy). Gradle convention plugins were left out on purpose: the three app build files differ in SDKs and
  flavors more than they repeat.
- **Out of v0.1**: the Homer network layer (`ApiCaller`, retry, connectivity) until a second app has a backend.
- **Visual pieces** repeated in the apps (discard guard, delete confirmation, decimal field, stepper, date pills) go to
  DSKit-Android in the same round, with the iOS twin evaluated case by case.
- **No CI**: verification is local, before every tag.
- **Distribution**: git submodule pinned to a tag + `includeBuild("CoreKit-Android")`, like DSKit. Maven coordinates
  `com.github.Romulomga.CoreKit-Android:<module>` are substituted by the included build.

## What is here

| Piece | Module | Rule it enforces |
|---|---|---|
| `SingleFlight`, `KeyedSingleFlight` | core | An action that writes runs once at a time. Every save/send goes through one. |
| `Entitlement`, `EntitlementState` | core | Pro has an `UNKNOWN` state; no Pro gate or paywall impression before it resolves. |
| `AppDispatchers` | core | Dispatchers arrive by injection, never `Dispatchers.IO` inline. |
| `stateInScreen` | core | One `stateIn` policy for screen state. |
| `GeneratedFiles.purge` | core | Shared files written to the cache are collected at process start. |
| `SystemZoneClock` | core | One injected `Clock`; the zone always comes from it. |
| `Navigator`, `NavigationState` | compose | One stack per tab, saved; the key already on top is not pushed again. A screen that saved closes itself with `close(key)`, never with `goBack`, which takes whatever is in front. |
| `rememberTabSelection` | compose | The person's tap on a tab. On the open one, the screen on top is asked through the system's back before the stack goes to its root: a form with something typed asks first. `popToRoot` is for the app. |
| `NavigableKey`, `Navigator.open` | compose | A link lands on the tab that owns the key (or the selected/start tab); the key already on top stays; a sheet on top closes first through `beforeRemove`. Twin of iOS's `Navigator.open`. |
| `DeepLinkInbox`, `ReceiveDeepLinks` | core, compose | A link waits until the app says it may open (`holdLinks`) and is taken once (compare-and-clear): recreation and two shells never land it twice; `discardHeldLink` on session end. |
| `NavigationDiagnostics`, `ReportVisibleRoute` | compose | The visible screen reaches analytics/crash reporter once per change, never again on Activity recreation (mark in the `ViewModelStoreOwner`); the name is the app's, never a class name or a key's `toString`. Twin of iOS's `NavigationDiagnostics`. |
| `SavedDraft` (`SavedStateHandle.draft`) | compose | What the user typed lives in the ViewModel and survives process death. |
| `TrackOnce` | compose | "Appeared" events fire once per visit, not per Activity recreation. |
| `TrackAppearance` | compose | For funnels compared with iOS: counts like `.onAppear` (again on return), never on Activity recreation. |
| `processScoped` | compose | Saved position of a flow whose data lives in memory does not outlive the process. |
| `ObserveEvents` | compose | One-shot events are collected only while the screen is visible. |
| `LaunchedOnce` | compose | A screen's first load runs once per stack entry; its mark lives in the `ViewModelStoreOwner`, so process death loads again. |
| `MainDispatcherRule`, `FakeEntitlement`, `RecordingAnalyticsSink` | testing | Shared test support instead of a copy per app (the recording sink keeps typed properties and profiles, twin of iOS's `RecordingAnalyticsClient`). |
| `ArchitectureCheck`, `ArchitectureRule` | testing | A test reads the app's `.kt` files and fails with "path:line: rule: code" on drift (comment lines skipped, forbidden folders, `entityTypeNames` for Room). |
| `SessionRecorder`, `MixpanelMonitoring.startWithReplay`, `Modifier.sessionReplaySensitive` | core, mixpanel | A recording never starts by itself: the app starts it on the stretch it wants to watch. It follows the collection policy, the user switch (off records nothing; switching off mid-way stops) and the sink's identity. In Compose every field and personal text on a recorded screen is marked sensitive (the SDK's auto-masking is limited there). |
| `AnalyticsSink`, `AnalyticsValue`, `CollectionPolicy` | core | Screens never see an analytics SDK; only store builds in real use collect (a debug build only on explicit opt-in, an automated run never). Durable properties keep their type (`setUserProperties`; a text-only sink gets the text) and the person's profile (`setUserProfile`) goes only to a sink that keeps one. |
| `Distribution`, `FirebaseMonitoring.start` guards | core, firebase | Every report can leave test installs out: the `distribution` user property (`play_store` \| `other_store` \| `sideload`, from the installer) is set whenever collection turns on. A Firebase Test Lab device (Play's pre-launch report) never collects. Firebase's automatic `screen_view` (named after the Activity) is off in the module's manifest. Twin of iOS's `Distribution`. |
| `ReviewGate` | core | The review prompt is asked once per version (and, optionally, N days apart). |
| `ProStore`, `BillingGateway` | billing | Only a complete Play answer (or the purchase it just confirmed) changes the right; the last confirmed one is kept and never lands after an answer; purchases are always acknowledged. |
| `MixpanelMonitoring`, `MixpanelAnalyticsSink`, `MixpanelScreenEvent` | mixpanel | The only place that knows the Mixpanel SDK; super properties and `people.set` keep each value's type, and the app picks the screen event's shape. |
| `FirebaseMonitoring`, `FirebaseAnalyticsSink` | firebase | The only place that knows the Firebase SDK; `screen_view` and `purchase` carry what GA4's reports read, like the iOS engine. |
| `OfflineNetworkMonitor`, `offlineWhen` | network | The debug `offline` flag: nothing leaves, the updates never end (waiters keep waiting), and the flag is read per call because the monitor is built before the Activity reads it. |
| `StoreReview` | review | Mark "asked" only after the Play call returned. |
| `BackupWriter`, `BackupReader`, `BackupManifest` | backup | A backup file is whole or it isn't there; the manifest goes first and uncompressed, so a cut file is still "damaged", never "not a backup"; the reader works on its own copy and trusts nothing the zip says (sizes, checksums, names, duplicates). Whatever the writer writes, the reader's default limits accept. `from-ios.zip` in the tests is a real file from the iOS twin: change the format on both sides in the same round. |
| `ReminderScheduler`, `ReminderScheduling` | reminders | The app hands over every reminder it wants; the old list leaves no trace. One inexact alarm for the next one, redone after a boot, a clock or zone change and an update; the list lives outside the system backup. Closing the permission question with Back is not a refusal. |

iOS-only pieces in CoreKit 0.1.4, evaluated here on 2026-11-16: `AsyncStream.observing` (here, Room's `Flow` mapped to
the screen state and collected with `stateInScreen`) and `eventually` (here, `runTest` and `MainDispatcherRule`).
`ArchitectureCheck` entered in 0.1.6 with the same name and contract (`entityTypeNames` instead of `modelTypeNames`).

What stays in each app around these: its typed events (names are product decisions), its plan ids, where the confirmed
right is stored (`EntitlementMemory` over the app's own keys), purchase analytics and anything trial-related
(`ProStoreObserver`), and WHEN to ask for a review.

## Conventions

- **Public API is judged by what any app would need, not by what today's apps use** (owner, 2026-11-17). CoreKit
  serves apps that don't exist yet: an extension point (a interface the app implements, a policy it passes, a logger it
  routes) stays public even if no current app plugs into it. Nothing an app should choose is hard-coded (launch
  arguments, keys, order, names, header names): it is a parameter with today's behaviour as the default. A large new
  feature (subscription tiers, consumables, promotional offers) enters when the first app needs it, but the current
  design must not block it. Internal stays internal only when it is plumbing nobody outside would replace.
- `explicitApi()` everywhere; KDoc in pt-BR explaining the *why* (the bug the piece prevents), like DSKit-Android.
- Nothing app-specific: no product ids, strings, event names or package names of an app.
- Every piece ships with a test that fails without it (double tap saves once, draft survives a new handle, recreation
  does not count again).
- Blank line between logical blocks. No comments that restate the code.
- A new piece enters only when at least two apps need it; otherwise it stays in the app. Exception asked by the owner
  (2026-11-17): the `network` module (the generic part of Homer's `core/network`) entered with Homer alone, twin of
  iOS's `CoreKitNetwork`. Third (2026-11-17): the cache blocks in `core` entered with Homer alone, and the `sync`
  module with no app yet, because the skeleton shows the three ways of a subject (offline, online, offline-first with
  sync) and every new app starts from it. The sync engine's send side is proven only against doubles until the first
  app with a backend uses it.

## Verify

```sh
./gradlew assemble ktlint lintDebug :core:test :testing:test testDebugUnitTest
```

`ktlintFormat` fixes style. Release: bump `VERSION_NAME` in `gradle.properties`, update `CHANGELOG.md`, tag `x.y.z`.
