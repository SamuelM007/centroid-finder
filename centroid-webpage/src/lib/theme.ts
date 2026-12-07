/**
 * @file Remembering and applying the color theme. The colors themselves are in index.css.
 */

/** `default` is the original light look; `pool` looks like a pool table. */
export type Theme = 'default' | 'pool';

/** localStorage key. index.html reads it too, so change both together. */
const STORAGE_KEY = 'theme';

/** The theme chosen on an earlier visit, or `default` if there isn't one. */
export function loadTheme(): Theme {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'pool' ? 'pool' : 'default';
  } catch {
    // the browser blocks storage
    return 'default';
  }
}

/** Event sent on `window` when the theme changes, so canvases can redraw (see `hooks/useTheme`). */
const CHANGE_EVENT = 'themechange';

/** The theme the page is showing now. */
export const currentTheme = (): Theme => (document.documentElement.dataset.theme === 'pool' ? 'pool' : 'default');

/** Calls `listener` whenever the theme changes. Returns a function that stops it. */
export function onThemeChange(listener: () => void) {
  window.addEventListener(CHANGE_EVENT, listener);
  return () => window.removeEventListener(CHANGE_EVENT, listener);
}

/** Switches the page to a theme (by setting `data-theme` on `<html>`) and remembers it. */
export function applyTheme(theme: Theme) {
  document.documentElement.dataset.theme = theme;
  window.dispatchEvent(new Event(CHANGE_EVENT));
  try {
    localStorage.setItem(STORAGE_KEY, theme);
  } catch {
    // the browser blocks storage: the theme still works until the page is reloaded
  }
}
