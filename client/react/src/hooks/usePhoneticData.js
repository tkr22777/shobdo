import { useEffect, useState } from 'react';
import { loadPhoneticData } from '../lib/phonetic/loadPhoneticData';

/** The phonetic data, fetched once the page is idle so it never delays loading. */
export function usePhoneticData() {
  const [data, setData] = useState(null);

  useEffect(() => {
    let alive = true;
    const start = () =>
      loadPhoneticData().then((d) => {
        if (alive && d) setData(d);
      });
    const hasIdle = typeof window.requestIdleCallback === 'function';
    const id = hasIdle ? window.requestIdleCallback(start, { timeout: 3000 }) : setTimeout(start, 1500);
    return () => {
      alive = false;
      if (hasIdle) window.cancelIdleCallback(id);
      else clearTimeout(id);
    };
  }, []);

  return data;
}
