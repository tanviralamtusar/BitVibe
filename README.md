# BeatVibe

An Android music player for musicians and learners: A-B segment looping, pitch-preserved speed
control, a 5-band equalizer, playlists, and browsing by artist, album and folder.

Formerly BitVibe. The Android package id stays `com.bitvibe.app`: changing it would make Android treat
BeatVibe as a different app, so existing installs couldn't update to it.

## Song menu

Tap ⋮ on any song in Search, Library or a playlist, or long-press a song (including the cards on
Home), to open its menu: **Play next**, **Add to queue**, **Add to playlist**, **Share** and
**Song info**. Inside a playlist the menu also has **Remove from playlist**. With shuffle on, the
player chooses where a "Play next" song lands in the shuffled order.

## Home-screen widget

Long-press the home screen → Widgets → BeatVibe to add a 4×1 player: round cover, title, the
song's place in the queue ("12/340") with artist and album, and repeat / previous / back 10 s /
play-pause / forward 10 s / next / shuffle. Repeat and shuffle are dim when off; repeat shows a 1
when repeating one song. Tap the widget itself to open the app. If BeatVibe isn't running, play
starts it and continues the last queue.

The media notification (and lock screen) also has shuffle and repeat buttons next to
previous / play-pause / next.

## Equalizer presets

Besides Flat, Bass+, Vocal and Rock, the player's Equalizer can save your own: set the bands, tap
**+ Save** and name it. Tap a saved preset to apply it; long-press it to delete it.

## Library settings

Settings → **Library**:
- **Rescan** re-reads the library and shows how many folders and songs it holds.
- **Full rescan** first has Android re-read the music folders (and Music and Download), for files that were just copied, moved or re-tagged.
- **Music folders** lists every folder with songs; untick one to leave it out. New folders are included automatically.
- **Ignore short tracks** leaves out tracks shorter than a chosen length (default 10 seconds), such as ringtones and notification sounds.
- **Ignore video tracks** (on by default) leaves out files that are really videos.

## Background playback

Music keeps playing with the screen off or the app closed, from a media notification. Some phones
still cut background apps off to save battery: Settings → **Play in the background** asks Android to
exempt BeatVibe from battery optimization. On Xiaomi, Oppo and Vivo phones, also allow Autostart
in App info. If the playback service is stopped (for example after pausing and swiping the app
away), the app reconnects to it on the next tap, and the queue is still there.

## Battery and memory

Settings → **Battery saver** turns off the live glass blur and the slowly drifting player
background, using a frosted tint instead. It turns on by itself while the phone's own battery
saver is on. The app also keeps less in memory: small covers behind the player's blur, 16-bit
thumbnails, a smaller picture cache, and at most 30 s of audio buffered ahead.

## Display

Settings → **Display size** makes the app's screens and sheets smaller or larger (Small, Default,
Large, Extra large); small pop-up dialogs keep their normal size. **Keep screen on** stops the screen from turning off while the full player is open.

## Library

The Library has Playlists, **Songs** (every song A–Z, with **Shuffle all**), Artists, Albums and
Folders. Long lists get an A–Z bar on the right: tap or slide along it to jump to a letter.

## Picks up where you left off

BeatVibe remembers the queue, the song you were on and where in it, plus speed, equalizer, shuffle
and repeat. Open the app after a restart and it's ready to continue, paused, from the same spot.
Songs deleted from the phone in the meantime are skipped.

## Queue

Tap the queue button in the player (next to "Add to playlist") to see what's coming up, in the order it
will play. Tap a song to jump to it, ✕ to remove it, and drag ≡ to move it. With shuffle on the list
shows the shuffled order, and reordering is off until you turn shuffle off.

## Sleep timer

Tap the moon at the top of the player and pick 5 minutes to 1.5 hours, or **End of song**. The
music fades out over the last 10 seconds and pauses; the time left shows under "Now Playing".
Tap the moon again to change the timer or turn it off.

## Install on a phone

