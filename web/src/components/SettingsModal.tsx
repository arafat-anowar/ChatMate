import React, { useRef, useState } from 'react';
import {
  ArrowLeft,
  Camera,
  CloudDownload,
  CloudUpload,
  Heart,
  KeyRound,
  Lock,
  LogOut,
  Mail,
  Trash2,
  User,
} from 'lucide-react';
import { BackupMetadata, MyProfile } from '../types';
import { WebSecuritySettings } from '../lib/security';
import { ProfilePhotoCropModal } from './ProfilePhotoCropModal';

interface SettingsModalProps {
  myProfile: MyProfile;
  security: WebSecuritySettings;
  backupMeta: BackupMetadata | null;
  statusMessage: string | null;
  statusError: boolean;
  onClose: () => void;
  onSavePhoto: (base64Jpeg: string) => Promise<void>;
  onRemovePhoto: () => Promise<void>;
  onUpdateName: (name: string) => Promise<void>;
  onChangeEmail: (currentPassword: string, newEmail: string) => Promise<void>;
  onChangePassword: (currentPassword: string, newPassword: string) => Promise<void>;
  onTogglePin: (enabled: boolean) => void;
  onSavePin: (pin: string) => Promise<void>;
  onRemovePin: () => void;
  onExportBackup: (passphrase: string) => Promise<void>;
  onRestoreBackup: (file: File, passphrase: string) => Promise<void>;
  onSignOut: () => void;
}

