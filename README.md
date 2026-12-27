<div align="center">

<img src="docs/ICON.png" width="120" alt="Episteme 2.0 icon" />

# Episteme 2.0

**A comic-first e-book reader for French *bande dessinée* collections, built on Episteme.**

A fork of [Episteme](https://github.com/Aryan-Raj3112/episteme), with **major additions**: BDthèque search and series tracking, a home page that lists albums missing from your collections (online or offline), comic metadata from ComicInfo.xml, landscape fit-to-width, vertical-text rendering, parallel reading of up to three books, a cross-book annotation library, page-turn animations, a configurable UI, and one-ZIP backup of the library and settings.

Installs **side-by-side** with Episteme (app id `shiroikuma.shosekietsuran`).

**📥 [Latest release & APK download](https://github.com/Lypris/Episteme-2.0/releases/latest)** — [all releases »](https://github.com/Lypris/Episteme-2.0/releases)

</div>

---

## 📸 Screenshots (Xiaomi Pad 6)

| Home: missing albums | BDthèque search | Editions of one album |
|:---:|:---:|:---:|
| <img src="docs/screenshots/home-missing-albums.jpg" width="260" /> | <img src="docs/screenshots/search-cover-grid.jpg" width="260" /> | <img src="docs/screenshots/search-editions.jpg" width="260" /> |
| **Other languages, apart** | **Series completion, offline** | |
| <img src="docs/screenshots/search-other-languages.jpg" width="260" /> | <img src="docs/screenshots/collection-offline.jpg" width="260" /> | |

---

## 🧭 How this fork differs

| | Episteme (upstream) | ShiroiKuma Shoseki Etsuran | **This fork (Episteme 2.0)** |
|---|:---:|:---:|:---:|
| Formats, PDF tools, cloud sync, TTS, AI | ✅ | ✅ | ✅ |
| Vertical text, parallel reading, annotation library, page curl | — | ✅ | ✅ |
| Customizable UI, one-ZIP backup, reading gestures | — | ✅ | ✅ |
| BDthèque search (title, author, series, ISBN, barcode) | — | — | ✅ |
| Cover-grid results, one entry per album, your language first | — | — | ✅ |
| "In your library" detection, intégrales included | — | — | ✅ |
| Missing and new volumes per series, and on the home page | — | — | ✅ |
| Series checks kept for offline use | — | — | ✅ |
| Wishlist, ComicInfo.xml metadata, mark read/unread | — | — | ✅ |
| Landscape fit-to-width for comics | — | — | ✅ |
| Panel by panel reading, on the device | — | — | ✅ |
| Favourite pages, page mosaic, scan image adjustment | — | — | ✅ |
| Reading journal, end-of-album sheet with rating | — | — | ✅ |
| Library tabs | Library + Library Beta | Library + Library Beta | **one Library** (the former Beta) |

---

## ✨ Episteme 2.0 — discovery and comic-first reading

- **🔎 BDthèque search** — search Bedetheque.com by title, author, series or EAN/ISBN, or scan a barcode. Results are a **cover grid**: each album appears once, with a "+N éditions" badge when it exists in several printings (club editions, newspaper reissues, reprints); tapping it lists every edition. Editions in the app's language come first, then French, and translations sit apart under **Other languages**. Long listings are ranked before they are cut, so a broad search such as "Blake et Mortimer" (470 rows, sorted by the site in alphabetical order of label) still shows the French series.
- **✅ Reliable "in your library" marks** — an album you own is marked in both search tabs, intégrales included (`Murena - INT - L'Intégrale` matches the site's `INT`, never tome 1), as are reprint codes (`3R2024`) and labels such as "Nombrils (Les)" for "Les Nombrils".
- **📚 Albums missing from your collections** — every shelf or folder of a series shows its missing, new (last 12 months) and upcoming volumes, and the **home page** gathers them all above the suggestions, new releases first. A background check covers every comic series of the library once a week.
- **📴 Works offline** — series checks are stored on the device, so suggestions appear at once and survive a lost connection. Offline, the app says so and shows the date of the last check: volumes released since then cannot have been found.
- **⭐ Wishlist** — save albums found on BDthèque, with a one-tap "open local book" when the volume is already in your library.
- **🗂️ ComicInfo.xml metadata** — CBZ/CBR/CB7/CBT files are read for their ComicRack metadata (publication date, publisher, writer, penciller), shown in the file-info sheet and as a publication-year badge on every cover; collection filters by writer, penciller, publisher and decade.
- **🎞️ Panel by panel reading** — the camera travels from panel to panel, in reading order, with the rest of the page dimmed. Panels are found on the device, without any network or model to download. Tap or swipe to go on; double-tap or pinch for the whole page; right-to-left order for manga. A page whose panels cannot be told apart reliably is shown whole, in readable steps in landscape.
- **⭐ Favourite pages** — star a page while reading and find it again in a gallery across all albums, with a note, sharing and a jump back into the album. The **page mosaic** shows every page of the open album at once.
- **🎨 Image adjustment** — brightness, contrast, saturation, warmth and "whiten the paper" for yellowed scans, with presets, for one album or for all comics. Files are never changed.
- **📖 Reading journal** — time read, days in a row, albums finished, charts, a calendar and an optional weekly goal, all recorded on the device only.
- **🏁 End of album** — time spent, a rating out of five, and the next volume to open, or the one missing from the library.
- **🖼️ Landscape fit-to-width** — in landscape the page fills the screen edge to edge instead of letterboxing a small portrait page.
- **☑️ Mark as read / unread** and **🛠️ cover regeneration** for any selection of books.
- **🏠 One Library tab** — the former "Library Beta" is now simply *Library*; the older library screen is no longer shown.

---

## 📜 Vertical text (tategaki)
Vertical-writing EPUBs render as true tategaki: columns flow top-to-bottom, right-to-left, on an exact character grid with print typography — strict kinsoku line breaking, one-character paragraph indents, and a furigana-spacing toggle that either gives ruby-bearing lines their annotation gap (print style) or keeps a strictly uniform column pitch. A unified reading-mode menu offers Scroll, Vertical, native scroll, and both page-flip directions — one choice sets layout and writing direction, remembered per book.

## 📖📖 Parallel reading — up to three books at once, nine layouts
Pick two or three books (the same novel in two languages, say), and flip between them with a one-finger swipe, each keeping its own position. Or share the screen: one book at a time, two or three side by side or stacked, and four mixed one-plus-two arrangements — with **draggable dividers**, remembered across sessions. Companion panes keep gesture parity and follow the same format settings live.

## 🗂️ Annotation library
One screen gathers every text highlight and note from every book, live. Group by book, tag or color; search across highlighted text, notes, tags and titles as you type. Tap any annotation and the book opens at that exact spot.

## 📃 Page turns that behave like paper
Five page-turn styles — instant, slide, fade, flip, and a **page curl** with fold shadows — with a speed slider and a live preview. Pages end on whole lines, so a line cut at the bottom leads the next page instead. In side tap zones, links take precedence over page turns, including in scroll and parallel-reading modes.

## 🎨 Themeable UI
The interface is themeable: colors are adjustable with RGBA pickers and live preview, while typography scale and weight, corner roundness and border thickness are sliders. All fork settings live on one page.

## 💾 Backup — the whole app in one ZIP
One tap writes a timestamped ZIP holding every settings category and the library itself: reading positions, bookmarks, highlights, shelves, tags, annotation sidecars and custom fonts, each selectable. Import reads what the archive really holds and merges key by key. The same export can run unattended on request from a sister backup app; exports are finalized only when complete and long runs can be cancelled. A separate authorized app-data backup path supports restoring the app's own data after a device wipe.

## 👆 Reading gestures
Side-third taps turn pages in every render mode; a right-third vertical swipe changes font size and a left-third swipe changes brightness; page turns can click with one of five sounds. Every gesture has its own toggle. Links in the side zones always win over page-turn taps.

## 🌙 PDFs
Night mode turns every PDF page dark with light text in one tap, scans included. Two pages can stand side by side, in vertical scrolling too, remembered for each book. A highlight can run on to the next page, and its borders can be moved.

## 🗄️ Library tools
The library offers a grid layout, adjustable cover and text sizes, author and tag filters, a fast scroller for large collections, and per-book actions for information, tags, sharing, parallel reading and deletion. Folder-synced files can be deleted with confirmation and the library updates immediately.

## 🔎 Rescan on demand
A rescan button, pull-to-refresh, and **Scan this folder** on any folder card. Finding new books reads no per-book sidecars, so a 9000-book shelf answers in seconds, and new books appear while the scan is still running. Returning to the app triggers a rescan as well.

## 🔑 A library that does not hang on a permission
Android grants folder access to an installation, not to your data, so a restore, reinstall or app freeze can leave the library visible but inaccessible. With all-files access held, the whole folder pipeline runs over the path, and books keep the identities they were scanned under; the app asks for folder access again only when no other route can reach the files.

## 🏷️ Metadata that round-trips into your files
Embedded subjects (EPUB `dc:subject`, MOBI EXTH, FB2 genres, PDF Keywords) become library tags, and tag edits write back into the files. Author, title, summary and date are editable for EPUBs and PDFs. Publication date, publisher, language, rating and ISBN are read from supported files, and displayed metadata can be selected and copied.

## 🔠 Per-book format settings & external fonts
Font, size, line height, margins and alignment are per book by default. Import any ttf/otf; the font picker groups families and detects variable weights.

---

## Built on Episteme
A fork of [Episteme](https://github.com/Aryan-Raj3112/episteme) (app id `shiroikuma.shosekietsuran`, so it coexists with the official build), currently tracking upstream **v1.0.62**. Episteme 2.0 stands on that foundation and keeps the original code namespace intact for clean rebases. The code remains under AGPL-3.0.

## Building
```bash
git clone git@github.com:ShiroiKuma0/shiroikuma-shosekietsuran.git
cd shiroikuma-shosekietsuran
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ANDROID_HOME=~/android-sdk
./gradlew :app:assembleOssRelease        # or the buildApk convenience task
```
Signing expects a `keystore.properties` mapping onto Episteme's `MYAPP_RELEASE_*` mechanism; without one, build `:app:assembleOssDebug`.
