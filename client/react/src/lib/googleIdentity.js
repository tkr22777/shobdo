// The one place that talks to Google Identity Services (the script tag is in index.html).
// google.accounts.id.initialize() must run once per page, however many sign-in buttons are shown.

const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID;

export const hasGoogleClientId = Boolean(clientId) && clientId !== 'YOUR_GOOGLE_CLIENT_ID';

let initialized = false;
let credentialHandler = null;
let shownControls = 0;

// Who receives the ID token after the user picked an account. AuthContext sets this once.
export function setCredentialHandler(handler) {
  credentialHandler = handler;
}

// Returns google.accounts.id once the GSI script has loaded, else null.
export function getGoogleId() {
  const id = window.google?.accounts?.id;
  if (!id) return null;
  if (!initialized) {
    id.initialize({
      client_id: clientId,
      callback: (response) => credentialHandler?.(response),
      auto_select: true,
      // Chrome shows its own in-page account dialog instead of a popup window.
      // Browsers without FedCM ignore this and keep Google's popup.
      use_fedcm_for_button: true,
    });
    initialized = true;
  }
  return id;
}

// Sign-in controls report themselves here, so a failed sign-in can be shown somewhere else
// when none of them is on the page any more.
export function signInControlShown() {
  shownControls += 1;
  return () => { shownControls -= 1; };
}

export function isSignInControlShown() {
  return shownControls > 0;
}
