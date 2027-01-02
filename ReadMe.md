Gish
====

Gish is a side-scrolling platformer video game with some physics puzzle elements developed by Cryptic Sea (pseudonym of Alex Austin), Edmund McMillen, Josiah Pisciotta and published by Chronic Logic in 2004. The game was featured in the first Humble Indie Bundle in May 2010. Following the success of the Humble Bundle promotion, Cryptic Sea pledged to go open source with the game which eventually happened under the GPLv2 on May 29, 2010. - [Wikipedia](https://en.wikipedia.org/wiki/Gish_(video_game)).

![Gish running on Motorola Photon Q](images/gish_motorola_photon_q.jpg)

This is my port of the Gish game to Android OS which uses SDL2, OpenAL and Ogg Vorbis libraries. In the port, you can select the rendering method through [GL4ES by ptitSeb](https://github.com/ptitSeb/gl4es) or OpenGL ES (thanks to the [Pickle](https://github.com/Pickle/GishGLES) for OpenGL ES renderer) libraries. I added touch controls developed by [SoD]Thor and some other improvements to the game engine.

![Gish Android Screen 1](images/gish_android_screen1.jpg)

![Gish Android Screen 2](images/gish_android_screen2.jpg)

![Gish Android Screen 3](images/gish_android_screen3.jpg)

[Gish port running on Motorola Photon Q, demonstration on YouTube](https://www.youtube.com/watch?v=GyMU2oV2LI4)

## Download

You need a copy of the PC game's data files; they are not included in the APK.

You can download APK-package for Android OS from the [releases](https://github.com/EXL/Gish/releases) section.

### Android version requirements

Requires **Android 5.0 (API 21) or later**. The build targets
**Android 16 (API 36)** and supports `armeabi-v7a`, `arm64-v8a`, `x86`,
and `x86_64` architectures. The app has been confirmed working on **Android 17**.

### Select the game files

1. Copy your Gish game folder, or a ZIP file of it, to your device, such as into Downloads.
   For Steam, find the folder in the game's **Properties → Installed Files → Browse**.
2. In Gish, tap **Select game files**, choose **Folder** or **ZIP file**, and select
   the folder containing `texture/face.tga` or the ZIP file.
3. Tap **Run Gish!**

The app reads the files where they are, so keep them there; it remembers your selection. Saves and recordings are stored separately in the app's own storage. See [game data information](assets_full/ReadMe-GishData.md) for supported game data versions.

## Build from source

<details>
<summary>Build instructions</summary>

### Requirements

- JDK 17
- Android SDK Command-line Tools
- Android SDK Platform 36 and Build Tools 36.0.0
- Android NDK 28.2.13676358

Install the Android SDK packages with `sdkmanager` (included in the Command-line
Tools), and accept the Android SDK licenses. Set `ANDROID_HOME` to your SDK
installation directory before building. For example, on Linux:

```sh
export ANDROID_HOME="$HOME/Android/Sdk"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
  "platforms;android-36" "build-tools;36.0.0" "ndk;28.2.13676358"
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses
```

### Build the APKs

Clone the repository and build from its directory:

```sh
git clone https://github.com/dsa-t/Gish
cd Gish
./gradlew assembleDebug assembleRelease
```

On Windows, run `gradlew.bat assembleDebug assembleRelease` instead.

The APKs are created here:

- Debug: `gish/build/outputs/apk/debug/gish-debug.apk`
- Release: `gish/build/outputs/apk/release/gish-release.apk`

The local release APK is unsigned unless you configure signing; see
`gish/build.gradle`. To install the debug build on a connected device with USB
debugging enabled, run:

```sh
adb install -r gish/build/outputs/apk/debug/gish-debug.apk
```

</details>

## More information

Please read [Porting Guide (in Russian)](http://exlmoto.ru/gish-droid) for more information about porting Gish to Android OS.
