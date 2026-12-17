// Google sign-in in the native app, through @capgo/capacitor-social-login. Imported dynamically,
// so the website bundle does not carry the plugin. The website uses googleIdentity.js (GIS).
import { nativePlatform } from './platform';

const webClientId = import.meta.env.VITE_GOOGLE_CLIENT_ID;
const iosClientId = import.meta.env.VITE_GOOGLE_IOS_CLIENT_ID;

const isSet = (id) => Boolean(id) && id !== 'YOUR_GOOGLE_CLIENT_ID';

// Android needs the web (server) client id; iOS also needs its own client id.
export function hasNativeGoogleConfig() {
  return isSet(webClientId) && (nativePlatform() !== 'ios' || isSet(iosClientId));
}

let ready = null;

function plugin() {
  if (!ready) {
    ready = import('@capgo/capacitor-social-login')
      .then(async ({ SocialLogin }) => {
        await SocialLogin.initialize({
          google: { webClientId, iOSClientId: iosClientId, iOSServerClientId: webClientId, mode: 'online' },
        });
        return SocialLogin;
      })
      .catch((err) => { ready = null; throw err; });
  }
  return ready;
}

// Google's ID token for the chosen account, or null when the user closed the dialog.
export async function nativeGoogleIdToken() {
  const SocialLogin = await plugin();
  try {
    const res = await SocialLogin.login({ provider: 'google', options: {} });
    return res?.result?.idToken || null;
  } catch (err) {
    if (/cancel/i.test(String(err?.message || err))) return null;
    throw err;
  }
}

// Forget the Google account too, so the next sign-in asks which one.
export async function nativeGoogleSignOut() {
  try {
    const SocialLogin = await plugin();
    await SocialLogin.logout({ provider: 'google' });
  } catch {
    // signed out of Shobdo already; nothing to show
  }
}