Open the [Releases page](https://github.com/tanviralamtusar/BitVibe/releases), take the latest
`beatvibe-<version>-<build>.apk`, and open it on the phone. Allow "install unknown apps" for your
browser when Android asks.

## YouTube

The **YouTube** tab searches YouTube and plays videos in YouTube's official embedded player, with
favorites and "more from this channel". To follow YouTube's terms the player stays visible, keeps
YouTube's ads and controls, and stops when you leave the app. BeatVibe's equalizer, speed and A-B
loop don't apply to videos played there.

### Downloading audio

The download button on each result (and next to the open video) saves the track's audio to
`Music/BeatVibe` as `.m4a`, where it appears in the library and plays with the full BeatVibe
player (A-B loop, speed, EQ). You can also paste a YouTube / YouTube Music link into the
YouTube tab's search box (this works without an API key), or download straight from the YouTube
Music app with **Share → Download with BeatVibe**. The tab's **Downloads** list shows progress,
lets you cancel or retry, and plays finished songs.

- Downloads use [NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor), not the Data
  API, so they need no key and use no quota. It's unofficial: when YouTube changes its site,
  downloads can fail until `newpipeExtractor` in `gradle/libs.versions.toml` is bumped.
- Downloading breaks YouTube's terms of service, and Google Play doesn't accept apps that do it.
  NewPipeExtractor is GPL-3.0, so a distributed build that includes it is covered by the GPL.
- Live check of search/resolve/download from a desktop (no device needed):
  `./gradlew :app:testDebugUnitTest --tests '*YouTubeMusicClientSmokeTest*' -Dbitvibe.liveTests=true`

Search needs a free YouTube Data API key:

1. In [Google Cloud Console](https://console.cloud.google.com/), create a project and enable
   **YouTube Data API v3**.
2. **Credentials → Create credentials → API key.** Under *Application restrictions* choose
   **Android apps** and add package `com.bitvibe.app` with your release keystore's SHA-1
   (`keytool -list -v -keystore bitvibe-release.jks`) — plus your debug SHA-1 for local builds.
   Under *API restrictions* allow only YouTube Data API v3.
3. Add the key as `YOUTUBE_API_KEY=...` in `local.properties` (Android Studio builds) and as the
   `YOUTUBE_API_KEY` repository secret (GitHub Actions builds). Never commit it.

Each search uses 100 of the default 10,000 daily quota units, so a key allows about 100 searches a
day; repeat searches in a session are cached. Without a key the tab explains how to set it up.

## App updates

Release builds update themselves from this repo's GitHub Releases (`data/update/UpdateManager.kt`):

1. When the app opens (at most every 30 minutes) it reads the latest release from the GitHub API.
   If the tag's build number is higher than the installed `versionCode`, it downloads the APK in the
   background (retrying up to 3 times).
2. **Android 12 and newer, after the first update:** the update installs silently, with no prompt,
   when you leave the app and nothing is playing. You come back to the new version.
3. **The first update, and Android 11 and older:** Android requires one confirmation tap, so the app
   shows **Update ready → Install**. The very first time it also asks you to allow "Install unknown
   apps" for BeatVibe.

Silent installs work once BeatVibe is its own "installer of record". An APK installed from a browser
or file manager is owned by that app, so the first update needs the tap and later ones don't.

**Settings → Updates** shows the version, has **Check for updates**, and an **Auto-update** switch.
With auto-update off, new versions are offered with **Update now / Later**. Debug builds never
self-update (different signing key). The check is unauthenticated, so **the repo must stay public**,
and the updater parses the release tag, so keep the `android-v<version>-b<build>` format. Every
release must be signed with the same keystore, otherwise Android refuses the update.

## Build & release

### GitHub Actions (default)

`.github/workflows/android-apk.yml` runs on every push to `main` that touches the app (and on demand
from the Actions tab). It:

1. runs the unit tests and `assembleRelease`, with the workflow run number as `versionCode`;
2. signs the APK with your keystore. Builds of `main` fail without the secrets (a release signed with
   another key can't be installed as an update); pull request builds fall back to a throwaway key;
3. uploads it as an artifact and publishes it as the **latest GitHub Release**, tagged
   `android-v<version>-b<build>` (e.g. `android-v1.0-b7`), with the commits since the previous
   release as notes.

Pull requests into `main` run the same build and upload the APK as an artifact, without releasing.

**Signing.** Android only installs an update over an app signed with the same key. Create your own
key once, before sharing the app, and add it in **Settings → Secrets and variables → Actions → Secrets**:

```bash
keytool -genkeypair -v -keystore beatvibe-release.jks -alias beatvibe -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 beatvibe-release.jks   # paste the output into ANDROID_KEYSTORE_BASE64
```

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | the keystore, base64-encoded |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | `beatvibe` (the alias above) |
| `ANDROID_KEY_PASSWORD` | key password |

Keep `beatvibe-release.jks` and its passwords backed up outside the repo. If you lose them, you can
never publish an update to the same app.

**Versions.** `versionName` in `app/build.gradle.kts` follows `MAJOR.MINOR.PATCH`: a major feature
update bumps MAJOR (1.0.0 → 2.0.0), a new minor feature bumps MINOR (1.0.0 → 1.1.0), a bug fix bumps
PATCH (1.0.0 → 1.0.1). See `.agents/rules/git-rules.md` → Versioning. The build number goes up on its own.

### Local

```bash
./gradlew assembleDebug    # app/build/outputs/apk/debug/app-debug.apk
```

## Contributing

See `.agents/rules/git-rules.md`: Conventional Commits, `main` is production, and larger work goes
through `feature/*` / `fix/*` branches merged by PR.
