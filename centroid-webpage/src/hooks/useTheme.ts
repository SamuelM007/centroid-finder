import { useSyncExternalStore } from 'react';
import { currentTheme, onThemeChange } from '../lib/theme';

/** The current theme. The component re-renders when the theme switch is used. */
export const useTheme = () => useSyncExternalStore(onThemeChange, currentTheme);
