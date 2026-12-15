# timesink for Android

A companion to [timesink](https://github.com/shanecuster/timesink), the
screen-time monitor. It shows the same totals as the terminal app on your
phone, can sync with your own CouchDB, and can record the phone's own screen
time. The look imitates the terminal app.

**Status:** just started. The Today screen and every period tab work (7 days,
30 days, year, all time, calendar week, quarter and custom dates, with stepping
back and forward), a device filter once more than one device has data, a Sites
panel when website time exists, and tap-to-edit names and categories for
applications and websites (they share one category list and its colours, and
website time is also shown by category; there
is no built-in site list, so sites start uncategorised until you or another
device names them). Sync with your own CouchDB, and recording the phone's own app use (from
Android's Usage access), are there but off until you turn on the master switch
in settings. Once sync is set up it runs when the app opens (a setting, on by default) and when you pull down on the screen ("pull to sync", as in the zerohour app). Sync also shares app and site names and categories between devices (newest change wins). The **Devices** panel in Settings lists every device: tap one to show or hide it on this phone (that choice stays on the phone), mark a device as a test device (an emulator, a phone you only try things on; test devices start switched off, and the flag is shared), look at one device alone, or remove a device. Removing asks whether to keep its history (it still counts in the totals and can be brought back) or delete its data (here and on the server, asks twice, and only works when the server can be reached). This phone cannot remove itself. The battery rules are built in: tracking and sync pause below a
battery level you choose (and optionally in Battery Saver) with one notification,
nothing runs constantly, background updates are opt-in, and a Quick Settings
tile turns everything on or off. Debug builds fill an empty
database with made-up demo data so the screens can be tried and photographed;
release builds start empty.

## How it is built

The logic is written once, in Rust (`timesink-core` in the timesink repo), and
the terminal app and this app both use it. Kotlin and Jetpack Compose draw the
screens; a small bridge (`rust/timesink-ffi`, using UniFFI) lets Kotlin call
the Rust code. `scripts/build-rust.sh` compiles the Rust for Android and writes
the Kotlin side of the bridge; Gradle runs it before every build.

## Build tools

| Tool | Version |
| --- | --- |
| Rust | 1.97.0 (pinned in `rust/rust-toolchain.toml`) |
| cargo-ndk | 4.1.2 (checked by `scripts/build-rust.sh`) |
| Android NDK | 30.0.16248370 (pinned in `app/build.gradle.kts`) |
| Android Gradle Plugin | 9.5.0 |

Install cargo-ndk with
`cargo install cargo-ndk --version 4.1.2 --locked`, open the folder in Android
Studio, and press Run. Minimum Android version: 8.0 (API 26).

## Privacy

Window titles are never recorded by the terminal app's sync, and this app
records none. Nothing leaves the phone unless you turn on sync and give it your
own server. The server address, user and password are typed into the app and
kept on the phone only.

The full policy is `PRIVACY.md`; the app links to it from settings, and the Play
Store listing uses the same page.

## Screenshots for the store

Debug builds fill an empty database with made-up *phone* use (email, messages, a
browser, video, music, and websites with categories), so no real app names or
sites appear in screenshots. Run the debug build in an emulator with the master
switch off. To start again, use "delete all local data (debug)" in settings. The
data comes from `rust/timesink-ffi/src/screenshot.rs` and is the same every time.
For a foldable, create a Pixel Fold virtual device and fold or unfold it in the
emulator's Extended controls (Virtual sensors, Device Pose), then use the camera
button on the emulator toolbar.

## Releasing to Google Play

The files in `play/` hold the listing text and the working Data safety answers.

Once only:
1. Make an upload key outside this folder and back it up (losing it makes updates
   painful):
   `keytool -genkeypair -v -keystore ~/keys/timesink-upload.jks -alias timesink-upload -keyalg RSA -keysize 4096 -validity 10000`
2. Copy `keystore.properties.example` to `keystore.properties` and fill it in (it is
   git-ignored). Set `TIMESINK_STORE_PASSWORD` and `TIMESINK_KEY_PASSWORD` in the
   terminal instead of writing passwords to a file, if you prefer.
3. In Play Console, create the app and accept Play App Signing (Google keeps the real
   signing key; your key only proves uploads are yours).

For every release:
1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`. Play refuses an
   upload whose number is not higher than the last one.
2. Build the bundle: `./gradlew bundleRelease`. The file is
   `app/build/outputs/bundle/release/app-release.aab`.
3. Upload it to a testing track: Testing > Internal testing for you and a few friends
   (quick, up to 100 testers, does not count toward production access).
4. Fill in App content (privacy policy link, Data safety, content rating, target
   audience, ads: none) and the store listing from `play/listing.md`.

Getting to production with a personal developer account created after 13 November
2023: run a **closed** test with at least 12 testers who stay opted in for 14 days in
a row, then apply for production access in Play Console. Collect testers' Google
account emails in a Google Group so adding them is one step.

## Licence

MIT. See `LICENSE`. The bundled JetBrains Mono font is under the SIL Open Font
License (see `third_party/fonts`).

## The icon

The launcher icon is three rising rounded bars (red, yellow, green) on Catppuccin
Macchiato "base". The master drawing is `art/timesink-icon.svg`, and
`art/timesink-icon-512.png` is the 512 x 512 copy the Play Store listing asks for
(it is square and full-bleed; Play rounds it itself). The in-app version is the
three vector files `ic_launcher_background.xml`, `ic_launcher_foreground.xml` and
`ic_launcher_monochrome.xml` (themed icons), scaled to sit inside the adaptive-icon
safe zone. Change the SVG and these files together.
