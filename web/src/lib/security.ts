import { BackupMetadata } from '../types';
import { constantTimeEqual, hashPin } from './crypto';

const KEY_PIN_ENABLED = 'chatmate_web_pin_enabled';
const KEY_PIN_SALT = 'chatmate_web_pin_salt';
const KEY_PIN_HASH = 'chatmate_web_pin_hash';
const KEY_PIN_LEN = 'chatmate_web_pin_len';
const KEY_BACKUP = 'chatmate_web_backup_meta';

export interface WebSecuritySettings {
  pinEnabled: boolean;
  hasPinSet: boolean;
  pinLength: 4 | 6;
}

export function loadSecuritySettings(): WebSecuritySettings {
  const hasPinSet = Boolean(localStorage.getItem(KEY_PIN_SALT) && localStorage.getItem(KEY_PIN_HASH));
  const len = Number(localStorage.getItem(KEY_PIN_LEN)) === 6 ? 6 : 4;
  return {
    pinEnabled: localStorage.getItem(KEY_PIN_ENABLED) === '1' && hasPinSet,
    hasPinSet,
    pinLength: len,
  };
}

export async function saveWebPin(pin: string): Promise<WebSecuritySettings> {
  if (!/^\d{4}$|^\d{6}$/.test(pin)) {
    throw new Error('PIN must be 4 or 6 digits.');
  }
  const { saltB64, hashB64 } = await hashPin(pin);
  localStorage.setItem(KEY_PIN_SALT, saltB64);
  localStorage.setItem(KEY_PIN_HASH, hashB64);
  localStorage.setItem(KEY_PIN_LEN, String(pin.length));
  localStorage.setItem(KEY_PIN_ENABLED, '1');
  return loadSecuritySettings();
}

export async function verifyWebPin(pin: string): Promise<boolean> {
  const salt = localStorage.getItem(KEY_PIN_SALT);
  const expected = localStorage.getItem(KEY_PIN_HASH);
  if (!salt || !expected) return false;
  const { hashB64 } = await hashPin(pin, salt);
  return constantTimeEqual(hashB64, expected);
}

export function setWebPinEnabled(enabled: boolean): WebSecuritySettings {
  const current = loadSecuritySettings();
  localStorage.setItem(KEY_PIN_ENABLED, enabled && current.hasPinSet ? '1' : '0');
  return loadSecuritySettings();
}

export function removeWebPin(): WebSecuritySettings {
  localStorage.removeItem(KEY_PIN_SALT);
  localStorage.removeItem(KEY_PIN_HASH);
  localStorage.removeItem(KEY_PIN_LEN);
  localStorage.setItem(KEY_PIN_ENABLED, '0');
  return loadSecuritySettings();
}

export function loadBackupMeta(): BackupMetadata | null {
  const raw = localStorage.getItem(KEY_BACKUP);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as BackupMetadata;
  } catch {
    return null;
  }
}

export function saveBackupMeta(meta: BackupMetadata): void {
  localStorage.setItem(KEY_BACKUP, JSON.stringify(meta));
}