export const SettingsModal: React.FC<SettingsModalProps> = ({
  myProfile,
  security,
  backupMeta,
  statusMessage,
  statusError,
  onClose,
  onSavePhoto,
  onRemovePhoto,
  onUpdateName,
  onChangeEmail,
  onChangePassword,
  onTogglePin,
  onSavePin,
  onRemovePin,
  onExportBackup,
  onRestoreBackup,
  onSignOut,
}) => {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const restoreInputRef = useRef<HTMLInputElement>(null);
  const [cropSrc, setCropSrc] = useState<string | null>(null);

  const [nameInput, setNameInput] = useState(myProfile.displayName);
  const [showName, setShowName] = useState(false);
  const [showEmail, setShowEmail] = useState(false);
  const [emailInput, setEmailInput] = useState(myProfile.email);
  const [emailPwd, setEmailPwd] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [oldPwd, setOldPwd] = useState('');
  const [newPwd, setNewPwd] = useState('');
  const [showPin, setShowPin] = useState(false);
  const [pin1, setPin1] = useState('');
  const [pin2, setPin2] = useState('');
  const [showBackup, setShowBackup] = useState(false);
  const [backupPwd, setBackupPwd] = useState('');
  const [showRestore, setShowRestore] = useState(false);
  const [restorePwd, setRestorePwd] = useState('');
  const [restoreFile, setRestoreFile] = useState<File | null>(null);

  const cardStyle: React.CSSProperties = {
    background: 'var(--surface)',
    border: '1px solid var(--border)',
    borderRadius: '16px',
    overflow: 'hidden',
  };

  const rowStyle: React.CSSProperties = {
    display: 'flex',
    alignItems: 'center',
    gap: '14px',
    width: '100%',
    padding: '14px 16px',
    textAlign: 'left',
  };

  const divider = (
    <div style={{ height: '1px', background: 'rgba(54,54,54,0.65)', margin: '0 16px' }} />
  );

  const inputStyle: React.CSSProperties = {
    width: '100%',
    height: '44px',
    background: 'var(--bg)',
    border: '1px solid var(--border)',
    borderRadius: '10px',
    padding: '0 12px',
    fontSize: '14px',
    outline: 'none',
  };

  return (
    <div className="app-shell">
      <header
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: '8px',
          padding: '12px 14px',
          borderBottom: '1px solid var(--received)',
        }}
      >
        <button
          type="button"
          onClick={onClose}
          style={{ width: '40px', height: '40px', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
        >
          <ArrowLeft size={22} />
        </button>
        <h2 style={{ fontSize: '20px', fontWeight: 600 }}>Settings</h2>
      </header>

      {statusMessage && (
        <div
          style={{
            padding: '10px 16px',
            fontSize: '13px',
            background: statusError ? 'rgba(239,83,80,0.16)' : 'rgba(75,72,214,0.2)',
            color: statusError ? 'var(--danger)' : 'var(--text)',
          }}
        >
          {statusMessage}
        </div>
      )}

      <div
        style={{
          flex: 1,
          overflowY: 'auto',
          padding: '18px 16px 32px',
          display: 'flex',
          flexDirection: 'column',
          gap: '18px',
        }}
      >
        {/* PROFILE */}
        <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--hint)', paddingLeft: '6px' }}>
          PROFILE
        </span>
        <div style={cardStyle}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '16px', padding: '16px' }}>
            <div style={{ position: 'relative', cursor: 'pointer' }} onClick={() => fileInputRef.current?.click()}>
              <div
                style={{
                  width: '72px',
                  height: '72px',
                  borderRadius: '50%',
                  background: 'var(--accent)',
                  overflow: 'hidden',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                {myProfile.photoBase64 ? (
                  <img
                    src={`data:image/jpeg;base64,${myProfile.photoBase64}`}
                    alt="Profile"
                    style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                  />
                ) : (
                  <Heart size={28} />
                )}
              </div>
              <div
                style={{
                  position: 'absolute',
                  right: 0,
                  bottom: 0,
                  width: '26px',
                  height: '26px',
                  borderRadius: '50%',
                  background: 'var(--surface)',
                  border: '1.5px solid var(--border)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <Camera size={13} />
              </div>
            </div>
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: '16px', fontWeight: 600 }}>{myProfile.displayName || 'Your name'}</div>
              <div style={{ fontSize: '12px', color: 'var(--hint)', marginTop: '2px' }}>{myProfile.email}</div>
              <div style={{ display: 'flex', gap: '14px', marginTop: '8px', fontSize: '12px' }}>
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  style={{ color: 'var(--accent)', fontWeight: 600 }}
                >
                  Change photo
                </button>
                {myProfile.photoBase64 && (
                  <button type="button" onClick={onRemovePhoto} style={{ color: 'var(--danger)' }}>
                    Remove
                  </button>
                )}
              </div>
            </div>
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*"
              hidden
              onChange={(e) => {
                const f = e.target.files?.[0];
                e.target.value = '';
                if (!f) return;
                const reader = new FileReader();
                reader.onload = () => setCropSrc(String(reader.result));
                reader.readAsDataURL(f);
              }}
            />
          </div>

          {divider}
          <button type="button" style={rowStyle} onClick={() => setShowName((v) => !v)}>
            <User size={20} color="#4B48D6" />
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: '15px' }}>Name</div>
              <div style={{ fontSize: '12px', color: 'var(--hint)' }}>{myProfile.displayName || 'Set display name'}</div>
            </div>
          </button>
          {showName && (
            <div style={{ padding: '0 16px 14px', display: 'flex', gap: '8px' }}>
              <input
                style={inputStyle}
                value={nameInput}
                onChange={(e) => setNameInput(e.target.value)}
                placeholder="Display name"
              />
              <button
                type="button"
                onClick={async () => {
                  await onUpdateName(nameInput);
                  setShowName(false);
                }}
                style={{
                  padding: '0 16px',
                  borderRadius: '10px',
                  background: 'var(--accent)',
                  fontWeight: 600,
                }}
              >
                Save
              </button>
            </div>
          )}

          {divider}
          <button type="button" style={rowStyle} onClick={() => setShowEmail((v) => !v)}>
            <Mail size={20} color="#4B48D6" />
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: '15px' }}>Email</div>
              <div style={{ fontSize: '12px', color: 'var(--hint)' }}>{myProfile.email}</div>
            </div>
          </button>
          {showEmail && (
            <div style={{ padding: '0 16px 14px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <input
                style={inputStyle}
                type="email"
                value={emailInput}
                onChange={(e) => setEmailInput(e.target.value)}
                placeholder="New email"
              />
              <input
                style={inputStyle}
                type="password"
                value={emailPwd}
                onChange={(e) => setEmailPwd(e.target.value)}
                placeholder="Current password"
              />
              <button
                type="button"
                onClick={async () => {
                  await onChangeEmail(emailPwd, emailInput);
                  setEmailPwd('');
                  setShowEmail(false);
                }}
                style={{ height: '42px', borderRadius: '10px', background: 'var(--accent)', fontWeight: 600 }}
              >
                Send verification email
              </button>
            </div>
          )}

          {divider}
          <button type="button" style={rowStyle} onClick={() => setShowPassword((v) => !v)}>
            <KeyRound size={20} color="#4B48D6" />
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: '15px' }}>Password</div>
              <div style={{ fontSize: '12px', color: 'var(--hint)' }}>Change your account password</div>
            </div>
          </button>
          {showPassword && (
            <div style={{ padding: '0 16px 14px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <input
                style={inputStyle}
                type="password"
                value={oldPwd}
                onChange={(e) => setOldPwd(e.target.value)}
                placeholder="Current password"
              />
              <input
                style={inputStyle}
                type="password"
                value={newPwd}
                onChange={(e) => setNewPwd(e.target.value)}
                placeholder="New password (min 6 chars)"
              />
              <button
                type="button"
                onClick={async () => {
                  await onChangePassword(oldPwd, newPwd);
                  setOldPwd('');
                  setNewPwd('');
                  setShowPassword(false);
                }}
                style={{ height: '42px', borderRadius: '10px', background: 'var(--accent)', fontWeight: 600 }}
              >
                Update password
              </button>
            </div>
          )}
        </div>

        {/* SECURITY */}
        <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--hint)', paddingLeft: '6px' }}>
          SECURITY
        </span>
        <div style={cardStyle}>
          <div style={rowStyle}>
            <Lock size={20} color="#4B48D6" />
            <div style={{ flex: 1 }}>
              <div style={{ fontSize: '15px' }}>App PIN lock</div>
              <div style={{ fontSize: '12px', color: 'var(--hint)' }}>
                {security.pinEnabled
                  ? `${security.pinLength}-digit PIN with randomized keypad`
                  : 'Lock web app with a custom shuffled PIN'}
              </div>
            </div>
            <input
              type="checkbox"
              checked={security.pinEnabled}
              onChange={(e) => {
                if (e.target.checked && !security.hasPinSet) {
                  setShowPin(true);
                } else {
                  onTogglePin(e.target.checked);
                }
              }}
              style={{ width: '20px', height: '20px', accentColor: 'var(--accent)', cursor: 'pointer' }}
            />
          </div>
          {showPin && (
            <div style={{ padding: '0 16px 14px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <input
                style={inputStyle}
                type="password"
                inputMode="numeric"
                maxLength={6}
                value={pin1}
                onChange={(e) => setPin1(e.target.value.replace(/\D/g, ''))}
                placeholder="Enter 4 or 6 digit PIN"
              />
              <input
                style={inputStyle}
                type="password"
                inputMode="numeric"
                maxLength={6}
                value={pin2}
                onChange={(e) => setPin2(e.target.value.replace(/\D/g, ''))}
                placeholder="Confirm PIN"
              />
              <button
                type="button"
                onClick={async () => {
                  if (pin1 === pin2 && (pin1.length === 4 || pin1.length === 6)) {
                    await onSavePin(pin1);
                    setPin1('');
                    setPin2('');
                    setShowPin(false);
                  }
                }}
                style={{ height: '42px', borderRadius: '10px', background: 'var(--accent)', fontWeight: 600 }}
              >
                Save PIN
              </button>
            </div>
          )}
          {security.hasPinSet && (
            <>
              {divider}
              <button type="button" style={rowStyle} onClick={() => setShowPin((v) => !v)}>
                <KeyRound size={20} color="#4B48D6" />
                <div style={{ flex: 1 }}>
                  <div style={{ fontSize: '15px' }}>Change PIN</div>
                  <div style={{ fontSize: '12px', color: 'var(--hint)' }}>
                    Keypad digits shuffle randomly on every lock
                  </div>
                </div>
              </button>
              {divider}
              <button type="button" style={rowStyle} onClick={onRemovePin}>
                <Trash2 size={20} color="#EF5350" />
                <div style={{ flex: 1, color: 'var(--danger)', fontSize: '15px' }}>Remove PIN</div>
              </button>
            </>
          )}
        </div>

        {/* ENCRYPTED BACKUP */}
        <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--hint)', paddingLeft: '6px' }}>
          ENCRYPTED BACKUP (.cmbak — COMPATIBLE WITH ANDROID)
        </span>
        <div style={{ ...cardStyle, padding: '16px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
          <div style={{ fontSize: '13px', color: 'var(--text)' }}>
            {backupMeta
              ? `Last backup: ${new Date(backupMeta.lastBackupAt).toLocaleString()} · ${backupMeta.lastBackupMessageCount} msgs`
              : 'No web backup created yet'}
          </div>
          <div style={{ fontSize: '12px', color: 'var(--hint)' }}>
            AES-256-GCM encrypted in your browser with PBKDF2-SHA256. Restore backups straight from Google Drive created on Android or Web.
          </div>
          <div style={{ display: 'flex', gap: '10px' }}>
            <button
              type="button"
              onClick={() => {
                setShowBackup((v) => !v);
                setShowRestore(false);
              }}
              style={{
                flex: 1,
                height: '42px',
                borderRadius: '10px',
                background: 'var(--accent)',
                fontWeight: 600,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                gap: '6px',
              }}
            >
              <CloudUpload size={16} /> Back up
            </button>
            <button
              type="button"
              onClick={() => {
                setShowRestore((v) => !v);
                setShowBackup(false);
              }}
              style={{
                flex: 1,
                height: '42px',
                borderRadius: '10px',
                background: 'var(--received)',
                fontWeight: 600,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                gap: '6px',
              }}
            >
              <CloudDownload size={16} /> Restore
            </button>
          </div>
          {showBackup && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <input
                style={inputStyle}
                type="password"
                value={backupPwd}
                onChange={(e) => setBackupPwd(e.target.value)}
                placeholder="Backup password (min 6 chars)"
              />
              <button
                type="button"
                onClick={async () => {
                  await onExportBackup(backupPwd);
                  setBackupPwd('');
                  setShowBackup(false);
                }}
                style={{ height: '42px', borderRadius: '10px', background: 'var(--accent)', fontWeight: 600 }}
              >
                Download encrypted .cmbak
              </button>
            </div>
          )}
          {showRestore && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
              <input
                ref={restoreInputRef}
                type="file"
                accept=".cmbak,application/octet-stream"
                onChange={(e) => setRestoreFile(e.target.files?.[0] ?? null)}
                style={{ fontSize: '12px', color: 'var(--hint)' }}
              />
              <input
                style={inputStyle}
                type="password"
                value={restorePwd}
                onChange={(e) => setRestorePwd(e.target.value)}
                placeholder="Backup password"
              />
              <button
                type="button"
                disabled={!restoreFile}
                onClick={async () => {
                  if (!restoreFile) return;
                  await onRestoreBackup(restoreFile, restorePwd);
                  setRestorePwd('');
                  setRestoreFile(null);
                  setShowRestore(false);
                }}
                style={{ height: '42px', borderRadius: '10px', background: 'var(--accent)', fontWeight: 600 }}
              >
                Decrypt &amp; restore
              </button>
            </div>
          )}
        </div>

        {/* ACCOUNT */}
        <span style={{ fontSize: '11px', fontWeight: 600, color: 'var(--hint)', paddingLeft: '6px' }}>
          ACCOUNT
        </span>
        <div style={cardStyle}>
          <button type="button" style={rowStyle} onClick={onSignOut}>
            <LogOut size={20} color="#EF5350" />
            <div style={{ flex: 1, color: 'var(--danger)', fontSize: '15px' }}>Sign out</div>
          </button>
        </div>
      </div>

      {cropSrc && (
        <ProfilePhotoCropModal
          imageSrc={cropSrc}
          onCancel={() => setCropSrc(null)}
          onConfirm={async (b64) => {
            setCropSrc(null);
            await onSavePhoto(b64);
          }}
        />
      )}
    </div>
  );
};
