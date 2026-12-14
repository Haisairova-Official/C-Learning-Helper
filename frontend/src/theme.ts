import { nextTick, readonly, ref, watch } from 'vue';

export type ColorScheme = 'light' | 'dark';
type ThemePreference = ColorScheme | 'system';
type ThemeBrowser = Pick<Window, 'matchMedia'> & {
  readonly localStorage?: Pick<Storage, 'getItem' | 'setItem'>;
};
const storageKey = 'cassist.appearance';
const scheme = ref<ColorScheme>('light');
const preference = ref<ThemePreference>('system');
export const colorScheme = readonly(scheme);
export const themePreference = readonly(preference);

export function setThemePreference(mode: ThemePreference) {
  preference.value = mode;
}

export function followSystemTheme(browser: ThemeBrowser = window, root = document.documentElement) {
  let saved: string | null | undefined;
  try { saved = browser.localStorage?.getItem(storageKey); } catch { /* Private browsing may block storage. */ }
  preference.value = saved === 'light' || saved === 'dark' ? saved : 'system';

  let query: MediaQueryList | undefined;
  try { query = browser.matchMedia('(prefers-color-scheme: dark)'); } catch { /* Light is the system fallback. */ }
  const resolve = (): ColorScheme => preference.value === 'system'
    ? (query?.matches === true ? 'dark' : 'light')
    : preference.value;
  const apply = () => {
    scheme.value = resolve();
    root.classList.toggle('dark', scheme.value === 'dark');
    root.style.colorScheme = scheme.value;
  };
  const doc = root.ownerDocument;
  const canCrossfade = typeof doc?.startViewTransition === 'function';
  let motion: MediaQueryList | undefined;
  try {
    if (canCrossfade) motion = browser.matchMedia('(prefers-reduced-motion: no-preference)');
  } catch { /* Apply directly when motion preferences are unavailable. */ }
  root.classList.toggle('theme-color-fallback', !canCrossfade);
  const update = () => {
    if (scheme.value === resolve()) return;
    if (canCrossfade && doc.visibilityState === 'visible' && motion?.matches) {
      doc.startViewTransition(async () => {
        apply();
        await nextTick(); // Capture the matching Monaco palette with the new page.
      });
    } else {
      apply();
    }
  };
  apply();
  const stop = watch(preference, mode => {
    update();
    try { browser.localStorage?.setItem(storageKey, mode); } catch { /* Keep the selection for this page. */ }
  }, { flush: 'sync' });

  if (typeof query?.addEventListener === 'function') {
    query.addEventListener('change', update);
    return () => { stop(); query.removeEventListener('change', update); };
  }
  if (typeof query?.addListener === 'function') {
    query.addListener(update);
    return () => { stop(); query.removeListener(update); };
  }
  return stop;
}
