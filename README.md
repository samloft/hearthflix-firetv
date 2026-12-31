<p align="center">
  <img src="docs/header.png" alt="HearthFlix">
</p>

# HearthFlix

[![Build](https://github.com/samloft/hearthflix-firetv/actions/workflows/build.yml/badge.svg)](https://github.com/samloft/hearthflix-firetv/actions/workflows/build.yml)
[![Tests](https://github.com/samloft/hearthflix-firetv/actions/workflows/tests.yml/badge.svg)](https://github.com/samloft/hearthflix-firetv/actions/workflows/tests.yml)
[![Release](https://img.shields.io/github/v/release/samloft/hearthflix-firetv)](https://github.com/samloft/hearthflix-firetv/releases)

HearthFlix was created out of frustration after finding a setup I was happy with (StreamFlix), but unable to have the same look and experience away from the browser.

HearthFlix is a native Android TV and Fire TV app for a Jellyfin server running the [StreamFlix](https://github.com/streamflix-dev/jellyfin-streamflix) plugin. It follows that plugin's TV interface, with remote control and native playback.

This is a separate project. It is not StreamFlix, and it is not published by the StreamFlix authors.

## Screenshots

<p align="center">
  <img src="docs/screenshots/home.png" alt="Home" width="800">
</p>
<p align="center">
  <img src="docs/screenshots/movies.png" alt="Movies" width="800">
</p>
<p align="center">
  <img src="docs/screenshots/new-and-popular.png" alt="New and Popular" width="800">
</p>
<p align="center">
  <img src="docs/screenshots/details.png" alt="Title page" width="800">
</p>
<p align="center">
  <img src="docs/screenshots/player-controls.png" alt="Player controls" width="800">
</p>

## Features

Version 1.0.0 covers server address, QR, Quick Connect and password sign-in, profiles and PINs, Kids mode, home, categories, library pages, My List, search, details, episodes, playlists, playback, picture-in-picture, trailers, profile settings and household features.

It needs Fire OS 6 or Android 7.1 and later. It was developed against Jellyfin 12.4 with StreamFlix 1.0.3.

A few things differ from the web interface:

- A title opens as a full-screen page instead of a window.
- Choosing an episode plays it.
- The player has no subtitle search or Watch Together.
- The banner at the top of Home only plays trailer files stored on the server.
- Live TV, books, music, photos, themes and the administrator's media tools are not included.

## Browsing and search

- **Full library.** Browse All, in the top bar of Movies, Shows, Collections and library pages, opens every title with sorting, filters for genre, year, watch status, rating and studio, and an A–Z row. The "All ..." grid at the end of those pages has the same link and keeps loading as you move down.
- **Quick actions.** Hold Select on a card, or press the remote's Menu key.
- **Continue Watching.** Remove one title from its quick actions, or several with Manage at the end of the row. Undo works until you leave the profile.
- **My List.** Filter by movies, shows or unwatched, or shuffle. This and Manage follow the plugin's My List tools setting.
- **Search.** Finds titles, episodes, people and genres. Recent searches are kept on this device for each profile. Hold Select on one to forget it. As on the web, Kids profiles don't search for people.
- **Coming Soon.** New & Popular has All, Trending, Coming Soon and Just Added tabs. Coming Soon groups upcoming episodes by when they air, up to 200, and lists Seerr requests that haven't arrived. The plugin sends no release dates for requests, so they appear under Later.

Jellyfin has to import unaired episodes first. In Jellyfin 12, open the settings of the built-in TMDb plugin, tick "Create unaired (upcoming) episodes from metadata fetched for series", tick the TV libraries under Libraries, and scan the libraries. Older servers need TheTVDB plugin and its Missing Episode Fetcher. Jellyfin's "Display missing episodes" setting isn't needed, and the app leaves episodes without a file out of episode lists either way.

## Title page

- **Cast and genres.** Choose a name or genre above the buttons, or anyone in the Cast & Crew row, to see their other titles. A person's page shows their photo, birth details and biography when Jellyfin has them.
- **Audio, subtitles and versions.** The choices sit to the right of the buttons and apply when you press Play. On a series they apply to the episode that would play next, and the audio and subtitle choices carry on to later episodes. Version only appears when a title has more than one file.
- **Coming Soon.** A series with episodes still to air lists them below its episodes, with the air date and a countdown.
- **Collections.** A timeline or poster grid with progress, total runtime and sorting. Choosing a film on the timeline plays it. This follows the plugin's collection showcase setting.
- **Extras and split films.** Bonus features get their own row. A film split across several files plays them one after another, and each part can be started from the Parts row.
- **Media info.** Under More, or in an episode's quick actions. On the web only administrators can open it. Here every profile can, but the file path only shows outside Kids mode when the profile's Jellyfin account is an administrator.
- **Playlists.** Add a title from More or from quick actions. Playlists live under My List, where you can create, reorder, trim and delete them. Play All, Shuffle or choosing an entry starts a queue that carries on by itself, and the player's episode button opens that queue. Only video playlists are shown. As on the web, Kids profiles don't have playlists.

## Settings

Open Settings from the profile picture at the top right. Changes apply when you press Save and are stored in the household profile, so the web interface follows them too.

- **Playback.** Autoplay the next episode, trailer previews in the Home banner and their sound, and automatic skipping of intros and recaps. Options the server has turned off are left out.
- **Appearance.** The poster badge style.
- **Home Rows** and **Menu Tabs.** Reorder them with the arrows and untick any you don't want. Built-in tabs and library tabs share one list. Top 10 starts unticked, because it only gets a tab when chosen.
- **Use Server Default** resets badges, rows and tabs, and also the theme, sizes and language chosen on the web. Playback settings stay.

Without a household sign-in, tabs can only be reordered. The plugin doesn't let Kids profiles change settings, so they have no Settings entry.

## Household

Most of these are in the menu behind the profile picture. Each profile only sees what it may use.

- **Recommendations.** Recommend to Profile is under More on a title's page and in quick actions. A note is optional. Unread recommendations appear first on Home. Hold Select on one to remove it, or use Dismiss All at the end of the row. Kids profiles can receive recommendations but not send them.
- **Notifications.** The bell lists recommendations, titles added in the last week and Seerr requests that are ready. Which arrivals have been seen is remembered on this device.
- **Watch Stats.** Watch time, top genres, most-watched shows, eras, cast and recent titles, for all time, this year, last year or the last 30 days. The whole watch history is counted.
- **Seerr requests.** Search adds an Available to Request row and a Request tab. Series can be requested by season. Media Requests tracks them, and pending ones can be cancelled.
- **Quick Connect.** Enter the six-digit code from another device to sign it in as this profile.
- **Manage Profiles.** Administrators can add and delete profiles and change names, avatars, PINs, maturity ratings, Kids mode and bedtime. Everyone else can edit their own name, avatar and PIN. A new profile gets a new Jellyfin account. Deleting a profile keeps its Jellyfin account. Photo avatars, library access and other advanced options are on the web.
- **Guest Passes.** Create a temporary pass and show its QR code, or revoke one.
- **Signed-in Devices.** Administrators can sign out one device or all of them.

## Sign-in

The TV shows a QR code. Scan it with a phone, or open the address under the code.

When the plugin's TV Quick Connect and Jellyfin Quick Connect are both on, the QR screen also offers Quick Connect. The TV shows a six-character code. Enter that code under Quick Connect on a phone or browser that is already signed in. The code under the QR code is a different pairing code and won't work there. The server refuses the sign-in when the approving account is a Kids profile.

If the server allows it, the QR screen also offers sign-in with a Jellyfin username and password. When only the administrator fallback is on, the button reads Admin Sign-In. The password isn't stored.

## Home banner

The artwork slowly zooms out and drifts, with the same movement as on the web. It holds still while you browse the rows below or have something else open, and doesn't move at all when animations are turned off in the device's developer options.

The banner plays a short, silent piece of the title's trailer, for as long as the server's setting says. The speaker button turns the sound on, and that choice is kept on this device for each profile. The preview stops when you move down the page or open something.

Only trailer files stored on your server play here, such as `Film-trailer.mp4` beside the film or a `trailers` folder. Titles without one keep their artwork. Unlike the web interface, the banner never uses YouTube.

A trailer gets up to 6 seconds to start, where the web interface allows 3.5. If three trailers in a row fail to start, previews stop until the profile is opened again.

## Kids mode

Leaving a Kids profile needs an adult, unless the profile's exit lock is turned off in the plugin settings. If any adult profile has a PIN, the app asks for one. Otherwise it shows four number words to type as digits. The same check covers changing server and signing out.

A Kids profile only shows titles that its Jellyfin account may see. The plugin limits that account to age 7, or 5 for Little Kids. Jellyfin counts a PG rating as 8, so PG titles stay hidden.

**Adult Unlock Tonight** on the bedtime screen, or on the profile picker, lifts bedtime until it ends that night, after the same check. The unlock is remembered on this device. Unless the household signed in as an administrator, the client API keeps refusing the profile after an unlock. The app then loads Home through the web interface's call, which applies the same Kids filter, and goes without trailers, skip markers and recommendations until bedtime ends.

## Playback

[Media3](https://developer.android.com/media/media3) plays the original file whenever the device can decode it. The app tells Jellyfin what the device supports, and Jellyfin converts anything else. The position is sent to Jellyfin every 10 seconds, and when playback pauses, jumps or stops.

| Remote | While watching |
|---|---|
| Select | Pause or play |
| Left, Right | Back 10 seconds, forward 30 seconds. Hold to go faster. |
| Up, Down | Show the controls |
| Rewind, Fast Forward, Play/Pause | The same, from anywhere in the player |
| Back | Close the panel, then the controls, then the player |

The Trailer button on a title's page plays the trailer file stored on the server when there is one. [Trailarr](https://nandyalu.github.io/trailarr/) can download those automatically. Otherwise it opens the trailer in the YouTube app. Devices without that app, and Kids profiles, get YouTube's player in a small web view. Nothing else in the app uses one.

The speed button at the right of the controls opens these options:

- **Night Mode (Dialogue)** lifts quiet dialogue and holds back loud scenes, using the same filter settings as the web player. The device has to decode the sound for this, so Dolby passthrough is off while it's on. If the device can't decode a track, the server converts it. It lasts until you leave the player.
- **Picture Size** fits, zooms or stretches the picture. It also lasts until you leave the player.
- **Match Refresh Rate** switches the TV to a rate that suits the video before playback starts, and back afterwards. It's on by default and remembered for this device. It can only use the rates the device offers apps. Some Fire TV models need "Match Original Frame Rate" turned on in their display settings, and some offer only 50 and 60 Hz. The panel says when nothing suits the current video.
- **Picture-in-Picture** puts the film in a small window so you can use the rest of the TV. It appears when the device supports it, which Fire TV Stick 3rd Gen does from Fire OS 7. Home does the same while a film is playing. On Fire TV, hold Home to move, enlarge or close that window. Closing it stops playback. Fire OS 6 has no picture-in-picture, so the option is left out there.

The controls also show when the video will end, allowing for the playback speed.

While a profile is open on screen, the TV appears in the cast menu of other Jellyfin apps that can control this Jellyfin user. They can start titles, add to the queue, pause, seek, skip, change tracks, move around the menus, open a title's page or Settings and show messages. Volume stays with the TV's own remote. Titles sent to a Kids profile go through the same filter as browsing, and nothing is accepted during bedtime or at the profile picker.

## Server requirements

- Jellyfin with the StreamFlix plugin and its Custom Client API turned on
- The `auth`, `profileSync`, `discovery` and `segments` scopes enabled. `segments` is for Skip Intro and similar. `seerr` adds media requests.

## Install

Download `hearthflix-firetv-1.0.0.apk` from [Releases](https://github.com/samloft/hearthflix-firetv/releases).

1. On the Fire TV, open Settings > My Fire TV > About and select the device name seven times. This reveals Developer Options. The address is under About > Network.
2. In Settings > My Fire TV > Developer Options, turn on ADB debugging.
3. On a computer on the same network:

   ```sh
   adb connect <fire-tv-ip>:5555
   adb -s <fire-tv-ip>:5555 install -r hearthflix-firetv-1.0.0.apk
   ```

4. Allow the connection when the TV asks. If the first command says `unauthorized`, run it again.

The app appears under Your Apps & Channels. The same `install -r` command updates it and keeps the sign-in. `adb uninstall app.hearthflix.firetv` removes it. The earlier `app.streamflix.firetv` package is a different app and can be uninstalled separately.

Without a computer, put the APK somewhere on your network that the Downloader app can reach, allow Downloader under Install unknown apps, and open the address in it.

## Build

You need JDK 17 and the Android SDK with `platforms;android-36` and `build-tools;36.0.0`. The project downloads Gradle 9.9.4 itself. On a Mac with Homebrew:

```sh
brew install openjdk@17
brew install --cask android-commandlinetools
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
sdkmanager "platforms;android-36" "build-tools;36.0.0" platform-tools
```

Create `local.properties` in the project folder. It stays on your computer.

```properties
sdk.dir=/opt/homebrew/share/android-commandlinetools
# Optional: pre-fills the first-run server address
hearthflix.defaultServerUrl=http://your-server:8096
```

### Release build

```sh
scripts/release.sh
```

This runs the unit tests and writes `build/release/hearthflix-firetv-1.0.0.apk`. Add the Fire TV's address to install it straight away: `scripts/release.sh 192.168.1.20`.

This package is `app.hearthflix.firetv`. It installs beside any earlier StreamFlix build rather than updating it.

### Development build

`./gradlew testDebugUnitTest assembleDebug` writes `app/build/outputs/apk/debug/app-debug.apk`. It installs beside the release build as a separate app with its own sign-in.

## Security

- Tokens are encrypted with a key held in Android Keystore, and are excluded from backups.
- Over plain HTTP, tokens and passwords cross your network unencrypted. Use HTTPS if other people share the network.
- Signing out deletes the stored tokens and revokes the Jellyfin token. The plugin has no endpoint for revoking one household session, so that token stays valid on the server until it expires. An administrator can end all sessions from Signed-in Devices or the plugin settings.

## Licence

GPL-3.0, because it includes icon shapes and interface logic from StreamFlix. The Inter font is under the SIL Open Font License; see `licenses/Inter-OFL.txt`.

The app's logo is original to this project.
