# F-Droid

This file tells you how the app gets to F-Droid. It is written to ASD-STE100 rules.

## How F-Droid builds the app

F-Droid does not use an APK from this project. The F-Droid build server builds the app from the source code:

1. The server finds a new `android-v*` tag in this repository.
2. The server builds the `fdroid` flavor with `assembleFdroidRelease` in `androidApp`.
3. The server scans the source code and the build for non-free code.
4. The server signs the APK with the F-Droid key and publishes it.

A new version can take a few days to one week to show on F-Droid.

The F-Droid key is not the Google Play key. A user cannot update from the Google Play version to the F-Droid version. The user must remove one version before the user installs the other version.

## The `fdroid` flavor

The `fdroid` flavor has no Google Play services. It has no QR code scanner and no Wear OS link. The `storeModule()` of each flavor binds the parts that need Google Play services.

Do not add a Google Play services, Firebase or ML Kit library to the `fdroid` flavor. Use `playImplementation` for a library of this type. The `check-pr-android.yml` workflow fails if the `fdroid` runtime classpath gets one of these libraries.

## The store text

F-Droid reads the store text and the images from `fastlane/metadata/android/en-US/`:

| File | Content |
|------|---------|
| `title.txt` | The app name |
| `short_description.txt` | The short description, 80 characters maximum |
| `full_description.txt` | The full description, 4000 characters maximum |
| `changelogs/<versionCode>.txt` | The release notes of one version, 500 characters maximum |
| `images/` | The icon, the feature graphic and the phone screenshots |

The full description is the Google Play text in `store-listing.md`, with an F-Droid section. If you change the Google Play text, change `full_description.txt` too.

The release workflow writes `changelogs/<versionCode>.txt` for the new version code. The text is the same as the Google Play release notes. The workflow commits the file on top of `main`, and the tag points to that commit. The version bump pull request then adds the file to `main`.

To write your own release notes, add `changelogs/<versionCode>.txt` to `main` before the release. The workflow does not replace a file that exists.

## The first submission

Do these steps one time:

1. Fork `https://gitlab.com/fdroid/fdroiddata`.
2. Add the file `metadata/io.music_assistant.client.yml` with the recipe below.
3. In the build entry, set `commit` to the full hash of the first `android-v*` tag that has the `fdroid` flavor. Get the hash with `git rev-list -n1 <tag>`. F-Droid does not accept a tag name in `commit`.
4. Push the branch to your fork. The fork CI runs `fdroid lint`, `fdroid rewritemeta`, `checkupdates` and `fdroid build`. Make sure that all jobs pass.
5. Open a merge request to `fdroiddata`, with the "New app: Music Assistant" title.

The F-Droid reviewers can ask questions about the WebRTC library (`stream-webrtc-android`). It has a prebuilt native library. If F-Droid does not accept it, remove the remote access from the `fdroid` flavor.

## The recipe

```yaml
Categories:
  - Online Media Player
  - Audiobook
  - Podcast
License: Apache-2.0
AuthorName: Music Assistant
WebSite: https://www.music-assistant.io
SourceCode: https://github.com/music-assistant/mobile-app
IssueTracker: https://github.com/music-assistant/mobile-app/issues
Changelog: https://github.com/music-assistant/mobile-app/releases

AutoName: Music Assistant

RepoType: git
Repo: https://github.com/music-assistant/mobile-app.git

Builds:
  - versionName: 1.1.0
    versionCode: 22
    commit: <full hash of android-v1.1.0>
    subdir: androidApp
    gradle:
      - fdroid
    scanignore:
      - sendspin-kmp/build.gradle.kts

AutoUpdateMode: Version
UpdateCheckMode: Tags ^android-v
UpdateCheckData: 
  androidApp/build.gradle.kts|versionCode\s*=\s*(\d+)|version.properties|APP_VERSION_NAME\s*=\s*(.+)
CurrentVersion: 1.1.0
CurrentVersionCode: 22
```

`UpdateCheckData` is necessary because `build.gradle.kts` reads the version name from `version.properties`. The F-Droid update check cannot read a version name that Gradle calculates.

`scanignore` is necessary because the F-Droid scanner rejects the GitHub Packages URL in `sendspin-kmp/build.gradle.kts`. The URL is the publish target of the library release. The build does not download from it.

The build uses the JDK of the build server. If the build needs a newer JDK, add a `sudo` step that installs it.

## After the first submission

The F-Droid update check finds each new `android-v*` tag and adds a build entry. The entry gets the full hash of the tag. You do not do more steps for a release. Do not move or delete an `android-v*` tag after a release. If a build fails, F-Droid shows the build log on `https://monitor.f-droid.org`.
