import { useEffect } from 'react';

const SITE = 'Document checks';

/**
 * Gives the browser tab, and screen readers arriving on the page, a title of its own: "Sell a
 * car | Document checks". Puts the old title back when the page goes.
 */
export function usePageTitle(page: string) {
  useEffect(() => {
    const before = document.title;
    document.title = `${page} | ${SITE}`;
    return () => {
      document.title = before;
    };
  }, [page]);
}
