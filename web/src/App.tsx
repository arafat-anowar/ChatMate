import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  EmailAuthProvider,
  onAuthStateChanged,
  reauthenticateWithCredential,
  signInWithEmailAndPassword,
  signOut as firebaseSignOut,
  updatePassword,
  verifyBeforeUpdateEmail,
} from 'firebase/auth';
import { doc, getDoc, onSnapshot, setDoc } from 'firebase/firestore';
import { auth, db } from './lib/firebase';
import { isAllowedUser, isUidAllowlistConfigured, myFallbackNameFor, partnerNameFor, partnerUidFor } from './config';
import { getAllMessages, markMessageDeleted, putMessage, putMessages } from './lib/db';
import { decryptBackupFile, exportEncryptedBackupBlob } from './lib/crypto';
import {
  loadBackupMeta,
  loadSecuritySettings,
  removeWebPin,
  saveBackupMeta,
  saveWebPin,
  setWebPinEnabled,
  verifyWebPin,
  WebSecuritySettings,
} from './lib/security';
import { BackupMetadata, MyProfile, PartnerPresence, StoredMessage } from './types';
import { LoginScreen } from './components/LoginScreen';
import { LockScreen } from './components/LockScreen';
import { ChatView } from './components/ChatView';
import { SettingsModal } from './components/SettingsModal';

