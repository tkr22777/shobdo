// What to tell the user when the server cannot be reached or answers with something that is
// not ours (for example the proxy's HTML error page while the backend restarts).
export function serverDownMessage() {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) {
    return 'ইন্টারনেট সংযোগ নেই বলে মনে হচ্ছে। সংযোগ দেখে আবার চেষ্টা করুন।';
  }
  return 'সার্ভার এই মুহূর্তে সাড়া দিচ্ছে না। এক-দুই মিনিট পর আবার চেষ্টা করুন।';
}
