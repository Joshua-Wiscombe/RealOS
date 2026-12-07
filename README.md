# RealOS

A home screen for Android TV and Google TV with IPTV built in. Frosted glass and warm gold on a dark background, your apps, what's playing, and Live TV, movies and series from your own Xtream Codes provider, all in one place.

![RealOS home](art/realos-home-mockup.png)

The repo builds two apps from the same code:

| Module | What it is | Package |
| --- | --- | --- |
| `stream` | The IPTV screens: sign-in, Home, Live TV, Sports, Movies, Series, Search, player. A library, not an app. | `app.realos.stream` |
| `launcher` | **RealOS**, the home screen. Adds your apps, Now Playing, the clock and the glass look around `stream`. | `app.realos.tv` |
| `realstream` | **RealStream**, the IPTV app on its own, for any Android TV, Fire TV or Google TV. | `app.realstream.tv` |

RealOS doesn't come with any channels or content. You sign in with your own provider's server address, username and password.

## Build

You need JDK 17 and the Android SDK (compileSdk 34). Then:

```sh
./gradlew :launcher:assembleRelease :realstream:assembleRelease
```

The APKs land in `launcher/build/outputs/apk/release/` and `realstream/build/outputs/apk/release/`.

### Signing

Release builds look for `~/.couchstream/keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it they're signed with the debug key, which is fine for trying things out. Keep your real key backed up and out of the repo: an app signed with a different key can't be updated in place.

## Install on a TV

Turn on developer options and network debugging on the TV, then:

```sh
adb connect <tv-ip>:5555
adb install -r launcher/build/outputs/apk/release/launcher-release.apk
```

### Make it the home screen

Open RealOS and choose **Make it home**. Android asks you to confirm.

Google TV still sends the remote's Home button to its own home screen, whatever the default is. RealOS has a small accessibility service, **RealOS Home button and quick panel**, that takes Home first and opens RealOS instead. Turn it on once over adb (this replaces any other accessibility services you have on):

```sh
adb shell settings put secure enabled_accessibility_services app.realos.tv/app.realos.launcher.RemoteWatch
adb shell settings put secure accessibility_enabled 1
```

### Quick panel

Hold Home, or press the remote's star button, from any app. A glass panel opens on the right, over whatever is playing, with the time, Now Playing, and Wi-Fi, Display & sound, Bluetooth pairing, Screensaver, Apps, Live TV settings, Accessibility and all settings. Back or the star button closes it. This takes over the star button, so a shortcut you set on it in Google TV stops working.

### Now Playing

To show what other apps are playing, RealOS needs notification access. Google TV has no screen for this, so grant it once over adb:

```sh
adb shell cmd notification allow_listener app.realos.tv/app.realos.launcher.MediaListener
```

### Wallpapers

Home is kept calm: a photo with the time on it, then Continue Watching and your apps. Search is to the left on the bar, and Live TV, movies and series are to the right. Home shows the photos in `launcher/src/main/assets/wallpapers/`, a new one every 30 seconds. That folder is kept out of the repo, so add your own landscape JPEGs (1920×1080 is plenty) before you build. Without any, Home uses the plain dark background.

## Try it without a provider

`tools/mock-xtream.py` is a pretend Xtream Codes server with made-up channels, movies and series that play public sample videos:

```sh
python3 tools/mock-xtream.py
adb reverse tcp:8899 tcp:8899
```

Then sign in on the TV or emulator with server `http://127.0.0.1:8899`, username `demo`, password `demo`.

## Art

`art/` holds the logos, icons, TV banners and the home screen mock-up for both apps.
