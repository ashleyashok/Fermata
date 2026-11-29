## Fermata Stremio: your Stremio library on the Android Auto screen
[![Download the latest APK](https://img.shields.io/github/v/release/ashleyashok/Fermata-Stremio?label=Download%20APK&logo=github&style=for-the-badge)](https://github.com/ashleyashok/Fermata-Stremio/releases/latest)

**Stremio compatible.** This fork of [Fermata Auto](https://github.com/AndreyPavlenko/Fermata) adds a built-in
[Stremio add-on](#stremio-add-on): sign in with your Stremio account and the add-ons you already use come with you,
on your phone and on your car's Android Auto screen. The official Stremio app doesn't run on Android Auto.

* **Your existing Stremio setup:** sign in once and your account's add-on collection syncs, including
  community and debrid add-ons, so catalogs and streams match what you see in Stremio.
* **Torrent streaming built in:** torrent streams play through an embedded BitTorrent engine with seeking,
  with no separate Stremio server or companion app needed.
* **Made for the car screen:** browse catalogs, search, pick a season and episode, and play, all from
  Fermata's Android Auto interface. A Stop button sits next to Play/Pause, and Stremio videos never start
  playing by themselves when the car starts.
* **Continue watching, synced:** your Stremio account's in-progress titles appear at the top, and your
  position syncs back so the Stremio TV and web apps resume where you left off.
* **Subtitles from your add-ons:** subtitles from OpenSubtitles and other subtitle add-ons appear in the
  player's subtitle menu.
* **Voice:** *"Hey Google, play Severance on Fermata"* resumes the episode you were on.
* **Downloads for trips:** download a stream at home over Wi-Fi and watch it later without a connection.

> **Safety:** only watch video while parked. Keep your eyes on the road while driving.

Releases from this fork use the package ID `me.aap.fermata.auto.stremio`, so they install next to the official
Fermata Auto instead of replacing it. For the official app, see the
[upstream releases](https://github.com/AndreyPavlenko/Fermata/releases/latest).

## About Fermata
Fermata Media Player is a free, open source audio, video and TV player with a simple and intuitive interface. It is focused on playing media files organized in folders and playlists.

Supported features:

* Play media files organized in folders
* IPTV addon with support for XMLTV EPG and Catchup
* Stremio addon: sign in to your Stremio account, browse your add-ons, play HTTP or torrent streams, continue
  watching with synced progress, add-on subtitles, voice search and offline downloads (this fork)
* Remembers the last played track and position for each folder
* Support for favorites and playlists
* Support for CUE and M3U playlists
* Support for bookmarks
* Audio effects: Equalizer, Bass/Volume Boost and Virtualizer
* Configure audio effects for individual tracks and folders
* Configure playback speed for individual tracks and folders
* Customizable titles and subtitles
* Support for Android Auto
* Support for Android TV
* Show favorites and playlists on Android TV home screen
* Pluggable media engines: MediaPlayer, ExoPlayer and VLC
* Video player with support for subtitles and audio streams (VLC Engine only)

## Stremio add-on
The Stremio add-on lives in [`modules/stremio`](modules/stremio) and works in the app and in Android Auto.

* **Sign in:** open the Stremio section, tap the floating button and choose *Sign in to Stremio* (email and
  password) or *Sign in with auth key*. Your account's add-on collection is synced; the password is sent to
  Stremio once and never stored. Use *Sync add-ons* to pick up add-ons you change in Stremio later.
* **Without an account:** Cinemeta is added on first launch, and *Add add-on by URL* accepts any
  `manifest.json` or `stremio://` link.
* **Browse:** catalogs from every add-on, search across add-ons, and seasons and episodes for series.
  Each title lists the streams offered by all add-ons that serve it.
* **Playback:** HTTP streams play directly. Torrent streams play through a built-in BitTorrent engine
  ([libtorrent4j](https://github.com/aldenml/libtorrent4j)) that downloads the selected file in order,
  ahead of the playback position, so seeking works.
* **Stop and autoplay:** the play bar has a ⏹ Stop button next to Play/Pause, on the phone and on the car
  screen. Switching the car off stops a Stremio video instead of pausing it, and Android Auto's automatic
  *play* when the car starts is ignored for Stremio, so nothing plays until you pick a title. Your position
  is still saved, and music and other media resume as usual.
* **Continue watching:** when you're signed in, a *Continue watching* folder at the top lists your Stremio
  account's in-progress titles, newest first, with the time left. Your position is saved per episode rather
  than per stream, so switching to another stream of the same episode resumes at the same spot. Progress is
  synced to your Stremio account when you pause or stop, and a newer position from another Stremio app wins.
* **Subtitles:** subtitles from your account's subtitle add-ons (for example OpenSubtitles v3) are listed in the
  player's subtitle menu, labelled with their language and add-on. Your device language and English are listed
  first. They stay off until you pick one; turn on *Turn on subtitles automatically* in the Stremio menu to
  select one in your language automatically.
* **Voice search:** say *"Hey Google, play &lt;title&gt; on Fermata"* to resume the episode you were watching, or add
  *"season 2 episode 3"* for a specific episode. Titles in your library are matched first, then the add-ons'
  search. HTTP and debrid streams are preferred over torrents because they start faster.
* **Downloads:** long-press a stream and choose *Download for offline*. HTTP and torrent streams can both be
  downloaded. Progress shows in a notification and in the *Downloads* folder, where you can play, cancel,
  retry or delete. Downloads wait for Wi-Fi by default (*Download over Wi-Fi only* in the Stremio menu), keep
  running with the screen off, and resume after an interruption or app restart. Files are kept in the app's
  storage and are removed if you uninstall the app.

Known limitations:
* The first torrent can take a while to start while peers are found. If playback gives up, press play again.
* One torrent streams at a time. Its data is kept in the app cache until another torrent starts or the app
  restarts, and it keeps downloading and uploading after you stop watching until then.
* Finishing an episode doesn't mark it as watched in the Stremio app's episode list.
* Downloading a torrent that is currently streaming stops the stream.
* Voice search depends on Google Assistant passing the request to Fermata, which varies by device and car.
* After a Stremio video is stopped, the steering-wheel play button doesn't restart it; pick it from the screen.

## Building the project
* Download and install the latest Android SDK or Android Studio from https://developer.android.com/studio/
* Set the environment variable ANDROID_SDK_ROOT pointing to the SDK directory
```bash
export ANDROID_SDK_ROOT=<path to android SDK>
```

### Clone the repository
```bash
git clone --recurse-submodules https://github.com/AndreyPavlenko/Fermata.git
cd Fermata
```

### Build AAB
```bash
./gradlew bundleAutoRelease -PAPP_ID_SFX=.type.your.pkg.sfx.here
find $PWD -name *.aab
```

### Build APK
```bash
./gradlew bundleAutoRelease -PAPP_ID_SFX=.type.your.pkg.sfx.here
find $PWD -name *.apk
```

### Building in docker
```bash
docker run -ti --name Fermata andreypavlenko/fermata
```
Enter the requested key alias and password, when prompted.
Build the required package using the above commands.
To copy the built package to the host machine, open a new terminal and run:
```bash
docker cp Fermata:/home/mobiledevops/Fermata/fermata/build/outputs/bundle/autoRelease/ .
```

### Building this fork in docker
```bash
git clone https://github.com/ashleyashok/Fermata-Stremio.git
cd Fermata-Stremio
```
This builds the arm64 APK from your local checkout with the image from [`docker/Dockerfile`](docker/Dockerfile),
without the interactive entrypoint. A key store is created at `res/fermata.jks` on the first build; keep it,
because updates must be signed with the same key. The image is x86_64 only, so it runs under emulation on
Apple Silicon. The `PATH` change makes `ninja` available to the whisper module's native build.
```bash
docker run --rm --platform linux/amd64 --entrypoint /bin/bash -e NO_GS=true \
  -v "$PWD":/home/circleci/Fermata -v fermata-gradle:/home/circleci/.gradle -w /home/circleci/Fermata \
  cimg/android:2025.11.1-ndk -c 'export PATH=/home/circleci/android-sdk/cmake/4.1.2/bin:$PATH; \
  ./gradlew -PABI=arm64-v8a -PAPP_ID_SFX=.stremio fermata:packageAutoReleaseUniversalApk'
```
The APK is written to `fermata/build/outputs/apk_from_bundle/autoRelease/`.

## License
Fermata is licensed under the [GNU General Public License v3.0](LICENSE), and so is this fork.

Copyright © Andrey Pavlenko and Fermata contributors.

Copyright © 2026 Ashley Peedikaparambil, for the Stremio add-on in [`modules/stremio`](modules/stremio) and the
related changes in the `fermata` module, released under the same license.

Fermata Stremio is not affiliated with or endorsed by Stremio.
