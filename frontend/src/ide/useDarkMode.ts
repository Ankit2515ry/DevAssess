import { useSyncExternalStore } from 'react';

const query = () => window.matchMedia('(prefers-color-scheme: dark)');

/** Follows the setting of the operating system, like the rest of the page. */
export function useDarkMode() {
  return useSyncExternalStore(
    (listener) => {
      const dark = query();
      dark.addEventListener('change', listener);
      return () => dark.removeEventListener('change', listener);
    },
    () => query().matches,
  );
}
