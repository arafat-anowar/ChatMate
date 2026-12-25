export type WaTheme = 'dark' | 'light';
export type WaWallpaperId = 'doodle' | 'solid' | 'teal' | 'midnight' | 'warm' | 'ocean' | 'custom';
export type DisappearingSec = 0 | 86400 | 604800 | 7776000;

export interface EditedEntry {
  text: string;
  editedAt: number;
}

export interface WaPrefs {
  theme: WaTheme;
  wallpaper: WaWallpaperId;
  customWallpaperUrl?: string;
  starredIds: string[];
  pinnedId: string | null;
  editedMap: Record<string, EditedEntry>;
  disappearingSec: DisappearingSec;
  readReceiptsEnabled: boolean;
}

const KEY = 'chatmate_wa_prefs_v1';

const DEFAULT_PREFS: WaPrefs = {
  theme: 'dark',
  wallpaper: 'doodle',
  starredIds: [],
  pinnedId: null,
  editedMap: {},
  disappearingSec: 0,
  readReceiptsEnabled: true,
};

export function loadWaPrefs(): WaPrefs {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return DEFAULT_PREFS;
    const p = JSON.parse(raw) as Partial<WaPrefs>;
    return {
      theme: p.theme === 'light' ? 'light' : 'dark',
      wallpaper: (p.wallpaper as WaWallpaperId) || 'doodle',
      customWallpaperUrl: typeof p.customWallpaperUrl === 'string' ? p.customWallpaperUrl : undefined,
      starredIds: Array.isArray(p.starredIds) ? p.starredIds.filter((x) => typeof x === 'string') : [],
      pinnedId: typeof p.pinnedId === 'string' ? p.pinnedId : null,
      editedMap: p.editedMap && typeof p.editedMap === 'object' ? p.editedMap : {},
      disappearingSec: ([0, 86400, 604800, 7776000].includes(Number(p.disappearingSec))
        ? Number(p.disappearingSec)
        : 0) as DisappearingSec,
      readReceiptsEnabled: p.readReceiptsEnabled !== false,
    };
  } catch {
    return DEFAULT_PREFS;
  }
}

export function saveWaPrefs(prefs: WaPrefs): void {
  try {
    localStorage.setItem(KEY, JSON.stringify(prefs));
  } catch {
    // Ignore quota errors (e.g. oversized custom wallpaper)
  }
}

export function applyWaTheme(theme: WaTheme): void {
  document.documentElement.setAttribute('data-theme', theme);
}

export function formatDisappearingLabel(sec: DisappearingSec): string {
  switch (sec) {
    case 86400:
      return '24 hours';
    case 604800:
      return '7 days';
    case 7776000:
      return '90 days';
    default:
      return 'Off';
  }
}

export const WA_WALLPAPER_PRESETS: Array<{
  id: WaWallpaperId;
  label: string;
  darkBg: string;
  lightBg: string;
}> = [
  { id: 'doodle', label: 'Doodle', darkBg: '#0b141a', lightBg: '#efeae2' },
  { id: 'solid', label: 'Classic', darkBg: '#0b141a', lightBg: '#eae6df' },
  { id: 'teal', label: 'Deep Teal', darkBg: 'linear-gradient(160deg, #062825 0%, #0b141a 100%)', lightBg: 'linear-gradient(160deg, #d7f3ea 0%, #efeae2 100%)' },
  { id: 'midnight', label: 'Midnight', darkBg: 'linear-gradient(160deg, #0f172a 0%, #090d16 100%)', lightBg: 'linear-gradient(160deg, #e2e8f0 0%, #f1f5f9 100%)' },
  { id: 'warm', label: 'Warm Sand', darkBg: 'linear-gradient(160deg, #271f1a 0%, #12100e 100%)', lightBg: 'linear-gradient(160deg, #f8e9d8 0%, #f2e4d5 100%)' },
  { id: 'ocean', label: 'Ocean', darkBg: 'linear-gradient(160deg, #082032 0%, #0b141a 100%)', lightBg: 'linear-gradient(160deg, #d8eefb 0%, #eef6fb 100%)' },
];
