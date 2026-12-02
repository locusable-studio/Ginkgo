# Architecture

Ginkgo is a single Android app module. Packages separate launcher navigation, Android views, persistence, and the two bookshelf integrations.

| Package | Responsibility |
| --- | --- |
| `launcher` | Installed app discovery, app intents, and page identifiers. |
| `settings` | Launcher preferences, pinned apps, and local book history. |
| `shelf` | Source-neutral shelf entries, sorting, and source-aware Home reading data. |
| `shelf.local` | Read-only access to `Books/` and Duokan book-ID deep links. |
| `shelf.weread` | WeRead deep links, account state, read-only sync, cached shelf data, and open history. |
| `shelf.cover` and `shelf.cache` | Local cover extraction and shared thumbnail storage. |
| `wallpaper` | Cover collage composition (`ShelfWallpaper`) and the Settings export lifecycle (`WallpaperExport`). |
| `update` | Check the latest GitHub release once per local day on desktop entry or manually from Settings; verify the user-requested APK and hand it to Android’s installer. |
| `ui` and `ui.page` | Reusable e-ink views and standalone page rendering. |

`InkActivity` coordinates navigation, lifecycle, permissions, and the page callbacks. Keep its fully qualified component name stable: Android uses it to persist the default launcher selection. Views should not change account state or write the book library directly.

`HomeReading` reconciles recent book identities with readable local files and the current account’s synchronized WeRead shelf. The reading calendar uses SQLite: one book identity per source and account, one open per book per local day, and a day index shared by counts and day details. Shelf membership controls visibility, not retention; legacy daily sets are imported when the database is created. Reconciliation and queries run off the UI thread. `WallpaperExport` owns permission continuation, background composition and saving, and preview dismissal; the Activity forwards Settings actions and lifecycle events.

Validate changes with `./gradlew :app:test :app:assembleRelease :app:lintRelease`. Releases are dispatched from `refs/heads/main` only, after the release changes have been merged. Direct tag pushes and feature-branch dispatches are rejected. The workflow creates a fresh release tag on the verified main commit using the app version and corresponding file in `.github/release-notes/`. The release job publishes `update.json` with the signed APK. The updater uses its `versionCode` to compare builds and verifies the download’s size, SHA-256, package, version, and signer before exposing it to the system installer through a read-only URI.
