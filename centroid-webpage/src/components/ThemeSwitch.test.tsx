import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import ThemeSwitch from './ThemeSwitch';

const getSwitch = () => screen.getByRole('switch', { name: 'Pool theme' });

describe('ThemeSwitch', () => {
  beforeEach(() => {
    localStorage.clear();
    delete document.documentElement.dataset.theme;
  });

  it('starts on the default theme', () => {
    render(<ThemeSwitch />);
    expect(getSwitch()).toHaveAttribute('aria-checked', 'false');
    expect(document.documentElement.dataset.theme).toBe('default');
  });

  it('switches to the pool theme and back', async () => {
    render(<ThemeSwitch />);
    await userEvent.click(getSwitch());
    expect(getSwitch()).toHaveAttribute('aria-checked', 'true');
    expect(document.documentElement.dataset.theme).toBe('pool');
    await userEvent.click(getSwitch());
    expect(document.documentElement.dataset.theme).toBe('default');
  });

  it('remembers the chosen theme on the next visit', async () => {
    const { unmount } = render(<ThemeSwitch />);
    await userEvent.click(getSwitch());
    unmount();
    delete document.documentElement.dataset.theme;

    render(<ThemeSwitch />);
    expect(getSwitch()).toHaveAttribute('aria-checked', 'true');
    expect(document.documentElement.dataset.theme).toBe('pool');
  });
});
