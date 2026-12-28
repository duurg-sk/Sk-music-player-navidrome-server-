import React, { useState } from 'react';
import { Moon, Sun } from 'lucide-react';

type Theme = 'dark' | 'light';
const key = 'sk-player-theme';
let initial: Theme = 'dark';
try {
  if (localStorage.getItem(key) === 'light') initial = 'light';
} catch {}
document.documentElement.dataset.theme = initial;

export const ThemeToggle: React.FC = () => {
  const [theme, setTheme] = useState<Theme>(() =>
    document.documentElement.dataset.theme === 'light' ? 'light' : 'dark'
  );
  const toggle = () => {
    const next = theme === 'dark' ? 'light' : 'dark';
    document.documentElement.dataset.theme = next;
    try { localStorage.setItem(key, next); } catch {}
    setTheme(next);
  };
  return (
    <button type="button" onClick={toggle} className="theme-switch"
      aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
      title={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}>
      {theme === 'dark' ? <Sun size={18} /> : <Moon size={18} />}
    </button>
  );
};
