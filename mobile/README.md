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

## iOS with Capacitor

The same React build runs in a Capacitor shell (`client/react`: `capacitor.config.json`, `ios/`, `android/`, Capacitor 9, iOS via Swift Package Manager). The app calls https://www.shobdo.info and signs in with native Google sign-in (`@capgo/capacitor-social-login`). `android/` uses the same package id, so it can replace the TWA later. Needs a Mac with Xcode, Node 24+ and an Apple Developer account.

1. Google Cloud Console → APIs & Services → Credentials (same project as the web client):
   - Create credentials → OAuth client ID → **iOS**: Bundle ID `info.shobdo.app` (App Store ID and Team ID optional). Copy the **client ID** and the **iOS URL scheme** (`com.googleusercontent.apps.…`).
   - Create credentials → OAuth client ID → **Android**: Package name `info.shobdo.app`, SHA-1 of the signing key (Play Console → App integrity → App signing; add another Android client for the upload/debug key: `cd client/react/android && ./gradlew signingReport`). Only needed when the Capacitor Android app ships.
   - OAuth consent screen: while in Testing, add test users.
2. Render (backend service) → Environment: set `SHOBDO_GOOGLE_IOS_CLIENT_ID` (and `SHOBDO_GOOGLE_ANDROID_CLIENT_ID`), then redeploy. Locally put the same lines in `deploy/local.env`.
3. Build the web part (on the Mac, from `client/react`):
   ```bash
   make -C ../.. generate-react-env   # writes .env.local: VITE_GOOGLE_CLIENT_ID (web/server id) and VITE_GOOGLE_IOS_CLIENT_ID
   npm ci && npm run build && npx cap sync
   ```
   Run `npm run build && npx cap sync` again after every web change.
4. `npx cap open ios` (opens Xcode). Target **App**:
   - Signing & Capabilities: tick Automatically manage signing, choose your Team.
   - Info → URL Types → +: URL Schemes = the iOS URL scheme from step 1 (Google sign-in returns through it; this edits `Info.plist`, and the scheme is not secret).
   - General: Version and Build.
5. Connect an iPhone, pick it as the run destination, press Run. Check: search, a word page, sign in, a like, sign out.
6. App Store Connect → Apps → + New App: bundle id `info.shobdo.app`, name শব্দ. In Xcode: destination Any iOS Device → Product → Archive → Distribute App → App Store Connect → Upload. Test in TestFlight, then submit. (App Review guideline 4.8 may ask for Sign in with Apple next to Google; the backend does not support it yet.)

Android with Capacitor (later, instead of the TWA): `npx cap open android`, build a signed `.aab` with the existing Play upload key, and keep `info.shobdo.app`.
