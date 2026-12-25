# Glass Keyboard

An Android keyboard made of glass: clear keys with bright edges over soft colours, in light and dark. You can change nearly everything about it, and what you type stays on the phone.

**[Download the newest version](https://github.com/sauravultra98/GlassKeyboard/releases/latest)** (Android 8 or newer)

<!-- pictures -->
![Glass Keyboard in different themes, shapes and icon packs](docs/preview.png)

## What it does

- **Themes**: nine backgrounds, pitch black, your own photo, or your wallpaper's colours (Monet) with an intensity slider
- **Keys**: seven shapes, roundness, border, glass level, frost level, shine, shadow, spacing, height, colours and fonts
- **Space bar**: your own logo, text or picture on it, and its own background
- **Icon packs**: Glass, Plump, Plumpy, Colourful glass, Two-tone, Solid, Thin line, Sharp
- **Typing**: swipe typing, suggestions, next words, corrections, held keys for symbols and accents, cursor control on the space bar
- **19 languages**: English, Hinglish, हिन्दी, বাংলা, தமிழ், తెలుగు, മലയാളം, اردو, العربية, Español, Français, Deutsch, Italiano, Português, Türkçe, Русский, Indonesia, Nederlands, Polski
- **Extras**: clipboard history with pins, emoji search, your own stickers and GIFs, text editing keys, one hand mode, voice typing and translation through the apps on your phone

## Install

1. Download the APK from the [releases page](https://github.com/sauravultra98/GlassKeyboard/releases/latest) and open it.
2. Open Glass Keyboard and follow its two steps: turn the keyboard on, then choose it.

New versions show up in the app under **App updates**.

## Good to know

| To do this | Do that |
|---|---|
| Type a corner symbol or accent | Hold the key, slide to pick |
| Take a correction back | Delete right after it |
| Delete whole words | Slide left from the delete key |
| Move the cursor | Slide along the space bar |
| Change language | Tap its button in the bar, or hold the space bar |
| Forget a learned word | Hold it in the bar |

## Privacy

Words you type, copy and teach it are kept only in the app's private folder. Nothing is learned in password fields or private browser tabs. The internet is used for one thing: asking GitHub whether there is a new version.

## Building

`./gradlew :app:assembleRelease` with JDK 17 and the Android SDK (platform 37). Without `keystore/key.properties` it signs with the debug key.

- A push to `main` runs the tests and builds the app. When `versionName` in `app/build.gradle.kts` has no release yet, it also publishes one, with that version's part of `CHANGELOG.md` as the notes.
- *Phone test and screenshots* (Actions tab) types on a real Android system and takes the pictures above.
- `engine/` is the typing (dictionary, corrections, swiping), `keyboard/` the keyboard itself, `ui/` the settings app. `tool/` makes the word lists, icons and emoji list.

Word lists, icons and emoji data come from open projects: see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
