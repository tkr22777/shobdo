# Mobile apps

## Android (Trusted Web Activity)

The Play app opens www.shobdo.info full screen. Config: `android-twa/twa-manifest.json` (Bubblewrap).

1. Create a Google Play Console developer account (owner).
2. Install Bubblewrap: `npm i -g @bubblewrap/cli` (needs Node, JDK 17 and the Android SDK; Bubblewrap offers to download them).
3. Build from this config:
   ```bash
   cd mobile/android-twa
   bubblewrap update --manifest ./twa-manifest.json   # generates the Android project
   bubblewrap build                                   # creates android.keystore on first run; outputs app-release-bundle.aab
   ```
   Or start fresh: `bubblewrap init --manifest https://www.shobdo.info/manifest.webmanifest` and copy the values from `twa-manifest.json`.
   Keep `android.keystore` and its passwords safe and out of git (it is the upload key).
4. In Play Console create the app, turn on Play App Signing, and upload the `.aab` to an internal test track.
5. Play Console → Test and release → App integrity → App signing: copy the **SHA-256** of the app signing key.
6. Copy `android-twa/assetlinks.template.json` to `client/react/public/.well-known/assetlinks.json` and put that fingerprint in it (add the upload key's SHA-256 too to test a locally signed build).
7. Deploy. Check `https://www.shobdo.info/.well-known/assetlinks.json` returns the JSON (nginx serves it as `application/json`).
8. Verify: https://digitalassetlinks.googleapis.com/v1/statements:list?source.web.site=https://www.shobdo.info&relation=delegate_permission/common.handle_all_urls
   If verification fails the app shows a browser URL bar.
9. For each release raise `appVersionCode` and `appVersion` in `twa-manifest.json`, then `bubblewrap update` and `bubblewrap build`.

## iOS (later)

iOS will use Capacitor with native Google sign-in and offline data (backlog #178). The owner needs an Apple Developer account.
