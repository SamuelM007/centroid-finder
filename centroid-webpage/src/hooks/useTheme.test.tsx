import { act, renderHook } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { applyTheme } from '../lib/theme';
import { useTheme } from './useTheme';

afterEach(() => {
  localStorage.clear();
  delete document.documentElement.dataset.theme;
});

it('updates when the theme changes', () => {
  const { result } = renderHook(() => useTheme());
  expect(result.current).toBe('default');
  act(() => applyTheme('pool'));
  expect(result.current).toBe('pool');
  act(() => applyTheme('default'));
  expect(result.current).toBe('default');
});
