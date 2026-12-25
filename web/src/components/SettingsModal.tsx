import React, { useEffect, useRef, useState } from 'react';
import {
  Activity,
  ArrowLeft,
  Camera,
  ChevronRight,
  CloudDownload,
  CloudUpload,
  Heart,
  KeyRound,
  Lock,
  LogOut,
  Mail,
  RefreshCw,
  ShieldCheck,
  Trash2,
  User,
} from 'lucide-react';
import { BackupMetadata, MyProfile, SyncDiagnostics } from '../types';
import { ParsedInstagramBundle } from '../lib/instagramImport';
import { WebSecuritySettings } from '../lib/security';
import { ProfilePhotoCropModal } from './ProfilePhotoCropModal';

interface SettingsModalProps {
  myProfile: MyProfile;
  security: WebSecuritySettings;
  backupMeta: BackupMetadata | null;
  statusMessage: string | null;
  statusError: boolean;
  syncDiagnostics: SyncDiagnostics | null;
  checkingDiagnostics: boolean;
  onRunDiagnostics: () => Promise<void>;
  onCleanOldDevices: () => Promise<void>;
  historySyncEnabled: boolean;
  r2Configured: boolean;
  onEnableHistorySync: (passphrase: string) => Promise<void>;
  onDisableHistorySync: () => void;
  onUploadLocalToHistory: (onProgress: (done: number, total: number) => void) => Promise<void>;
  onArchiveToR2: (onLabel: (label: string) => void) => Promise<void>;
  onRestoreFromR2: (onLabel: (label: string) => void) => Promise<void>;
  onParseInstagramFiles: (files: FileList | File[]) => Promise<ParsedInstagramBundle>;
  onImportInstagramBundle: (
    bundle: ParsedInstagramBundle,
    myIgName: string,
    onProgress: (done: number, total: number, label?: string) => void
  ) => Promise<void>;
  onWipeLocalChats: () => Promise<void>;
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

type SettingsTab = 'all' | 'status' | 'profile' | 'security' | 'backup';

export const SettingsModal: React.FC<SettingsModalProps> = ({
  myProfile,
  security,
  backupMeta,
  statusMessage,
  statusError,
  syncDiagnostics,
  checkingDiagnostics,
  onRunDiagnostics,
  onCleanOldDevices,
  historySyncEnabled,
  r2Configured,
  onEnableHistorySync,
  onDisableHistorySync,
  onUploadLocalToHistory,
  onArchiveToR2,
  onRestoreFromR2,
  onParseInstagramFiles,
  onImportInstagramBundle,
  onWipeLocalChats,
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
  const [tab, setTab] = useState<SettingsTab>('all');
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
  const [syncPassInput, setSyncPassInput] = useState('');
  const [syncBusy, setSyncBusy] = useState(false);
  const [syncProgress, setSyncProgress] = useState<string | null>(null);
  const [igBundle, setIgBundle] = useState<ParsedInstagramBundle | null>(null);
  const [igMyName, setIgMyName] = useState('');
  const [igError, setIgError] = useState<string | null>(null);
  const igFolderRef = useRef<HTMLInputElement>(null);
  const igFilesRef = useRef<HTMLInputElement>(null);

  const cardStyle: React.CSSProperties = {
    background: 'var(--surface)',
    border: '1px solid var(--border-subtle)',
    borderRadius: '18px',
    overflow: 'hidden',
    flexShrink: 0,
  };

  const divider = (
    <div style={{ height: '1px', background: 'var(--border-subtle)', margin: '0 16px' }} />
  );

  const sectionLabel = (text: string) => (
    <span
      style={{
        fontSize: '11px',
        fontWeight: 600,
        letterSpacing: '0.06em',
        color: 'var(--hint)',
        paddingLeft: '8px',
        flexShrink: 0,
      }}
    >
      {text}
    </span>
  );

  const tabs: Array<{ id: SettingsTab; label: string }> = [
    { id: 'all', label: 'All' },
    { id: 'profile', label: 'Profile' },
    { id: 'backup', label: 'Sync' },
  ];

  const showProfileSection = tab === 'all' || tab === 'profile';
  const showBackupSection = tab === 'all' || tab === 'backup';

  return (
    <div className="workspace-root" style={{ justifyContent: 'center' }}>
      <div className="settings-shell">
        <header
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '8px',
            padding: '12px 14px',
            background: 'var(--surface-glass)',
            backdropFilter: 'blur(18px)',
            borderBottom: '1px solid var(--border-subtle)',
            flexShrink: 0,
          }}
        >
          <button type="button" className="icon-btn" onClick={onClose} aria-label="Back">
            <ArrowLeft size={21} />
          </button>
          <h2 style={{ fontSize: '19px', fontWeight: 600, letterSpacing: '-0.3px', flex: 1 }}>
            Settings
          </h2>
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: '5px',
              padding: '5px 10px',
              borderRadius: '999px',
              background: 'rgba(61,220,132,0.1)',
              color: 'var(--online)',
              fontSize: '11.5px',
              fontWeight: 500,
            }}
          >
            <ShieldCheck size={13} /> Encrypted
          </div>
        </header>

        {/* Pill Filter Tabs */}
        <div
          style={{
            display: 'flex',
            gap: '6px',
            padding: '12px 16px 8px',
            overflowX: 'auto',
            flexShrink: 0,
          }}
        >
          {tabs.map((t) => {
            const active = tab === t.id;
            return (
              <button
                key={t.id}
                type="button"
                onClick={() => setTab(t.id)}
                style={{
                  padding: '7px 14px',
                  borderRadius: '999px',
                  fontSize: '13px',
                  fontWeight: active ? 600 : 500,
                  whiteSpace: 'nowrap',
                  flexShrink: 0,
                  background: active ? 'var(--accent)' : 'var(--surface)',
                  border: `1px solid ${active ? 'var(--accent-bright)' : 'var(--border-subtle)'}`,
                  color: active ? '#FFFFFF' : 'var(--text-secondary)',
                }}
              >
                {t.label}
              </button>
            );
          })}
        </div>

        {statusMessage && (
          <div
            style={{
              margin: '10px 16px 0',
              padding: '10px 14px',
              borderRadius: '12px',
              fontSize: '13px',
              flexShrink: 0,
              background: statusError ? 'var(--danger-bg)' : 'rgba(82,79,226,0.2)',
              border: `1px solid ${statusError ? 'rgba(255,92,92,0.3)' : 'rgba(112,107,245,0.35)'}`,
              color: statusError ? 'var(--danger)' : 'var(--text)',
            }}
          >
            {statusMessage}
          </div>
        )}

        <div
          style={{
            flex: 1,
            minHeight: 0,
            overflowY: 'auto',
            padding: '16px 16px 48px',
            display: 'flex',
            flexDirection: 'column',
            gap: '14px',
          }}
        >
          {showProfileSection && (
            <>
              {sectionLabel('PROFILE')}
              <div style={cardStyle}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '16px', padding: '18px 16px' }}>
                  <div
                    style={{ position: 'relative', cursor: 'pointer' }}
                    onClick={() => fileInputRef.current?.click()}
                  >
                    <div
                      style={{
                        width: '74px',
                        height: '74px',
                        borderRadius: '50%',
                        background: 'var(--accent-gradient)',
                        overflow: 'hidden',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        boxShadow: '0 8px 24px rgba(75,72,214,0.35)',
                      }}
                    >
                      {myProfile.photoBase64 ? (
                        <img
                          src={`data:image/jpeg;base64,${myProfile.photoBase64}`}
                          alt="Profile"
                          style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                        />
                      ) : (
                        <Heart size={28} color="#FFFFFF" />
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
                    <div style={{ fontSize: '17px', fontWeight: 600 }}>
                      {myProfile.displayName || 'Your name'}
                    </div>
                    <div style={{ fontSize: '12.5px', color: 'var(--hint)', marginTop: '2px' }}>
                      {myProfile.email}
                    </div>
                    <div style={{ display: 'flex', gap: '14px', marginTop: '10px', fontSize: '12.5px' }}>
                      <button
                        type="button"
                        onClick={() => fileInputRef.current?.click()}
                        style={{ color: 'var(--accent-bright)', fontWeight: 600 }}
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
                <button type="button" className="settings-row" onClick={() => setShowName((v) => !v)}>
                  <User size={19} color="#706bf5" />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontSize: '14.5px', fontWeight: 500 }}>Name</div>
                    <div style={{ fontSize: '12px', color: 'var(--hint)' }}>
                      {myProfile.displayName || 'Set display name'}
                    </div>
                  </div>
                  <ChevronRight size={17} color="#8f8f9b" />
                </button>
                {showName && (
                  <div style={{ padding: '0 16px 14px', display: 'flex', gap: '8px' }}>
                    <input
                      className="field-input"
                      style={{ height: '42px' }}
                      value={nameInput}
                      onChange={(e) => setNameInput(e.target.value)}
                      placeholder="Display name"
                    />
                    <button
                      type="button"
                      className="btn-primary"
                      style={{ height: '42px' }}
                      onClick={async () => {
                        await onUpdateName(nameInput);
                        setShowName(false);
                      }}
                    >
                      Save
                    </button>
                  </div>
                )}

                {divider}
                <button type="button" className="settings-row" onClick={() => setShowEmail((v) => !v)}>
                  <Mail size={19} color="#706bf5" />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontSize: '14.5px', fontWeight: 500 }}>Email</div>
                    <div style={{ fontSize: '12px', color: 'var(--hint)' }}>{myProfile.email}</div>
                  </div>
                  <ChevronRight size={17} color="#8f8f9b" />
                </button>
                {showEmail && (
                  <div style={{ padding: '0 16px 14px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
                    <input
                      className="field-input"
                      style={{ height: '42px' }}
                      type="email"
                      value={emailInput}
                      onChange={(e) => setEmailInput(e.target.value)}
                      placeholder="New email"
                    />
                    <input
                      className="field-input"
                      style={{ height: '42px' }}
                      type="password"
                      value={emailPwd}
                      onChange={(e) => setEmailPwd(e.target.value)}
                      placeholder="Current password"
                    />
                    <button
                      type="button"
                      className="btn-primary"
                      style={{ height: '42px' }}
                      onClick={async () => {
                        await onChangeEmail(emailPwd, emailInput);
                        setEmailPwd('');
                        setShowEmail(false);
                      }}
                    >
                      Send verification email
                    </button>
                  </div>
                )}

                {divider}
                <button type="button" className="settings-row" onClick={() => setShowPassword((v) => !v)}>
                  <KeyRound size={19} color="#706bf5" />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontSize: '14.5px', fontWeight: 500 }}>Password</div>
                    <div style={{ fontSize: '12px', color: 'var(--hint)' }}>Change your account password</div>
                  </div>
                  <ChevronRight size={17} color="#8f8f9b" />
                </button>
                {showPassword && (
                  <div style={{ padding: '0 16px 14px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
                    <input
                      className="field-input"
                      style={{ height: '42px' }}
                      type="password"
                      value={oldPwd}
                      onChange={(e) => setOldPwd(e.target.value)}
                      placeholder="Current password"
                    />
                    <input
                      className="field-input"
                      style={{ height: '42px' }}
                      type="password"
                      value={newPwd}
                      onChange={(e) => setNewPwd(e.target.value)}
                      placeholder="New password (min 6 chars)"
                    />
                    <button
                      type="button"
                      className="btn-primary"
                      style={{ height: '42px' }}
                      onClick={async () => {
                        await onChangePassword(oldPwd, newPwd);
                        setOldPwd('');
                        setNewPwd('');
                        setShowPassword(false);
                      }}
                    >
                      Update password
                    </button>
                  </div>
                )}
              </div>
            </>
          )}

          {showBackupSection && (
            <>
              {sectionLabel('IMPORT INSTAGRAM BACKUP FOLDER')}
              <div style={{ ...cardStyle, padding: '16px', display: 'flex', flexDirection: 'column', gap: '10px' }}>
                <div style={{ fontSize: '12px', lineHeight: '17px', color: 'var(--hint)' }}>
                  Select your Instagram export chat folder (contains <code>message_1.json</code>, etc.). Bangla text &amp; emojis are auto-decoded and stored locally in this browser (zero cloud history).
                </div>
                <input
                  ref={igFolderRef}
                  type="file"
                  multiple
                  {...({ webkitdirectory: '', directory: '' } as Record<string, string>)}
                  style={{ display: 'none' }}
                  onChange={async (e) => {
                    if (!e.target.files?.length) return;
                    setIgError(null);
                    try {
                      const b = await onParseInstagramFiles(e.target.files);
                      setIgBundle(b);
                      setIgMyName(b.participants[0] || '');
                    } catch (err) {
                      setIgError(err instanceof Error ? err.message : 'Could not read folder.');
                    }
                    e.target.value = '';
                  }}
                />
                <input
                  ref={igFilesRef}
                  type="file"
                  multiple
                  accept=".json,application/json"
                  style={{ display: 'none' }}
                  onChange={async (e) => {
                    if (!e.target.files?.length) return;
                    setIgError(null);
                    try {
                      const b = await onParseInstagramFiles(e.target.files);
                      setIgBundle(b);
                      setIgMyName(b.participants[0] || '');
                    } catch (err) {
                      setIgError(err instanceof Error ? err.message : 'Could not read files.');
                    }
                    e.target.value = '';
                  }}
                />
                <div style={{ display: 'flex', gap: '8px' }}>
                  <button
                    type="button"
                    className="btn-secondary"
                    style={{ flex: 1, height: '40px' }}
                    onClick={() => igFolderRef.current?.click()}
                  >
                    Select folder
                  </button>
                  <button
                    type="button"
                    className="btn-secondary"
                    style={{ flex: 1, height: '40px' }}
                    onClick={() => igFilesRef.current?.click()}
                  >
                    Select JSON files
                  </button>
                </div>
                {igError && (
                  <div style={{ fontSize: '12px', color: 'var(--danger)' }}>{igError}</div>
                )}
                {igBundle && (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '8px', paddingTop: '4px' }}>
                    <div style={{ fontSize: '12.5px', color: 'var(--text)' }}>
                      Found <strong>{igBundle.rawMessages.length}</strong> messages. Which participant is <strong>you</strong>?
                    </div>
                    <select
                      className="field-input"
                      style={{ height: '40px' }}
                      value={igMyName}
                      onChange={(e) => setIgMyName(e.target.value)}
                    >
                      {igBundle.participants.map((p) => (
                        <option key={p} value={p} style={{ background: '#121216', color: '#fff' }}>
                          {p}
                        </option>
                      ))}
                    </select>
                    <button
                      type="button"
                      className="btn-primary"
                      style={{ height: '40px' }}
                      disabled={syncBusy}
                      onClick={async () => {
                        setSyncBusy(true);
                        setSyncProgress('Importing…');
                        try {
                          await onImportInstagramBundle(igBundle, igMyName, (done, total, label) =>
                            setSyncProgress(label || `Uploading ${done} / ${total}…`)
                          );
                          setIgBundle(null);
                        } finally {
                          setSyncBusy(false);
                          setSyncProgress(null);
                        }
                      }}
                    >
                      {syncProgress || (historySyncEnabled ? 'Import & Sync to Firestore' : 'Import locally')}
                    </button>
                  </div>
                )}
              </div>
            </>
          )}

          {tab === 'all' && (
            <>
              {sectionLabel('ACCOUNT')}
              <div style={cardStyle}>
                <button type="button" className="settings-row" onClick={onSignOut}>
                  <LogOut size={19} color="#ff5c5c" />
                  <div style={{ flex: 1, color: 'var(--danger)', fontSize: '14.5px', fontWeight: 500 }}>
                    Sign out
                  </div>
                </button>
                {divider}
                <button
                  type="button"
                  className="settings-row"
                  onClick={() => {
                    if (window.confirm('Wipe local browser chat cache? Messages on your phone stay safe.')) {
                      void onWipeLocalChats();
                    }
                  }}
                >
                  <Trash2 size={18} color="#8f8f9b" />
                  <div style={{ flex: 1, color: 'var(--hint)', fontSize: '13.5px' }}>
                    Wipe local browser chat cache
                  </div>
                </button>
              </div>
            </>
          )}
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