export const App: React.FC = () => {
  const [uid, setUid] = useState<string | null>(null);
  const [authReady, setAuthReady] = useState(!auth);
  const [loginError, setLoginError] = useState<string | null>(null);
  const [loginLoading, setLoginLoading] = useState(false);

  const [security, setSecurity] = useState<WebSecuritySettings>(() => loadSecuritySettings());
  const [isLocked, setIsLocked] = useState(() => loadSecuritySettings().pinEnabled);
  const [lockEpoch, setLockEpoch] = useState(0);

  const [settingsOpen, setSettingsOpen] = useState(false);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const [statusError, setStatusError] = useState(false);

  const [myProfile, setMyProfile] = useState<MyProfile>({ uid: '', email: '', displayName: '' });
  const [partnerPresence, setPartnerPresence] = useState<PartnerPresence>({
    online: false,
    lastSeen: 0,
    typing: false,
    typingAt: 0,
  });
  const [isOnline, setIsOnline] = useState(navigator.onLine);
  const [messages, setMessages] = useState<StoredMessage[]>([]);
  const [backupMeta, setBackupMeta] = useState<BackupMetadata | null>(() => loadBackupMeta());

  const typingActiveRef = useRef(false);
  const lastTypingSentRef = useRef(0);
  const typingIdleTimerRef = useRef<number | null>(null);
  const partnerTypingClearTimerRef = useRef<number | null>(null);

  const setPresence = useCallback(async (currentUid: string, online: boolean, typing: boolean) => {
    if (!db) return;
    const now = Date.now();
    try {
      await setDoc(
        doc(db, 'users', currentUid),
        {
          online,
          typing,
          typingAt: typing ? now : 0,
          lastSeen: now,
          updatedAt: now,
        },
        { merge: true }
      );
    } catch {
      // Ignore transient offline errors
    }
  }, []);

  // Online/offline watcher
  useEffect(() => {
    const onUp = () => setIsOnline(true);
    const onDown = () => setIsOnline(false);
    window.addEventListener('online', onUp);
    window.addEventListener('offline', onDown);
    return () => {
      window.removeEventListener('online', onUp);
      window.removeEventListener('offline', onDown);
    };
  }, []);

  // Auto-lock on tab hide if PIN is enabled
  useEffect(() => {
    const onVis = () => {
      if (document.visibilityState === 'hidden' && uid) {
        setPresence(uid, false, false);
        if (security.pinEnabled) {
          setIsLocked(true);
          setLockEpoch((e) => e + 1);
        }
      } else if (document.visibilityState === 'visible' && uid) {
        setPresence(uid, true, false);
      }
    };
    document.addEventListener('visibilitychange', onVis);
    return () => document.removeEventListener('visibilitychange', onVis);
  }, [uid, security.pinEnabled, setPresence]);

  // Firebase Auth listener
  useEffect(() => {
    const firebaseAuth = auth;
    if (!firebaseAuth) {
      setAuthReady(true);
      return;
    }
    return onAuthStateChanged(firebaseAuth, async (user) => {
      if (!user) {
        setUid(null);
        setAuthReady(true);
        return;
      }
      if (!isAllowedUser(user.uid)) {
        await firebaseSignOut(firebaseAuth);
        setLoginError(
          isUidAllowlistConfigured()
            ? 'This account is not authorized for ChatMate.'
            : 'Configure VITE_ALLOWED_UID_A and VITE_ALLOWED_UID_B in web/.env.local.'
        );
        setUid(null);
        setAuthReady(true);
        return;
      }
      setUid(user.uid);
      setMyProfile({
        uid: user.uid,
        email: user.email || '',
        displayName: myFallbackNameFor(user.uid),
      });
      setAuthReady(true);
      const saved = await getAllMessages();
      setMessages(saved);
    });
  }, []);

  // Load own profile & subscribe to partner presence/typing/name/photo
  useEffect(() => {
    if (!uid || !db) return;
    setPresence(uid, true, false);

    getDoc(doc(db, 'users', uid))
      .then((snap) => {
        if (snap.exists()) {
          const data = snap.data();
          setMyProfile((prev) => ({
            ...prev,
            displayName: (data.displayName as string) || prev.displayName,
            photoBase64: (data.photoBase64 as string) || undefined,
          }));
        }
      })
      .catch(() => undefined);

    const pUid = partnerUidFor(uid);
    if (!pUid) return;
    const unsub = onSnapshot(doc(db, 'users', pUid), (snap) => {
      if (!snap.exists()) return;
      const data = snap.data();
      const rawTyping = Boolean(data.typing);
      const typingAt = Number(data.typingAt || 0);
      const freshTyping = rawTyping && (typingAt === 0 || Date.now() - typingAt < 12_000);

      if (partnerTypingClearTimerRef.current) {
        window.clearTimeout(partnerTypingClearTimerRef.current);
      }
      if (freshTyping) {
        partnerTypingClearTimerRef.current = window.setTimeout(() => {
          setPartnerPresence((prev) => ({ ...prev, typing: false }));
        }, 10_000);
      }

      setPartnerPresence({
        online: Boolean(data.online),
        lastSeen: Number(data.lastSeen || 0),
        typing: freshTyping,
        typingAt,
        displayName: (data.displayName as string) || undefined,
        photoBase64: (data.photoBase64 as string) || undefined,
        publicKey: (data.publicKey as string) || undefined,
      });
    });

    return () => {
      unsub();
      if (partnerTypingClearTimerRef.current) {
        window.clearTimeout(partnerTypingClearTimerRef.current);
      }
    };
  }, [uid, setPresence]);

  const handleLogin = async (email: string, password: string) => {
    if (!auth) {
      setLoginError('Add your Firebase Web config to web/.env.local first.');
      return;
    }
    setLoginLoading(true);
    setLoginError(null);
    try {
      const cred = await signInWithEmailAndPassword(auth, email, password);
      if (!isAllowedUser(cred.user.uid)) {
        await firebaseSignOut(auth);
        setLoginError('This account is not authorized for ChatMate.');
      } else if (security.pinEnabled) {
        setIsLocked(true);
        setLockEpoch((e) => e + 1);
      }
    } catch (err) {
      setLoginError(err instanceof Error ? err.message : 'Sign in failed.');
    } finally {
      setLoginLoading(false);
    }
  };

  const handleDraftChange = (text: string) => {
    if (!uid) return;
    if (typingIdleTimerRef.current) window.clearTimeout(typingIdleTimerRef.current);
    if (text.trim()) {
      const now = Date.now();
      if (!typingActiveRef.current || now - lastTypingSentRef.current > 2200) {
        typingActiveRef.current = true;
        lastTypingSentRef.current = now;
        setPresence(uid, true, true);
      }
      typingIdleTimerRef.current = window.setTimeout(() => {
        typingActiveRef.current = false;
        setPresence(uid, true, false);
      }, 3500);
    } else if (typingActiveRef.current) {
      typingActiveRef.current = false;
      setPresence(uid, true, false);
    }
  };

  const handleSendText = async (text: string) => {
    if (!uid) return;
    typingActiveRef.current = false;
    setPresence(uid, true, false);
    const msg: StoredMessage = {
      id: crypto.randomUUID(),
      senderUid: uid,
      type: 'TEXT',
      timestamp: Date.now(),
      status: 'SENT',
      isDeleted: false,
      expiresAt: Date.now() + 7 * 24 * 60 * 60 * 1000,
      text,
    };
    await putMessage(msg);
    setMessages((prev) => [...prev, msg]);
  };

  const handleDeleteMessage = async (id: string) => {
    await markMessageDeleted(id);
    setMessages((prev) =>
      prev.map((m) => (m.id === id ? { ...m, isDeleted: true, status: 'DELETED', text: '' } : m))
    );
  };

  const showStatus = (msg: string, isErr = false) => {
    setStatusMessage(msg);
    setStatusError(isErr);
  };

  if (!authReady) {
    return (
      <div
        style={{
          height: '100dvh',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          background: 'var(--bg)',
          color: 'var(--hint)',
        }}
      >
        Loading ChatMate…
      </div>
    );
  }

  if (!uid) {
    return <LoginScreen onLogin={handleLogin} error={loginError} loading={loginLoading} />;
  }

  if (isLocked && security.pinEnabled) {
    return (
      <LockScreen
        lockEpoch={lockEpoch}
        pinLength={security.pinLength}
        onVerifyPin={async (pin) => {
          const ok = await verifyWebPin(pin);
          if (ok) setIsLocked(false);
          return ok;
        }}
      />
    );
  }

  if (settingsOpen) {
    return (
      <SettingsModal
        myProfile={myProfile}
        security={security}
        backupMeta={backupMeta}
        statusMessage={statusMessage}
        statusError={statusError}
        onClose={() => {
          setSettingsOpen(false);
          setStatusMessage(null);
        }}
        onSavePhoto={async (b64) => {
          if (!db) return;
          try {
            await setDoc(doc(db, 'users', uid), { photoBase64: b64, updatedAt: Date.now() }, { merge: true });
            setMyProfile((p) => ({ ...p, photoBase64: b64 }));
            showStatus('Profile photo updated!');
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Failed to update photo.', true);
          }
        }}
        onRemovePhoto={async () => {
          if (!db) return;
          try {
            await setDoc(doc(db, 'users', uid), { photoBase64: '', updatedAt: Date.now() }, { merge: true });
            setMyProfile((p) => ({ ...p, photoBase64: undefined }));
            showStatus('Profile photo removed.');
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Failed to remove photo.', true);
          }
        }}
        onUpdateName={async (name) => {
          if (!db || !name.trim()) return;
          try {
            const trimmed = name.trim().slice(0, 40);
            await setDoc(doc(db, 'users', uid), { displayName: trimmed, updatedAt: Date.now() }, { merge: true });
            setMyProfile((p) => ({ ...p, displayName: trimmed }));
            showStatus('Name updated!');
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Failed to update name.', true);
          }
        }}
        onChangeEmail={async (currentPassword, newEmail) => {
          if (!auth?.currentUser?.email) return;
          try {
            const cred = EmailAuthProvider.credential(auth.currentUser.email, currentPassword);
            await reauthenticateWithCredential(auth.currentUser, cred);
            await verifyBeforeUpdateEmail(auth.currentUser, newEmail.trim());
            showStatus(`Verification link sent to ${newEmail.trim()}.`);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Email update failed.', true);
          }
        }}
        onChangePassword={async (currentPassword, newPassword) => {
          if (!auth?.currentUser?.email) return;
          try {
            const cred = EmailAuthProvider.credential(auth.currentUser.email, currentPassword);
            await reauthenticateWithCredential(auth.currentUser, cred);
            await updatePassword(auth.currentUser, newPassword);
            showStatus('Password updated successfully!');
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Password change failed.', true);
          }
        }}
        onTogglePin={(enabled) => {
          setSecurity(setWebPinEnabled(enabled));
          showStatus(enabled ? 'App PIN lock enabled.' : 'App PIN lock turned off.');
        }}
        onSavePin={async (pin) => {
          const updated = await saveWebPin(pin);
          setSecurity(updated);
          showStatus('PIN saved! Keypad digits shuffle randomly on every lock.');
        }}
        onRemovePin={() => {
          setSecurity(removeWebPin());
          showStatus('App PIN removed.');
        }}
        onExportBackup={async (passphrase) => {
          try {
            const all = await getAllMessages();
            const { blob, sizeBytes, messageCount } = await exportEncryptedBackupBlob(all, passphrase);
            const url = URL.createObjectURL(blob);
            const a = document.createElement('a');
            const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
            a.href = url;
            a.download = `ChatMate-Backup-${stamp}.cmbak`;
            a.click();
            URL.revokeObjectURL(url);
            const meta: BackupMetadata = {
              lastBackupAt: Date.now(),
              lastBackupSizeBytes: sizeBytes,
              lastBackupMessageCount: messageCount,
            };
            saveBackupMeta(meta);
            setBackupMeta(meta);
            showStatus(`Encrypted backup downloaded (${messageCount} messages). Upload it to Google Drive!`);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Backup failed.', true);
          }
        }}
        onRestoreBackup={async (file, passphrase) => {
          try {
            const restored = await decryptBackupFile(file, passphrase);
            await putMessages(restored);
            const all = await getAllMessages();
            setMessages(all);
            showStatus(`Restored ${restored.length} encrypted messages!`);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Restore failed.', true);
          }
        }}
        onSignOut={async () => {
          if (auth) {
            await setPresence(uid, false, false);
            await firebaseSignOut(auth);
          }
          setSettingsOpen(false);
          setUid(null);
        }}
      />
    );
  }

  return (
    <ChatView
      myUid={uid}
      partnerName={partnerPresence.displayName || partnerNameFor(uid)}
      partnerPresence={partnerPresence}
      isOnline={isOnline}
      messages={messages}
      onOpenSettings={() => {
        setStatusMessage(null);
        setSettingsOpen(true);
      }}
      onDraftChange={handleDraftChange}
      onSendText={handleSendText}
      onDeleteMessage={handleDeleteMessage}
    />
  );
};
