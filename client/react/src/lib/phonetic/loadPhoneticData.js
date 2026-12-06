// Loads the phonetic data (a separate, cached file) once. Null when it fails;
// the search box then works as it did before.

import { fromDataFile } from './dataFormat.js';

let pending = null;

export function loadPhoneticData() {
  if (!pending) {
    pending = import('./data/phoneticData.json')
      .then((m) => fromDataFile(m.default))
      .catch(() => {
        pending = null; // a later call may try again
        return null;
      });
  }
  return pending;
}
