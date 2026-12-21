# ChannelHome for Fire TV

A Wii Menu–inspired launcher for Android TV and Fire TV. This is a launcher-only fork of [saisarathbb/firetv-clean-root](https://github.com/saisarathbb/firetv-clean-root), built on [Gathin23/CleanYourTV](https://github.com/Gathin23/cleanyourtv).

**v31** brings back the springy blue focus ring. The ring glides between apps while the tiles stay still. Press OK and the whole menu zooms toward the selected channel as the preview fades in.

## Screenshots and demo

| Home menu | Channel preview |
| --- | --- |
| ![Channel grid with a cyan focus ring, clock and app tiles](docs/media/home.png) | ![Prime Video preview with Wii Menu and Start buttons](docs/media/channel-preview.png) |

[![Animated demo of the focus ring sliding between apps and the menu zooming into a channel](docs/media/navigation.gif)](docs/media/navigation.mp4)

[Download the 720p MP4](https://raw.githubusercontent.com/Rapou7/ChannelHome-FireTV/main/docs/media/navigation.mp4). Recorded on a Fire TV Stick Lite running v31.

## Using the remote

| Control | Action |
| --- | --- |
| Direction pad | Move through the 4 × 3 grid. Pause for a moment to see the channel name. |
| Left or right at a page edge | Slide to the adjacent page. Its first or last column peeks in from the side. |
| OK | Preview the selected channel. Choose **Start** to open the app. |
| Left or right in a preview | Move between buttons, then step through channels. The list wraps in both directions. |
| Back | Zoom back to the current channel. |
| Hold OK on a tile | Open the app’s system details. |
| Down from the last row | Reach Wi-Fi and Settings. |

The clock and date use the device locale. The background music fades out when a preview opens and resumes when you return. The startup chime has a two-minute cooldown.

## Build and try it

Use JDK 17, Android SDK 34 and the included Gradle wrapper. Set `ANDROID_HOME` to your SDK directory.

```sh
git clone https://github.com/Rapou7/ChannelHome-FireTV.git
cd ChannelHome-FireTV/launcher
./gradlew testReleaseUnitTest assembleRelease
```

With a single test device connected over ADB, install and open the launcher.

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell am start -n com.gathin.tvhome/.MainActivity
```

This opens the app without changing the default Home handler. The package ID is shared with CleanYourTV. Android requires the same signing key for in-place updates. Local builds use the developer’s Android debug key.

Edit [config.xml](launcher/app/src/main/res/values/config.xml) to change the pinned apps and hidden packages. Rebuild to apply the changes.

## Sound packs

The public build includes original synthesized effects and music. [make_sounds.py](launcher/tools/make_sounds.py) generates the bundled files using Python 3 and FFmpeg. No Nintendo audio is included.

For a personal sound pack, place your own replacement files under `launcher/app/src/localAudio/res/raw/`. Match the filenames and formats in [the bundled pack](launcher/app/src/main/res/raw). This directory is ignored by Git. From the launcher directory, build with the optional overlay enabled.

```sh
./gradlew -PlocalAudio=true assembleRelease
```

The optional [audio preparation script](launcher/tools/prepare_menu_audio.py) supports a specific locally supplied WAV archive and menu MP3. It uses Python 3, NumPy and FFmpeg. Run it from the launcher directory only if you have the matching inputs and permission to use them.

## Credits

- [saisarathbb/firetv-clean-root](https://github.com/saisarathbb/firetv-clean-root/tree/c6b01c0a0fdeb64e0b980e3b7db2997aaa422443/launcher) provided the Fire OS launcher base and settings integration. The original project history is preserved in this fork.
- [Gathin23/CleanYourTV](https://github.com/Gathin23/cleanyourtv) provided the underlying native Android launcher.
- [koopthekoopa/wii-ipl](https://github.com/koopthekoopa/wii-ipl) and observations in [Dolphin](https://dolphin-emu.org/) informed the motion and sound timing.

See the [MIT license](LICENSE), [CleanYourTV attribution](CleanYourTV-LICENSE.txt) and [Outfit font license](launcher/FONT-LICENSE-OFL.txt). ChannelHome is an independent fan project unaffiliated with Nintendo or Amazon.
