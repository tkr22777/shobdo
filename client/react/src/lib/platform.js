// Web vs. the Capacitor native app. No Capacitor import: the native shell sets window.Capacitor.
export function isNativeApp() {
  return typeof window !== 'undefined' && window.Capacitor?.isNativePlatform?.() === true;
}

// 'ios' or 'android' in the app, 'web' otherwise.
export function nativePlatform() {
  return isNativeApp() ? window.Capacitor.getPlatform?.() || 'web' : 'web';
}

// Where /api/... calls go: relative on the website, the live server in the app.
export function apiBase() {
  return isNativeApp() ? (import.meta.env.VITE_API_BASE || 'https://www.shobdo.info') : '';
}
