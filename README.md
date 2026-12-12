# Refrain

An offline music player for Android that plays a folder of music with
[Cadence](https://github.com/Ebonhawk3829/cadence)'s shuffle: pick an album
weighted by `tracks^(1-α)` (α = 0.775), then play that album's least-played
track. A play counts when a track starts, so skips count. Play counts live on
the phone and are separate from Cadence's.

It's built to be left alone: start it once, then drive it from the car or
headset controls (play, pause, next, previous). "Next" is always another
shuffle pick. With nothing queued, "play" from the car starts a fresh shuffle
even if the app isn't running.

## Using it

1. Choose the music folder (e.g. the Syncthing-synced `Music` folder).
2. Press Start, or press play in the car.

The app rescans on launch; Rescan picks up a sync while it's open. Albums are
directories, as in Cadence. `.flac` and `.mp3` are played; titles and
embedded art come from tags, with `cover.jpg`/`folder.jpg`/… as fallback art.

## Building

CI builds an APK on every push (Actions → build → artifact). Pushing a tag
`vX.Y.Z` publishes a GitHub release with the APK, which
[Obtainium](https://github.com/ImranR98/Obtainium) can track for updates.

Without signing secrets, CI builds a debug APK only. Android refuses to
update an app signed with a different key, so releases need one fixed key,
kept as repository secrets:

| Secret | Value |
| --- | --- |
| `REFRAIN_KEYSTORE_B64` | base64 of a PKCS#12 keystore |
| `REFRAIN_KEYSTORE_PASSWORD` | its password (also used as the key password) |
| `REFRAIN_KEY_ALIAS` | the key's alias |

Make one with any JDK's `keytool` and keep a copy somewhere safe (losing it
means uninstalling, which loses play counts):

```bash
keytool -genkeypair -storetype pkcs12 -keystore refrain.p12 -alias refrain \
  -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Refrain"
base64 -w0 refrain.p12 | gh secret set REFRAIN_KEYSTORE_B64 -R Ebonhawk3829/refrain
gh secret set REFRAIN_KEYSTORE_PASSWORD -R Ebonhawk3829/refrain
gh secret set REFRAIN_KEY_ALIAS -R Ebonhawk3829/refrain --body refrain
```

Locally: open the project in Android Studio, or run `gradle assembleDebug`
with Gradle 8.11 and JDK 17.
