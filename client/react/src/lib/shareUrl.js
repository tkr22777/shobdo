// The address as people read it: Bengali letters as letters, not %E0%A6….
// Chat apps show a pasted link as typed, so the encoded form is unreadable there.
// Characters that would break a link (spaces, ?, #, %, …) stay encoded.
export function readableUrl(url) {
  const path = url.pathname
    .split('/')
    .map(part => {
      try {
        return decodeURIComponent(part).replace(/[\s%?#/\\]/g, encodeURIComponent);
      } catch {
        return part; // not valid encoding: leave it as it is
      }
    })
    .join('/');
  const query = [...url.searchParams]
    .map(([key, value]) => `${encodeURIComponent(key)}=${value.replace(/[\s%&#+=?]/g, encodeURIComponent)}`)
    .join('&');
  return url.origin + path + (query ? `?${query}` : '') + url.hash;
}
