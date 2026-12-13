# xnglopxd -- htr-xnglo notepad (Android)

An Android notepad app with a font picker and xnglotr
(https://github.com/zawa8/xnglotr) -integrated transliteration (xi38 full
romanization, and u*38 semi-transliteration that keeps native-script
letters and only converts marks -- see xnglotr's own README/CLAUDE.md for
what those mean). Supports 6 scripts so far: devanagari, gurmukhi
(punjabi), gujarati, oriya, kannada, sinhala -- see "What's NOT done
yet" for the other 4 (bengali, tamil, telugu, malayalam), which xnglotr
itself doesn't have verified per-script data for yet either.

## Layout
- `xnglo_core/` -- **plain Kotlin/JVM module, no Android dependency.**
  Hand-ported from xnglotr's TypeScript (`src/hsciistr/u10_to_xi52.ts` +
  `xnglo_post.ts`). 6 scripts ported: devanagari (`U1Map.kt`), gurmukhi
  (`u3_map.kt`), gujarati (`u4_map.kt`), oriya (`u5_map.kt`), kannada
  (`u8_map.kt`), sinhala (`u10_map.kt`) -- the ones xnglotr itself has
  verified per-script data for. Dispatch across them lives in
  `XngloCore.kt`'s `ScriptTable`/`SCRIPTS`/`tableFor()` -- same structure
  as `xnglonpp-ext`'s (the Notepad++ plugin) `src/xnglo_core/core.cpp`;
  the two should behave identically. `toU38()` (semi-transliteration)
  only supports the 5 ISCII-aligned scripts (not sinhala -- see
  `ScriptTable.isciiAligned`). This is the part that's actually been
  **compiled and run** in this repo's sandbox (see below) -- everything
  under `app/` has not.
- `app/` -- the actual Android app: Jetpack Compose UI (`MainActivity.kt`
  has a `NotepadScreen` composable), a font-picker menu (lists the 22 xNglo
  fonts from `LocalFonts.ALL`, loaded from `assets/fonts/` by
  `FontManager`; the choice is saved in SharedPreferences, same approach
  as xNglobord's fontpicker), and a
  transliterate menu that runs `XngloCore.toXi38`/`toU38` over the
  current text selection (or the whole document if nothing's selected).

## Notepad++-style editing (app/)
- `EditorState.kt` -- the open document: text + selection, file uri/name,
  modified flag, LF/CRLF, undo history, and the file/edit operations.
- `FileIo.kt` -- read/write via the Storage Access Framework (open, save,
  save as; UTF-8, BOM stripped on read, CRLF detected and kept on save).
- `UndoManager.kt` -- snapshot undo/redo (typing within 1s = one step).
- `TextOps.kt` -- pure Kotlin helpers (find/regex/replace, line ops,
  line/col). No Android dependency, so it compiles and tests with bare
  `kotlinc` like `xnglo_core`.
- `MainActivity.kt` -- menu bar: File (new, open, save, save as, exit),
  Edit (undo/redo, cut/copy/paste, select all, duplicate/delete/move line,
  UPPER/lower, trim trailing spaces, insert date/time), Search (find,
  replace, find next/prev, go to line), Font, Translit. Find bar has match
  case + regex, highlights all matches. Status bar shows Ln/Col, selection,
  length, EOL (tap to toggle) and encoding. Hardware-keyboard shortcuts:
  Ctrl+N/O/S/Shift+S/F/H/G/Z/Y/D/L, F3/Shift+F3. Unsaved-changes prompt on
  new/open/exit. "Open with" from file managers (VIEW text/*).

## What's actually been verified here
This sandbox has no Android SDK, no emulator, and no real Gradle Android
build -- `app/` has **never been compiled**, not even a syntax check
beyond careful manual writing. Treat every file under `app/` as a first
draft.

What HAS been built and run, with a bare `kotlinc` (no Gradle, no
Android tooling):
```
cd xnglo_core
kotlinc src/main/kotlin/xnglo/*.kt \
  src/test/kotlin/xnglo/CoreTest.kt -include-runtime -d /tmp/xnglotest.jar
java -jar /tmp/xnglotest.jar
```
This passes the same assertions as xnglotr's own
`__tests__/hsciistr.test.ts` (devanagari path) and `xnglonpp-ext`'s
`tests/core_test.cpp` -- all three should keep agreeing.

## What's NOT done yet
- 4 scripts still unported: bengali, tamil, telugu, malayalam -- xnglotr
  itself doesn't have verified per-script data for these yet (its
  u2/u6/u7/u9_map.ts are still devanagari-derived placeholders), so
  there's nothing correct to port until that happens there first. Adding
  one once it is: pull that script's `uN_map.ts` array out of xnglotr
  (same way `U1Map.kt`/`u3_map.kt`/etc were generated -- a straight
  literal copy of the raw value array) into a new file, add its
  `_BASE`/`_VIRAMA_OFFSET` constants and an entry in `XngloCore.kt`'s
  `SCRIPTS` list.
- `composeNukta()`/`dropMalformedVowelMatra()` in `XngloCore.kt` are
  still devanagari-only (match literal devanagari codepoints) -- they're
  harmless no-ops on the other 5 scripts' text, but don't do the
  equivalent cleanup for THEIR nukta-decomposition or malformed-vowel-
  matra quirks. The oriya test uses the precomposed nukta form for
  exactly this reason (decomposed ଡ଼ currently reads as plain ଡ, same
  class of bug documented in xnglotr's own u5_map.ts commit history).
- No Gradle wrapper (`gradlew`/`gradle-wrapper.jar`) checked in -- this
  sandbox has no network access to fetch the Gradle distribution, and
  the wrapper jar is a binary that shouldn't be hand-typed. Opening this
  project in Android Studio should generate one automatically; otherwise
  run `gradle wrapper` once on a machine with Gradle installed.
- No launcher icon (`android:icon` removed from `AndroidManifest.xml`
  rather than pointing at a `@mipmap/ic_launcher` that doesn't exist) --
  add one under `app/src/main/res/mipmap-*/` when there's real artwork.
- No autosave of unsaved text across process death. Tabs: one
  `EditorState` per tab (`MainActivity.kt` `docs`); View > Word wrap
  toggles wrapping (off = text field inside a horizontal scroll).
- No unit/instrumented tests for `app/` itself (would need Robolectric or
  a real device/emulator, neither available here).
