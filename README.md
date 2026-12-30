# CleanOS Home

A clean, dark glass launcher for Fire TV. Kotlin, Jetpack Compose and Compose for TV. No Google Play Services, no background services, no ads.

![Home screen](docs/home.jpg)

| Details | All apps | App menu |
| --- | --- | --- |
| ![Details](docs/details.jpg) | ![All apps](docs/apps.jpg) | ![App menu](docs/menu.jpg) |

## Features

- Trending movies and shows from TMDB, with a details page. Works offline with cached content.
- Dock with five favourite apps, and a grid of all apps below it.
- App options: add to dock, move, hide, app info, uninstall.
- Background colour follows the focused card.
- Without a TMDB key the top row shows your favourite apps.

Built for and tested on a Fire TV Stick 4K Plus (Fire OS 8, Android 11). Needs Android 11 or newer.

## Remote

| Button | Action |
| --- | --- |
| D-pad | Move. Down from the dock opens all apps |
| Select | Open |
| Hold Select, or Menu | App options |
| Back | Close or go up. Does nothing on the main screen |

## Build

Needs JDK 17 and the Android SDK (platform 36).

1. Copy `local.properties.example` to `local.properties` and set `sdk.dir`.
2. Optional: set `tmdb.key` to a free [TMDB](https://www.themoviedb.org/settings/api) API key or read token.
3. Build:

```
./gradlew testDebugUnitTest assembleDebug
```

The key is compiled into the APK, so do not share an APK built with your key.

### Signed release

Create a keystore outside the repository:

```
keytool -genkeypair -keystore /path/to/home.jks -storetype PKCS12 -alias home -keyalg RSA -keysize 4096 -validity 10950
```

Create `keystore.properties` (ignored by git), with forward slashes in the path:

```
storeFile=/path/to/home.jks
storePassword=...
keyAlias=home
keyPassword=...
```

Then:

```
./gradlew assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

## Install

On the TV, turn on Settings > My Fire TV > Developer options > ADB debugging. Then, with your TV's address:

```
adb connect TV_IP:5555
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.stefanvasilescu.tvlauncher/.MainActivity
```

## Uninstall

```
adb uninstall com.stefanvasilescu.tvlauncher
```

## Good to know

- Fire OS keeps its own launcher on the Home button. Open this one from the Fire TV app list.
- The settings icon opens Fire TV settings, which are part of Amazon's home screen. Back from there stays on Amazon's home screen.
- Fire TV may ask for your parental control PIN before showing app info.
- Selecting a title opens its details, not a streaming app.

## Credits

This product uses the TMDB API but is not endorsed or certified by TMDB. Artwork and logos in the screenshots belong to their owners.

## License

[MIT](LICENSE)
