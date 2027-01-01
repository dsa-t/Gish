Gish
====

Gish is a side-scrolling platformer video game with some physics puzzle elements developed by Cryptic Sea (pseudonym of Alex Austin), Edmund McMillen, Josiah Pisciotta and published by Chronic Logic in 2004. The game was featured in the first Humble Indie Bundle in May 2010. Following the success of the Humble Bundle promotion, Cryptic Sea pledged to go open source with the game which eventually happened under the GPLv2 on May 29, 2010. - [Wikipedia](https://en.wikipedia.org/wiki/Gish_(video_game)).

![Gish running on Motorola Photon Q](images/gish_motorola_photon_q.jpg)

This is my port of the Gish game to Android OS which uses SDL2, OpenAL and Ogg Vorbis libraries. In the port, you can select the rendering method through [GL4ES by ptitSeb](https://github.com/ptitSeb/gl4es) or OpenGL ES (thanks to the [Pickle](https://github.com/Pickle/GishGLES) for OpenGL ES renderer) libraries. I added touch controls developed by [SoD]Thor and some other improvements to the game engine.

![Gish Android Screen 1](images/gish_android_screen1.jpg)

![Gish Android Screen 2](images/gish_android_screen2.jpg)

![Gish Android Screen 3](images/gish_android_screen3.jpg)

[Gish port running on Motorola Photon Q, demonstration on YouTube](https://www.youtube.com/watch?v=GyMU2oV2LI4)

## Download and install on Android

You need a copy of the PC game's data files; they are not included in the APK.

### Android version requirements

Requires **Android 5.0 (API 21) or later**. The build targets **Android 16 (API 36)** and supports `armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64` architectures. The app has been confirmed working on **Android 17**.

### 1. Download the APK

1. Open the [latest Gish release](https://github.com/dsa-t/Gish/releases/latest)
   and download the `.apk` under **Assets**.
2. If downloaded on a computer, transfer the APK to your device.

### 2. Install the APK

1. Open the downloaded APK from your browser or your device's Files app and tap **Install**.
2. If prompted, allow your Files app or browser to install apps, then retry.
3. Open **Gish**.

### 3. Select the game files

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

### Publish a GitHub Release

GitHub Actions builds a signed APK when you push a version tag. Without signing
secrets, it generates a temporary test key for each build. The APK is labeled
`test-signed` and cannot be upgraded by a build signed with a different key.
Uninstalling the app removes its app data.

#### Set up a release signing key

For upgradeable releases, use the same signing key for every release. If you
already have a release keystore, use it instead of creating a new one. Otherwise,
run this command on your own computer with a JDK installed:

```sh
keytool -genkeypair -v -keystore gish-release.jks -storetype PKCS12 -alias gish -keyalg RSA -keysize 2048 -validity 10000
```

Follow the prompts and choose a strong keystore password. Keep the keystore and
password in a secure backup outside the repository. Never commit or share them.

Encode the keystore so it can be stored as a GitHub Actions secret. On Linux,
run the following and copy the output:

```sh
base64 -w 0 gish-release.jks
```

On Windows, run this in PowerShell to copy it to the clipboard:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\gish-release.jks")) | Set-Clipboard
```

In the GitHub repository, open **Settings → Secrets and variables → Actions**.
Choose **New repository secret** and add all four secrets:

- `GISH_RELEASE_KEYSTORE_BASE64`: the encoded keystore
- `GISH_RELEASE_STORE_PASSWORD`: the keystore password
- `GISH_RELEASE_KEY_ALIAS`: `gish` (or your existing key's alias)
- `GISH_RELEASE_KEY_PASSWORD`: the key password (the keystore password for the
  PKCS12 key created above)

The encoded keystore is sensitive too. Do not paste it into issues, chat, or
source files. Once the secrets are saved, clear it from your clipboard.
Existing test-signed installs cannot be upgraded with the new key.

Create and push a version tag, for example:

```sh
git tag v1.2.1
git push origin v1.2.1
```

Actions builds a signed APK named for the tag (for example,
`gish-v1.2.1.apk`, or `gish-v1.2.1-test-signed.apk` without secrets) and
attaches it to a draft GitHub Release. Review the draft and publish it when it
is ready.

</details>

## More information

Please read [Porting Guide (in Russian)](http://exlmoto.ru/gish-droid) for more information about porting Gish to Android OS.
