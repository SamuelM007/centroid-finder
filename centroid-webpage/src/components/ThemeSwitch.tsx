import { useEffect, useState } from 'react';
import { applyTheme, loadTheme, type Theme } from '../lib/theme';

/** On/off switch between the default theme (off) and the pool theme (on). */
const ThemeSwitch = () => {
  const [theme, setTheme] = useState<Theme>(loadTheme);

  useEffect(() => applyTheme(theme), [theme]);

  return (
    <button
      type="button"
      role="switch"
      aria-checked={theme === 'pool'}
      className="theme-switch"
      onClick={() => setTheme(theme === 'pool' ? 'default' : 'pool')}
    >
      <span>Pool theme</span>
      <span className="theme-switch__track" aria-hidden="true">
        <span className="theme-switch__ball">8</span>
      </span>
    </button>
  );
};

export default ThemeSwitch;
