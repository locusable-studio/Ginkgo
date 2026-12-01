# Ginkgo

[![Android Build](https://github.com/locusable-studio/Ginkgo/actions/workflows/android-release.yml/badge.svg)](https://github.com/locusable-studio/Ginkgo/actions/workflows/android-release.yml)
![App version](assets/badges/version.svg)
![Android 8.1](assets/badges/android.svg)

An e-ink launcher for the first-generation Xiaomi MiReader (Android 8.1).

[**Download the latest APK**](https://github.com/locusable-studio/Ginkgo/releases/latest)

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="200" alt="Home"><br>Home</td>
    <td align="center"><img src="docs/screenshots/apps.png" width="200" alt="Apps"><br>Apps</td>
    <td align="center"><img src="docs/screenshots/shelf.png" width="200" alt="Bookshelf"><br>Bookshelf</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/settings.png" width="200" alt="Settings"><br>Settings</td>
    <td align="center"><img src="docs/screenshots/about.png" width="200" alt="About"><br>About</td>
    <td align="center"><img src="docs/screenshots/wallpaper.png" width="200" alt="Cover wallpaper"><br>Cover wallpaper</td>
  </tr>
</table>

## Bookshelf

Ginkgo brings local and WeRead books into one shelf. Tapping a book opens the original reading app via a deep link; Ginkgo does not import or display the book itself.

- **Duokan:** Ginkgo shows books from `Books/` and passes only the book ID to Duokan. After copying new books, open **Duokan Desktop → Bookshelf** to refresh the shelf. Ginkgo may list a new book before Duokan indexes it, but its deep link will not work until the book is indexed.
- **WeRead:** Sign in under **Settings → Account → WeRead** in Ginkgo to sync your shelf. Sign in separately in the **WeRead e-ink app** to read. Signing in to one does not sign you in to the other.

Home always shows Continue Reading and a 20-week reading calendar, even before any books have been opened. The shelf-source switches also apply to both Home sections: a disabled source does not contribute books or daily counts, and re-enabling it restores its retained history.

The calendar counts distinct books opened per day from Ginkgo. For both Duokan and WeRead, it records the open when Android accepts the request, without waiting for confirmation from the reading app.

## Installation

Download the APK from the latest release’s **Assets**, install it, then select Ginkgo when prompted to choose a launcher.

After installation, use **Settings → Tools → Check for updates** to check for a newer release.

## License

Copyright © 2026 Locusable Studio. Ginkgo's source code is released under the [MIT License](LICENSE).

Third-party artwork and trademarks shown in the screenshots are not covered by this license.
