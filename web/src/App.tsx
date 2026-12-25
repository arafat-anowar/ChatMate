import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  EmailAuthProvider,
  onAuthStateChanged,
  reauthenticateWithCredential,
  signInWithCustomToken,
  signOut as firebaseSignOut,
  updatePassword,
  verifyBeforeUpdateEmail,
} from 'firebase/auth';
import { collection, deleteDoc, doc, getDoc, limit, onSnapshot, orderBy, query, setDoc, updateDoc, where, writeBatch } from 'firebase/firestore';
import { auth, db } from './lib/firebase';
import { isAllowedUser, isUidAllowlistConfigured, myFallbackNameFor, partnerNameFor, partnerUidFor } from './config';
import { clearAllMessages, getAllMessages, markMessageDeleted, putMessage, putMessages } from './lib/db';
import { decryptBackupFile, exportEncryptedBackupBlob } from './lib/crypto';
import { decryptEcdhMessage, encryptEcdhMessage, getOrCreateWebEcdhIdentity, getWebDeviceId } from './lib/ecdh';
import { PreparedWebMedia, decryptMediaBytes, encryptMediaBytes } from './lib/media';
import { deleteEncryptedMedia, downloadEncryptedMedia, getActiveStorageLabel, isR2Configured, isSupabaseConfigured, uploadEncryptedMedia } from './lib/supabaseStorage';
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
import { BackupMetadata, MyProfile, PartnerPresence, ReplyReference, StoredMessage, SyncCheckItem, SyncDiagnostics } from './types';
import { getQuotaSnapshot, recordFirestoreDeletes, recordFirestoreReads, recordFirestoreWrites } from './lib/quota';
import {
  HISTORY_ARCHIVE_ID,
  HISTORY_CANARY_ID,
  HISTORY_CANARY_TEXT,
  clearHistoryKey,
  decryptArchiveBytes,
  decryptHistoryPayload,
  deriveHistoryKeyBase64,
  encryptArchiveBytes,
  encryptHistoryPayload,
  getLastHistorySyncMs,
  getSavedHistoryKeyBase64,
  resetLastHistorySyncMs,
  saveHistoryKeyBase64,
  setLastHistorySyncMs,
} from './lib/historyCrypto';
import { convertInstagramBundleToMessages, parseInstagramExportFiles } from './lib/instagramImport';
import {
  CfDeviceInfo,
  cfAckRelayEnvelopes,
  cfAckRelayEvents,
  cfDeleteMessage,
  cfGetDevices,
  cfGetMeta,
  cfGetPresence,
  cfPostPresence,
  cfPullRelayEnvelopes,
  cfPullRelayEvents,
  cfPutMeta,
  cfRegisterDevice,
  cfSendBatch,
  cfSendMessage,
  cfSendRelayEnvelopes,
  cfSendRelayEvents,
  cfSyncMessages,
  cfUpdateStatus,
  checkCloudflareD1Ready,
  checkCloudflareRelayReady,
  getCfLastSyncMs,
  setCfLastSyncMs,
} from './lib/cfApi';
import { fetchAndDecryptQrHistorySnapshot } from './lib/qrLink';
import { LoginScreen } from './components/LoginScreen';
import { LockScreen } from './components/LockScreen';
import { ChatView } from './components/ChatView';
import { SettingsModal } from './components/SettingsModal';

export const App: React.FC = () => {
  const [uid, setUid] = useState<string | null>(null);
  const [isDemoMode, setIsDemoMode] = useState(false);
  const [authReady, setAuthReady] = useState(!auth);
  const [authSlow, setAuthSlow] = useState(false);
  const [loginError, setLoginError] = useState<string | null>(null);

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
  const [sendError, setSendError] = useState<{ text: string; id: number } | null>(null);
  const [syncDiagnostics, setSyncDiagnostics] = useState<SyncDiagnostics | null>(null);
  const [checkingDiagnostics, setCheckingDiagnostics] = useState(false);
  const [historyKey, setHistoryKey] = useState<string | null>(() => getSavedHistoryKeyBase64());
  const [cfD1Ready, setCfD1Ready] = useState(false);
  const [cfRelayReady, setCfRelayReady] = useState(false);
  const cfSelfDevicesRef = useRef<CfDeviceInfo[]>([]);
  const cfPartnerDevicesRef = useRef<CfDeviceInfo[]>([]);
  const lastCfDevicesFetchRef = useRef(0);

  useEffect(() => {
    if (!uid || isDemoMode) return;
    let active = true;
    void Promise.all([checkCloudflareRelayReady(true), checkCloudflareD1Ready(true)]).then(
      ([relayOk, d1Ok]) => {
        if (!active) return;
        setCfRelayReady(relayOk);
        setCfD1Ready(d1Ok || relayOk);
      }
    );
    return () => { active = false; };
  }, [uid, isDemoMode]);

  // WhatsApp-style Ephemeral E2EE Relay loop (NO passphrase, deleted from D1 immediately on ACK!)
  useEffect(() => {
    if (!uid || !cfRelayReady || isDemoMode) return;
    let stopped = false;
    const myDevId = `web:${getWebDeviceId()}`;
    const pUid = partnerUidFor(uid);

    const registerOnce = async () => {
      try {
        const token = await auth?.currentUser?.getIdToken(false);
        if (!token) return;
        const identity = await getOrCreateWebEcdhIdentity();
        await cfRegisterDevice(myDevId, 'web', identity.publicKeySpkiBase64, token);
        const devs = await cfGetDevices(token);
        if (!stopped) {
          cfSelfDevicesRef.current = devs.self;
          cfPartnerDevicesRef.current = devs.partner;
          lastCfDevicesFetchRef.current = Date.now();
        }
      } catch {
        // Retry softly on next poll
      }
    };
    void registerOnce();

    const poll = async () => {
      if (stopped || document.hidden) return;
      try {
        const token = await auth?.currentUser?.getIdToken(false);
        if (!token) return;
        const now = Date.now();

        if (now - lastCfDevicesFetchRef.current >= 30_000) {
          lastCfDevicesFetchRef.current = now;
          const devs = await cfGetDevices(token).catch(() => null);
          if (devs && !stopped) {
            cfSelfDevicesRef.current = devs.self;
            cfPartnerDevicesRef.current = devs.partner;
          }
        }

        // 1. Pull ephemeral E2EE relay envelopes & IMMEDIATELY delete from D1!
        const relayRes = await cfPullRelayEnvelopes(myDevId, token);
        if (stopped) return;
        if (relayRes.envelopes.length > 0) {
          const ackIds: string[] = [];
          const toPut: StoredMessage[] = [];
          const deliveredIds: string[] = [];
          for (const env of relayRes.envelopes) {
            ackIds.push(env.id);
            try {
              const plain = await decryptEcdhMessage(env.ciphertext, env.senderPubKey, env.logicalId);
              const payload = JSON.parse(plain) as {
                t?: string;
                body?: string;
                fn?: string;
                mt?: string;
                sz?: number;
                dur?: number;
                mp?: string;
                mk?: string;
                th?: string;
                rt?: ReplyReference;
              };
              let mediaDataUrl: string | undefined;
              if (payload.mp && payload.mk) {
                try {
                  const encBytes = await downloadEncryptedMedia(payload.mp, token);
                  const plainBytes = await decryptMediaBytes(encBytes, payload.mk, env.logicalId);
                  const rawMime = (payload.mt || 'application/octet-stream').toLowerCase();
                  const safeMime =
                    rawMime.includes('html') || rawMime.includes('svg') || rawMime.includes('javascript')
                      ? 'application/octet-stream'
                      : rawMime;
                  const ab = plainBytes.buffer.slice(plainBytes.byteOffset, plainBytes.byteOffset + plainBytes.byteLength) as ArrayBuffer;
                  const blob = new Blob([ab], { type: safeMime });
                  mediaDataUrl = await new Promise<string>((resolve, reject) => {
                    const reader = new FileReader();
                    reader.onload = () => resolve(String(reader.result));
                    reader.onerror = () => reject(reader.error);
                    reader.readAsDataURL(blob);
                  });
                } catch {
                  // Keep thumbnail if transient fetch error
                }
              }
              const isMine = env.senderUid === uid || env.isSelfSync;
              if (!isMine) deliveredIds.push(env.logicalId);
              toPut.push({
                id: env.logicalId,
                senderUid: env.senderUid,
                type: (payload.t as StoredMessage['type']) || 'TEXT',
                timestamp: env.createdAt || now,
                status: isMine ? 'SENT' : 'DELIVERED',
                isDeleted: false,
                expiresAt: env.expiresAt || now + 7 * 86400_000,
                text: payload.body || '',
                fileName: payload.fn,
                mimeType: payload.mt,
                sizeBytes: payload.sz,
                durationMs: payload.dur,
                mediaObjectPath: payload.mp || env.mediaObjectPath || undefined,
                thumbnailBase64: payload.th,
                mediaDataUrl,
                replyTo: payload.rt,
              });
            } catch {
              // Skip unreadable envelope
            }
          }
          if (toPut.length > 0) {
            await putMessages(toPut);
            setMessages(await getAllMessages());
          }
          if (ackIds.length > 0) {
            void cfAckRelayEnvelopes(ackIds, token).catch(() => undefined);
          }
          if (deliveredIds.length > 0 && pUid) {
            const targets = cfPartnerDevicesRef.current.length > 0
              ? cfPartnerDevicesRef.current
              : [{ deviceId: 'android', platform: 'android' as const, pubKey: '', updatedAt: now }];
            void cfSendRelayEvents(
              targets.map((d) => ({
                id: crypto.randomUUID(),
                recipientUid: pUid,
                targetDeviceId: d.deviceId,
                eventType: 'DELIVERED' as const,
                messageIds: deliveredIds,
              })),
              token
            ).catch(() => undefined);
          }
        }

        // 2. Pull ephemeral DELIVERED / SEEN / DELETE events & IMMEDIATELY delete from D1!
        const evRes = await cfPullRelayEvents(myDevId, token);
        if (evRes.events.length > 0 && !stopped) {
          const ackEvIds: string[] = [];
          const deliveredSet = new Set<string>();
          const seenSet = new Set<string>();
          const deletedSet = new Set<string>();
          for (const ev of evRes.events) {
            ackEvIds.push(ev.id);
            for (const mid of ev.messageIds) {
              if (ev.eventType === 'DELIVERED') deliveredSet.add(mid);
              else if (ev.eventType === 'SEEN') seenSet.add(mid);
              else if (ev.eventType === 'DELETE') deletedSet.add(mid);
            }
          }
          if (deletedSet.size > 0) {
            for (const id of deletedSet) await markMessageDeleted(id).catch(() => undefined);
          }
          if (deliveredSet.size > 0 || seenSet.size > 0 || deletedSet.size > 0) {
            const updated = messagesRef.current.map((m) => {
              if (deletedSet.has(m.id)) return { ...m, isDeleted: true, status: 'DELETED' as const, text: '' };
              if (seenSet.has(m.id) && !m.isDeleted) return { ...m, status: 'SEEN' as const };
              if (deliveredSet.has(m.id) && !m.isDeleted && m.status !== 'SEEN') return { ...m, status: 'DELIVERED' as const };
              return m;
            });
            await putMessages(updated.filter((m) => deletedSet.has(m.id) || seenSet.has(m.id) || deliveredSet.has(m.id))).catch(() => undefined);
            setMessages(updated);
          }
          void cfAckRelayEvents(ackEvIds, token).catch(() => undefined);
        }

        // 3. Presence: mostly GET (1 read), POST heartbeat at most once per 45s
        const pRes = now - lastCfPresenceBeatRef.current >= 45_000
          ? ((lastCfPresenceBeatRef.current = now), await cfPostPresence({ online: true }, token).catch(() => null))
          : await cfGetPresence(token).catch(() => null);
        if (pRes?.partner && !stopped) {
          setPartnerPresence((prev) => ({
            ...prev,
            online: pRes.partner!.online,
            lastSeen: pRes.partner!.lastSeen || prev.lastSeen,
            typing: pRes.partner!.typing,
            typingAt: pRes.partner!.typingAt,
            displayName: pRes.partner!.displayName || prev.displayName,
            photoBase64: pRes.partner!.photoBase64 || prev.photoBase64,
          }));
        }
      } catch {
        // Retry softly on next tick
      }
    };
    void poll();
    const timer = window.setInterval(() => void poll(), 2500);
    return () => {
      stopped = true;
      window.clearInterval(timer);
    };
  }, [uid, cfRelayReady, isDemoMode]);

  // Legacy Cloudflare D1 history sync loop (only if Worker hasn't deployed relay endpoints yet)
  useEffect(() => {
    if (!uid || !cfD1Ready || cfRelayReady || !historyKey || isDemoMode) return;
    let stopped = false;
    const poll = async () => {
      if (stopped || document.hidden) return;
      try {
        const token = await auth?.currentUser?.getIdToken(false);
        if (!token) return;
        const since = getCfLastSyncMs();
        const syncRes = await cfSyncMessages(since, token, 500);
        if (stopped) return;
        if (syncRes.messages.length > 0) {
          let maxUpd = since;
          const toPut: StoredMessage[] = [];
          const deliveredIds: string[] = [];
          for (const row of syncRes.messages) {
            if (row.updatedAt > maxUpd) maxUpd = row.updatedAt;
            if (row.isDeleted) {
              await markMessageDeleted(row.id).catch(() => undefined);
              toPut.push({
                id: row.id,
                senderUid: row.senderUid,
                type: (row.type as StoredMessage['type']) || 'TEXT',
                timestamp: row.createdAt || row.updatedAt,
                status: 'DELETED',
                isDeleted: true,
                expiresAt: (row.createdAt || Date.now()) + 7 * 24 * 60 * 60 * 1000,
                text: '',
              });
              continue;
            }
            try {
              const plain = await decryptHistoryPayload(row.ciphertext, row.id, historyKey);
              const payload = JSON.parse(plain) as {
                t?: string;
                body?: string;
                fn?: string;
                mt?: string;
                sz?: number;
                dur?: number;
                mp?: string;
                mk?: string;
                th?: string;
                rt?: ReplyReference;
              };
              const isMine = row.senderUid === uid;
              const status: StoredMessage['status'] =
                row.status === 'SEEN' ? 'SEEN' : row.status === 'DELIVERED' ? 'DELIVERED' : isMine ? 'SENT' : 'DELIVERED';
              if (!isMine && row.status === 'SENT') deliveredIds.push(row.id);
              const prev = messagesRef.current.find((m) => m.id === row.id);
              let mediaDataUrl = prev?.mediaDataUrl;
              if (!mediaDataUrl && payload.mp && payload.mk) {
                try {
                  const encBytes = await downloadEncryptedMedia(payload.mp, token);
                  const plainBytes = await decryptMediaBytes(encBytes, payload.mk, row.id);
                  const rawMime = (payload.mt || 'application/octet-stream').toLowerCase();
                  const safeMime =
                    rawMime.includes('html') || rawMime.includes('svg') || rawMime.includes('javascript')
                      ? 'application/octet-stream'
                      : rawMime;
                  const ab = plainBytes.buffer.slice(plainBytes.byteOffset, plainBytes.byteOffset + plainBytes.byteLength) as ArrayBuffer;
                  const blob = new Blob([ab], { type: safeMime });
                  mediaDataUrl = await new Promise<string>((resolve, reject) => {
                    const reader = new FileReader();
                    reader.onload = () => resolve(String(reader.result));
                    reader.onerror = () => reject(reader.error);
                    reader.readAsDataURL(blob);
                  });
                } catch {
                  // Keep thumbnail/placeholder if media fetch fails transiently
                }
              }
              toPut.push({
                id: row.id,
                senderUid: row.senderUid,
                type: (payload.t as StoredMessage['type']) || 'TEXT',
                timestamp: row.createdAt || row.updatedAt,
                status,
                isDeleted: false,
                expiresAt: (row.createdAt || Date.now()) + 7 * 24 * 60 * 60 * 1000,
                text: payload.body || '',
                fileName: payload.fn ?? prev?.fileName,
                mimeType: payload.mt ?? prev?.mimeType,
                sizeBytes: payload.sz ?? prev?.sizeBytes,
                durationMs: payload.dur ?? prev?.durationMs,
                mediaObjectPath: payload.mp ?? prev?.mediaObjectPath,
                thumbnailBase64: payload.th ?? prev?.thumbnailBase64,
                mediaDataUrl,
                replyTo: payload.rt ?? prev?.replyTo,
              });
            } catch {
              // Skip unreadable row
            }
          }
          if (toPut.length > 0) {
            await putMessages(toPut);
            setMessages(await getAllMessages());
          }
          if (deliveredIds.length > 0) {
            void cfUpdateStatus(deliveredIds, 'DELIVERED', token).catch(() => undefined);
          }
          if (maxUpd > since) setCfLastSyncMs(maxUpd);
        }
        // Presence: mostly GET (1 read), POST heartbeat at most once per 45s to keep D1 writes tiny
        const now = Date.now();
        const pRes = now - lastCfPresenceBeatRef.current >= 45_000
          ? ((lastCfPresenceBeatRef.current = now), await cfPostPresence({ online: true }, token).catch(() => null))
          : await cfGetPresence(token).catch(() => null);
        if (pRes?.partner && !stopped) {
          setPartnerPresence((prev) => ({
            ...prev,
            online: pRes.partner!.online,
            lastSeen: pRes.partner!.lastSeen || prev.lastSeen,
            typing: pRes.partner!.typing,
            typingAt: pRes.partner!.typingAt,
            displayName: pRes.partner!.displayName || prev.displayName,
            photoBase64: pRes.partner!.photoBase64 || prev.photoBase64,
          }));
        }
      } catch {
        // Retry softly on next tick
      }
    };
    void poll();
    const timer = window.setInterval(() => void poll(), 3500);
    return () => {
      stopped = true;
      window.clearInterval(timer);
    };
  }, [uid, cfD1Ready, historyKey, isDemoMode]);
  const [showRestorePrompt, setShowRestorePrompt] = useState(false);
  const [restorePromptDismissed, setRestorePromptDismissed] = useState(false);
  const [restorePromptInput, setRestorePromptInput] = useState('');
  const [restorePromptBusy, setRestorePromptBusy] = useState(false);
  const [restorePromptProgress, setRestorePromptProgress] = useState<string | null>(null);
  const [restorePromptError, setRestorePromptError] = useState<string | null>(null);

  const typingActiveRef = useRef(false);
  const lastTypingSentRef = useRef(0);
  const lastOnlineSentRef = useRef(0);
  const lastOnlineValRef = useRef<boolean | null>(null);
  const lastCfPresenceBeatRef = useRef(0);
  const typingIdleTimerRef = useRef<number | null>(null);
  const partnerTypingClearTimerRef = useRef<number | null>(null);
  const inFlightPendingIdsRef = useRef<Set<string>>(new Set());
  const inFlightRelayIdsRef = useRef<Set<string>>(new Set());
  const inFlightEventIdsRef = useRef<Set<string>>(new Set());
  const processedEventIdsRef = useRef<Set<string>>(new Set());
  const sentSeenIdsRef = useRef<Set<string>>(new Set());
  const myDeviceKeysRef = useRef<{
    ecdhPublicKey?: string;
    webDevices?: Record<string, { pubKey?: string; updatedAt?: number }>;
  }>({});
  const messagesRef = useRef<StoredMessage[]>([]);
  const [messagesLoaded, setMessagesLoaded] = useState(false);

  useEffect(() => {
    messagesRef.current = messages;
  }, [messages]);

  const reportSendError = useCallback((text: string) => {
    setSendError({ text, id: Date.now() });
  }, []);

  const clearSensitiveSessionState = useCallback(() => {
    setUid(null);
    setMessages([]);
    setMessagesLoaded(false);
    setMyProfile({ uid: '', email: '', displayName: '' });
    setPartnerPresence({ online: false, lastSeen: 0, typing: false, typingAt: 0 });
    setSyncDiagnostics(null);
    setSendError(null);
    setSettingsOpen(false);
    setStatusMessage(null);
    myDeviceKeysRef.current = {};
    inFlightPendingIdsRef.current.clear();
    inFlightRelayIdsRef.current.clear();
    inFlightEventIdsRef.current.clear();
    processedEventIdsRef.current.clear();
    sentSeenIdsRef.current.clear();
  }, []);

  // Online/lastSeen: update strictly on foreground/background changes and at most once per minute
  const setPresence = useCallback(async (currentUid: string, online: boolean, typing: boolean) => {
    const now = Date.now();
    const stateChanged = lastOnlineValRef.current !== online;
    const cooledDown = now - lastOnlineSentRef.current >= 300_000; // 5 min
    if (cfD1Ready) {
      if (!stateChanged && !cooledDown && typing === typingActiveRef.current) return;
      lastOnlineValRef.current = online;
      lastOnlineSentRef.current = now;
      lastCfPresenceBeatRef.current = now;
      typingActiveRef.current = online && typing;
      const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
      if (token) {
        await cfPostPresence({ online, typing: online ? typing : false }, token).catch(() => undefined);
      }
      return;
    }
    if (!db) return;
    if (!stateChanged && !cooledDown) return;
    lastOnlineValRef.current = online;
    lastOnlineSentRef.current = now;
    try {
      await setDoc(
        doc(db, 'users', currentUid),
        {
          online,
          typing: online ? typing : false,
          typingAt: online && typing ? now : 0,
          lastSeen: now,
          updatedAt: now,
        },
        { merge: true }
      );
      recordFirestoreWrites(1);
    } catch {
      // Ignore transient offline errors
    }
  }, [cfD1Ready]);

  // Typing indicator: field-only update on Cloudflare D1 (or users/{uid}), throttled to at most once per 8 seconds
  const setTypingOnly = useCallback(async (currentUid: string, typing: boolean) => {
    const now = Date.now();
    if (typing && typingActiveRef.current && now - lastTypingSentRef.current < 8_000) return;
    if (!typing && !typingActiveRef.current) return;
    typingActiveRef.current = typing;
    lastTypingSentRef.current = now;
    if (cfD1Ready) {
      const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
      if (token) {
        await cfPostPresence({ typing }, token).catch(() => undefined);
      }
      return;
    }
    if (!db) return;
    try {
      await setDoc(
        doc(db, 'users', currentUid),
        { typing, typingAt: typing ? now : 0 },
        { merge: true }
      );
      recordFirestoreWrites(1);
    } catch {
      // Ignore transient offline errors
    }
  }, [cfD1Ready]);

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
          setSettingsOpen(false);
          setSendError(null);
        }
      } else if (document.visibilityState === 'visible' && uid) {
        setPresence(uid, true, false);
      }
    };
    document.addEventListener('visibilitychange', onVis);
    return () => document.removeEventListener('visibilitychange', onVis);
  }, [uid, security.pinEnabled, setPresence]);

  // Firebase Auth listener — STRICTLY verifies session token with server before showing chat
  useEffect(() => {
    const firebaseAuth = auth;
    if (!firebaseAuth) {
      setAuthReady(true);
      return;
    }

    const slowTimer = window.setTimeout(() => setAuthSlow(true), 2000);
    const fallbackTimer = window.setTimeout(() => {
      // Never allow unverified session into chat on timeout — always stay on LoginScreen
      clearSensitiveSessionState();
      setAuthReady(true);
    }, 5000);

    const unsubscribe = onAuthStateChanged(
      firebaseAuth,
      async (user) => {
        window.clearTimeout(slowTimer);
        window.clearTimeout(fallbackTimer);
        try {
          if (!user) {
            clearSensitiveSessionState();
            return;
          }
          if (!isAllowedUser(user.uid)) {
            await firebaseSignOut(firebaseAuth).catch(() => undefined);
            await clearAllMessages().catch(() => undefined);
            clearSensitiveSessionState();
            setLoginError(
              isUidAllowlistConfigured()
                ? 'This account is not authorized for ChatMate.'
                : 'Configure VITE_ALLOWED_UID_A and VITE_ALLOWED_UID_B in web/.env.local.'
            );
            return;
          }

          // Force-verify token with Firebase Auth server so dead/revoked/blocked auth NEVER bypasses login
          try {
            await user.getIdToken(true);
          } catch (tokenErr) {
            console.error('[ChatMate] Token verification failed:', tokenErr);
            const code = (tokenErr as { code?: string })?.code || '';
            if (code === 'auth/user-disabled') {
              await firebaseSignOut(firebaseAuth).catch(() => undefined);
              await clearAllMessages().catch(() => undefined);
            } else if (code === 'auth/user-token-expired' || code === 'auth/invalid-user-token') {
              // Quick Fix: sign out to require re-auth, but keep local encrypted history intact!
              await firebaseSignOut(firebaseAuth).catch(() => undefined);
            }
            clearSensitiveSessionState();
            setLoginError(
              tokenErr instanceof Error
                ? tokenErr.message
                : 'Firebase authentication failed. Please sign in again.'
            );
            return;
          }

          setLoginError(null);
          setUid(user.uid);
          setMyProfile({
            uid: user.uid,
            email: user.email || '',
            displayName: myFallbackNameFor(user.uid),
          });
          setAuthReady(true);
          const saved = await getAllMessages().catch(() => []);
          setMessages(saved);
          setMessagesLoaded(true);
        } catch (err) {
          console.error('[ChatMate] Auth init error:', err);
          clearSensitiveSessionState();
          setLoginError(err instanceof Error ? err.message : 'Failed to initialize session.');
        } finally {
          setAuthReady(true);
        }
      },
      (err) => {
        window.clearTimeout(slowTimer);
        window.clearTimeout(fallbackTimer);
        console.error('[ChatMate] onAuthStateChanged error:', err);
        clearSensitiveSessionState();
        setLoginError(err.message || 'Authentication service failed to load.');
        setAuthReady(true);
      }
    );

    return () => {
      window.clearTimeout(slowTimer);
      window.clearTimeout(fallbackTimer);
      unsubscribe();
    };
  }, [clearSensitiveSessionState]);

  // Load own profile, publish Web ECDH public key & subscribe to partner presence/relay/events
  useEffect(() => {
    if (!uid || !db) return;
    const firestoreDb = db;
    setPresence(uid, true, false);

    const myDeviceId = getWebDeviceId();

    // Publish this browser's ECDH public key under webDevices.{deviceId} AND auto-prune
    // to keep at most 2 active Web browsers (within 7 days) so dead/Incognito tabs never pile up.
    getOrCreateWebEcdhIdentity()
      .then(async (identity) => {
        const now = Date.now();
        const cutoff = now - 7 * 24 * 60 * 60 * 1000;
        const userRef = doc(firestoreDb, 'users', uid);
        const existingSnap = await getDoc(userRef).catch(() => null);
        const existingMap = (existingSnap?.exists()
          ? (existingSnap.data().webDevices as Record<string, { pubKey?: string; updatedAt?: number }>)
          : undefined) || {};

        const keptOther = Object.entries(existingMap)
          .filter(
            ([devId, info]) =>
              devId !== myDeviceId &&
              Boolean(info?.pubKey) &&
              (!info?.updatedAt || Number(info.updatedAt) >= cutoff)
          )
          .sort((a, b) => Number(b[1]?.updatedAt || 0) - Number(a[1]?.updatedAt || 0))
          .slice(0, 1);

        const nextDevices: Record<string, { pubKey: string; updatedAt: number }> = {
          [myDeviceId]: { pubKey: identity.publicKeySpkiBase64, updatedAt: now },
        };
        for (const [devId, info] of keptOther) {
          nextDevices[devId] = {
            pubKey: String(info.pubKey),
            updatedAt: Number(info.updatedAt || now),
          };
        }

        if (existingSnap?.exists()) {
          await updateDoc(userRef, {
            webEcdhPublicKey: identity.publicKeySpkiBase64,
            webDevices: nextDevices,
            updatedAt: now,
          });
        } else {
          await setDoc(
            userRef,
            {
              webEcdhPublicKey: identity.publicKeySpkiBase64,
              webDevices: nextDevices,
              updatedAt: now,
            },
            { merge: true }
          );
        }
      })
      .catch(() => undefined);

    const unsubSelf = onSnapshot(doc(firestoreDb, 'users', uid), (snap) => {
      if (!snap.exists()) return;
      const data = snap.data();
      myDeviceKeysRef.current = {
        ecdhPublicKey: (data.ecdhPublicKey as string) || undefined,
        webDevices: (data.webDevices as Record<string, { pubKey?: string; updatedAt?: number }>) || undefined,
      };
      setMyProfile((prev) => ({
        ...prev,
        displayName: (data.displayName as string) || prev.displayName,
        photoBase64: (data.photoBase64 as string) || undefined,
      }));
    });

    const fanOutSelfSyncEvent = async (messageId: string, eventType: 'DELIVERED' | 'SEEN' | 'DELETE') => {
      const now = Date.now();
      const cutoff = now - 30 * 24 * 60 * 60 * 1000;
      const expiresAt = now + 7 * 24 * 60 * 60 * 1000;
      const writes: Promise<unknown>[] = [];

      if (myDeviceKeysRef.current.ecdhPublicKey) {
        const eid = crypto.randomUUID();
        writes.push(
          setDoc(doc(firestoreDb, 'events', eid), {
            id: eid,
            senderUid: uid,
            recipientUid: uid,
            messageId,
            eventType,
            isSelfSync: true,
            targetPlatform: 'android',
            createdAt: now,
            expiresAt,
          })
        );
      }

      const ownWebDevices = Object.entries(myDeviceKeysRef.current.webDevices || {})
        .filter(
          ([devId, info]) =>
            devId !== myDeviceId &&
            Boolean(info?.pubKey) &&
            (!info?.updatedAt || Number(info.updatedAt) >= cutoff)
        )
        .sort((a, b) => Number(b[1]?.updatedAt || 0) - Number(a[1]?.updatedAt || 0))
        .slice(0, 2);

      for (const [devId] of ownWebDevices) {
        const eid = crypto.randomUUID();
        writes.push(
          setDoc(doc(firestoreDb, 'events', eid), {
            id: eid,
            senderUid: uid,
            recipientUid: uid,
            messageId,
            eventType,
            isSelfSync: true,
            targetPlatform: 'web',
            targetDeviceId: devId,
            createdAt: now,
            expiresAt,
          })
        );
      }
      if (writes.length > 0) {
        await Promise.allSettled(writes);
      }
    };

    const pUid = partnerUidFor(uid);
    const unsubPartner = pUid
      ? onSnapshot(doc(firestoreDb, 'users', pUid), (snap) => {
          if (!snap.exists()) return;
          const data = snap.data();
          const rawTyping = Boolean(data.typing);
          const typingAt = Number(data.typingAt || 0);
          const freshTyping = rawTyping && (typingAt === 0 || Date.now() - typingAt < 9_000);

          if (partnerTypingClearTimerRef.current) {
            window.clearTimeout(partnerTypingClearTimerRef.current);
          }
          if (freshTyping) {
            partnerTypingClearTimerRef.current = window.setTimeout(() => {
              setPartnerPresence((prev) => ({ ...prev, typing: false }));
            }, 8_000);
          }

          setPartnerPresence({
            online: Boolean(data.online),
            lastSeen: Number(data.lastSeen || 0),
            typing: freshTyping,
            typingAt,
            displayName: (data.displayName as string) || undefined,
            photoBase64: (data.photoBase64 as string) || undefined,
            publicKey: (data.publicKey as string) || undefined,
            ecdhPublicKey: (data.ecdhPublicKey as string) || undefined,
            webEcdhPublicKey: (data.webEcdhPublicKey as string) || undefined,
            webDevices: (data.webDevices as PartnerPresence['webDevices']) || undefined,
          });
        })
      : () => undefined;

    // Subscribe ONLY to newly added encrypted relay messages addressed to this user / browser
    const relayQuery = query(collection(firestoreDb, 'relay'), where('recipientUid', '==', uid));
    const unsubRelay = onSnapshot(relayQuery, (snap) => {
      const added = snap.docChanges().filter((c) => c.type === 'added');
      if (added.length > 0) recordFirestoreReads(added.length);
      added.forEach(async (change) => {
        const docSnap = change.doc;
        const data = docSnap.data();
        if (data.encVersion !== 'ecdh-v1') return;
        // Skip docs explicitly targeted at Android so Android still receives & deletes its own copy
        if (data.targetPlatform === 'android') return;
        // Skip docs targeted at a different browser device (Phone Web vs PC Web)
        if (data.targetDeviceId && data.targetDeviceId !== myDeviceId) return;

        const senderUid = String(data.senderUid || '');
        const ciphertext = String(data.ciphertext || '');
        const senderPub = String(data.senderEcdhPublicKey || '');
        const logicalId = String(data.id || docSnap.id);
        const isSelfSync = Boolean(data.isSelfSync) || senderUid === uid;
        const createdAt = Number(data.createdAt || Date.now());
        const expiresAt = Number(data.expiresAt || createdAt + 7 * 24 * 60 * 60 * 1000);
        if (!senderUid || !ciphertext || !senderPub || !logicalId) return;
        if (inFlightRelayIdsRef.current.has(docSnap.id)) return;
        inFlightRelayIdsRef.current.add(docSnap.id);

        try {
          if (messagesRef.current.some((m) => m.id === logicalId)) {
            await deleteDoc(doc(firestoreDb, 'relay', docSnap.id)).catch(() => undefined);
            return;
          }

          const plainJson = await decryptEcdhMessage(ciphertext, senderPub, logicalId);
          const payload = JSON.parse(plainJson) as {
            t?: string;
            body?: string;
            fn?: string;
            mt?: string;
            sz?: number;
            dur?: number;
            th?: string;
            mp?: string;
            mk?: string;
            rt?: ReplyReference;
          };

          let mediaDataUrl: string | undefined;
          if (payload.mp && payload.mk && auth?.currentUser) {
            try {
              const idToken = await auth.currentUser.getIdToken(false);
              const encBytes = await downloadEncryptedMedia(payload.mp, idToken);
              const plainBytes = await decryptMediaBytes(encBytes, payload.mk, logicalId);
              const rawMime = (payload.mt || 'application/octet-stream').toLowerCase();
              // Block executable/HTML/SVG inline rendering to prevent XSS inside data URLs
              const safeMime =
                rawMime.includes('html') || rawMime.includes('svg') || rawMime.includes('javascript')
                  ? 'application/octet-stream'
                  : rawMime;
              const ab = plainBytes.buffer.slice(plainBytes.byteOffset, plainBytes.byteOffset + plainBytes.byteLength) as ArrayBuffer;
              const blob = new Blob([ab], { type: safeMime });
              mediaDataUrl = await new Promise<string>((resolve, reject) => {
                const reader = new FileReader();
                reader.onload = () => resolve(String(reader.result));
                reader.onerror = () => reject(reader.error);
                reader.readAsDataURL(blob);
              });
              // Keep encrypted media in Cloudflare R2 (10 GB free, $0 egress) for multi-device sync;
              // only auto-delete when using Supabase temporary relay without Option B.
              if (!isSelfSync && !isR2Configured()) {
                deleteEncryptedMedia(payload.mp, idToken).catch(() => undefined);
              }
            } catch {
              // Keep thumbnail/metadata even if cloud blob already expired
            }
          }

          const incoming: StoredMessage = {
            id: logicalId,
            senderUid,
            type: (payload.t as StoredMessage['type']) || 'TEXT',
            timestamp: createdAt,
            status: isSelfSync ? 'SENT' : 'DELIVERED',
            isDeleted: false,
            expiresAt,
            text: payload.body || '',
            fileName: payload.fn,
            mimeType: payload.mt,
            sizeBytes: payload.sz,
            durationMs: payload.dur,
            thumbnailBase64: payload.th,
            mediaDataUrl,
            mediaObjectPath: payload.mp,
            replyTo: payload.rt,
          };
          await putMessage(incoming);
          setMessages((prev) => {
            if (prev.some((m) => m.id === incoming.id)) return prev;
            return [...prev, incoming].sort((a, b) => a.timestamp - b.timestamp);
          });

          // Delete temporary relay doc and acknowledge delivery (skip ack for self-sync echo copies)
          if (!isSelfSync) {
            if (partnerTypingClearTimerRef.current) window.clearTimeout(partnerTypingClearTimerRef.current);
            setPartnerPresence((prev) => (prev.typing ? { ...prev, typing: false } : prev));
          }
          await deleteDoc(doc(firestoreDb, 'relay', docSnap.id)).catch(() => undefined);
          if (!isSelfSync) {
            const eventId = crypto.randomUUID();
            const now = Date.now();
            await setDoc(doc(firestoreDb, 'events', eventId), {
              id: eventId,
              senderUid: uid,
              recipientUid: senderUid,
              messageId: logicalId,
              eventType: 'DELIVERED',
              createdAt: now,
              expiresAt: now + 7 * 24 * 60 * 60 * 1000,
            }).catch(() => undefined);
          }
        } catch {
          // Wait for matching device or ignore undecryptable doc
        } finally {
          inFlightRelayIdsRef.current.delete(docSnap.id);
        }
      });
    });

    // Subscribe ONLY to newly added delivery/seen/delete events (deduplicated + batched support)
    const eventsQuery = query(collection(firestoreDb, 'events'), where('recipientUid', '==', uid));
    const unsubEvents = onSnapshot(eventsQuery, (snap) => {
      const added = snap.docChanges().filter((c) => c.type === 'added');
      if (added.length > 0) recordFirestoreReads(added.length);
      added.forEach(async (change) => {
        const docSnap = change.doc;
        const eventId = docSnap.id;
        if (processedEventIdsRef.current.has(eventId) || inFlightEventIdsRef.current.has(eventId)) return;
        const data = docSnap.data();
        if (data.targetPlatform === 'android') return;
        if (data.targetDeviceId && data.targetDeviceId !== myDeviceId) return;

        const eventType = String(data.eventType || '') as 'DELIVERED' | 'SEEN' | 'DELETE';
        const isSelfSyncEvent = Boolean(data.isSelfSync);
        const batchedIds = Array.isArray(data.messageIds)
          ? (data.messageIds as unknown[]).map((x) => String(x || '')).filter(Boolean)
          : [];
        const singleId = String(data.messageId || '');
        const targetIds = batchedIds.length > 0 ? batchedIds : singleId ? [singleId] : [];
        if (targetIds.length === 0 || !eventType) return;

        inFlightEventIdsRef.current.add(eventId);
        try {
          const idSet = new Set(targetIds);
          if (eventType === 'DELIVERED' || eventType === 'SEEN') {
            setMessages((prev) =>
              prev.map((m) => {
                if (!idSet.has(m.id) || m.status === 'DELETED') return m;
                if (eventType === 'DELIVERED' && m.status === 'SEEN') return m;
                return { ...m, status: eventType as StoredMessage['status'] };
              })
            );
            const all = await getAllMessages();
            const toUpdate = all
              .filter((m) => idSet.has(m.id) && !m.isDeleted && !(eventType === 'DELIVERED' && m.status === 'SEEN'))
              .map((m) => ({ ...m, status: eventType as StoredMessage['status'] }));
            if (toUpdate.length > 0) await putMessages(toUpdate);
          } else if (eventType === 'DELETE') {
            for (const mid of targetIds) await markMessageDeleted(mid);
            setMessages((prev) =>
              prev.map((m) =>
                idSet.has(m.id) ? { ...m, isDeleted: true, status: 'DELETED', text: '' } : m
              )
            );
          }

          // Only fan out DELETE when Option B is off (eliminates massive DELIVERED/SEEN read+write storms!)
          if (!isSelfSyncEvent && eventType === 'DELETE' && !historyKey) {
            for (const mid of targetIds) void fanOutSelfSyncEvent(mid, eventType);
          }

          processedEventIdsRef.current.add(eventId);
          await deleteDoc(doc(firestoreDb, 'events', eventId)).then(() => recordFirestoreDeletes(1)).catch(() => undefined);
        } finally {
          inFlightEventIdsRef.current.delete(eventId);
        }
      });
    });

    return () => {
      unsubSelf();
      unsubPartner();
      unsubRelay();
      unsubEvents();
      if (partnerTypingClearTimerRef.current) {
        window.clearTimeout(partnerTypingClearTimerRef.current);
      }
    };
  }, [uid, setPresence]);

  const handleDraftChange = (text: string) => {
    if (!uid) return;
    if (typingIdleTimerRef.current) window.clearTimeout(typingIdleTimerRef.current);
    if (text.trim()) {
      void setTypingOnly(uid, true);
      // Do NOT send a separate typing:false write — receiver auto-expires in 8s or clears on incoming message!
      typingIdleTimerRef.current = window.setTimeout(() => {
        typingActiveRef.current = false;
      }, 7_000);
    } else {
      typingActiveRef.current = false;
    }
  };

  const dispatchRelayPayload = useCallback(async (
    logicalId: string,
    msgType: StoredMessage['type'],
    payloadJson: string,
    now: number,
    expiresAt: number,
    mediaObjectPath = ''
  ): Promise<{ ok: boolean; reason?: string }> => {
    const pUid = uid ? partnerUidFor(uid) : null;
    if (!uid || !db || !pUid) {
      return { ok: false, reason: 'Firebase or partner account is not configured.' };
    }
    if (!navigator.onLine) {
      return { ok: false, reason: 'You are offline. Message will retry when connected.' };
    }

    const cutoff = now - 30 * 24 * 60 * 60 * 1000;
    const pickActiveDevices = (
      raw: Record<string, { pubKey?: string; updatedAt?: number }>
    ) =>
      Object.entries(raw)
        .filter(([, info]) => Boolean(info?.pubKey) && (!info?.updatedAt || Number(info.updatedAt) >= cutoff))
        .sort((a, b) => Number(b[1]?.updatedAt || 0) - Number(a[1]?.updatedAt || 0))
        .slice(0, 2);

    let androidKey = partnerPresence.ecdhPublicKey || '';
    let webKey = partnerPresence.webEcdhPublicKey || '';
    let webDevicesMap: Record<string, { pubKey?: string; updatedAt?: number }> =
      partnerPresence.webDevices || {};
    let activeEntries = pickActiveDevices(webDevicesMap);

    // Refresh partner doc from Firestore if either Android or Web key is missing/expired
    if (!androidKey || (!webKey && activeEntries.length === 0)) {
      try {
        const partnerSnap = await getDoc(doc(db, 'users', pUid));
        if (partnerSnap.exists()) {
          const partnerData = partnerSnap.data();
          if (!androidKey) androidKey = (partnerData.ecdhPublicKey as string) || '';
          if (!webKey) webKey = (partnerData.webEcdhPublicKey as string) || '';
          if (activeEntries.length === 0) {
            webDevicesMap =
              (partnerData.webDevices as Record<string, { pubKey?: string; updatedAt?: number }>) || {};
            activeEntries = pickActiveDevices(webDevicesMap);
          }
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Failed to load partner key.';
        console.error('[ChatMate] Failed to fetch partner doc:', err);
        return { ok: false, reason: `Send failed: ${msg}` };
      }
    }

    const writePromises: Promise<unknown>[] = [];

    if (androidKey) {
      writePromises.push(
        encryptEcdhMessage(payloadJson, androidKey, logicalId).then((enc) =>
          setDoc(doc(db!, 'relay', `${logicalId}_a`), {
            id: logicalId,
            senderUid: uid,
            recipientUid: pUid,
            type: msgType,
            encVersion: 'ecdh-v1',
            targetPlatform: 'android',
            senderEcdhPublicKey: enc.senderPublicKeySpkiBase64,
            ciphertext: enc.ciphertextBase64,
            mediaObjectPath,
            createdAt: now,
            expiresAt,
          })
        )
      );
    }

    if (activeEntries.length > 0) {
      for (const [devId, info] of activeEntries) {
        writePromises.push(
          encryptEcdhMessage(payloadJson, info.pubKey as string, logicalId).then((enc) =>
            setDoc(doc(db!, 'relay', `${logicalId}_w_${devId}`), {
              id: logicalId,
              senderUid: uid,
              recipientUid: pUid,
              type: msgType,
              encVersion: 'ecdh-v1',
              targetPlatform: 'web',
              targetDeviceId: devId,
              senderEcdhPublicKey: enc.senderPublicKeySpkiBase64,
              ciphertext: enc.ciphertextBase64,
              mediaObjectPath,
              createdAt: now,
              expiresAt,
            })
          )
        );
      }
    } else if (webKey) {
      writePromises.push(
        encryptEcdhMessage(payloadJson, webKey, logicalId).then((enc) =>
          setDoc(doc(db!, 'relay', `${logicalId}_w`), {
            id: logicalId,
            senderUid: uid,
            recipientUid: pUid,
            type: msgType,
            encVersion: 'ecdh-v1',
            targetPlatform: 'web',
            senderEcdhPublicKey: enc.senderPublicKeySpkiBase64,
            ciphertext: enc.ciphertextBase64,
            mediaObjectPath,
            createdAt: now,
            expiresAt,
          })
        )
      );
    }

    if (writePromises.length === 0) {
      return {
        ok: false,
        reason: 'Partner encryption key not found. Ask partner to open ChatMate once.',
      };
    }

    const results = await Promise.allSettled(writePromises);
    const succeeded = results.some((r) => r.status === 'fulfilled');
    const failed = results.filter((r): r is PromiseRejectedResult => r.status === 'rejected');
    if (failed.length > 0) {
      console.error('[ChatMate] Relay write error(s):', failed.map((f) => f.reason));
    }
      // Record relay write count for daily quota tracker
      const sentCount = results.filter((r) => r.status === 'fulfilled').length;
      if (sentCount > 0) recordFirestoreWrites(sentCount);
      if (succeeded) {
      // Only fan out relay self-sync copies when Option B Cloud History is NOT enabled
      // (when Cloud History IS enabled, `history/{id}` already syncs ALL devices in 1 write!)
      if (historyKey) return { ok: true };
      // Best-effort E2EE self-sync to our own other active devices (never blocks partner delivery)
      const myDeviceId = getWebDeviceId();
      const selfWrites: Promise<unknown>[] = [];
      const ownAndroidKey = myDeviceKeysRef.current.ecdhPublicKey;
      if (ownAndroidKey) {
        selfWrites.push(
          encryptEcdhMessage(payloadJson, ownAndroidKey, logicalId).then((enc) =>
            setDoc(doc(db!, 'relay', `${logicalId}_self_a`), {
              id: logicalId,
              senderUid: uid,
              recipientUid: uid,
              type: msgType,
              encVersion: 'ecdh-v1',
              isSelfSync: true,
              targetPlatform: 'android',
              senderEcdhPublicKey: enc.senderPublicKeySpkiBase64,
              ciphertext: enc.ciphertextBase64,
              mediaObjectPath,
              createdAt: now,
              expiresAt,
            })
          )
        );
      }

      const ownOtherWeb = Object.entries(myDeviceKeysRef.current.webDevices || {})
        .filter(
          ([devId, info]) =>
            devId !== myDeviceId &&
            Boolean(info?.pubKey) &&
            (!info?.updatedAt || Number(info.updatedAt) >= cutoff)
        )
        .sort((a, b) => Number(b[1]?.updatedAt || 0) - Number(a[1]?.updatedAt || 0))
        .slice(0, 2);

      for (const [devId, info] of ownOtherWeb) {
        selfWrites.push(
          encryptEcdhMessage(payloadJson, info.pubKey as string, logicalId).then((enc) =>
            setDoc(doc(db!, 'relay', `${logicalId}_self_w_${devId}`), {
              id: logicalId,
              senderUid: uid,
              recipientUid: uid,
              type: msgType,
              encVersion: 'ecdh-v1',
              isSelfSync: true,
              targetPlatform: 'web',
              targetDeviceId: devId,
              senderEcdhPublicKey: enc.senderPublicKeySpkiBase64,
              ciphertext: enc.ciphertextBase64,
              mediaObjectPath,
              createdAt: now,
              expiresAt,
            })
          )
        );
      }
      if (selfWrites.length > 0) {
        void Promise.allSettled(selfWrites).then((res) => {
          const selfFailed = res.filter((r): r is PromiseRejectedResult => r.status === 'rejected');
          if (selfFailed.length > 0) {
            console.warn('[ChatMate] Self-sync write failed (check Firestore rules):', selfFailed.map((f) => f.reason));
          }
        });
      }
      return { ok: true };
    }
    const firstErr = failed[0]?.reason;
    const errText = firstErr instanceof Error ? firstErr.message : String(firstErr || 'Unknown error');
    return { ok: false, reason: `Send failed: ${errText}` };
  }, [uid, partnerPresence]);

  // Option B: Incremental E2EE Cloud History sync listener (skipped once Cloudflare D1 is active!)
  useEffect(() => {
    if (!uid || !db || !historyKey || isDemoMode || cfD1Ready) return;
    const firestoreDb = db;
    let cancelled = false;
    const lastSync = getLastHistorySyncMs();

    const historyQuery =
      lastSync > 0
        ? query(collection(firestoreDb, 'history'), where('updatedAt', '>', lastSync), orderBy('updatedAt', 'asc'), limit(300))
        : query(collection(firestoreDb, 'history'), orderBy('updatedAt', 'desc'), limit(200));

    const unsubHistory = onSnapshot(historyQuery, async (snap) => {
      const changes = snap.docChanges().filter((c) => c.type === 'added' || c.type === 'modified');
      if (changes.length === 0 || cancelled) return;
      recordFirestoreReads(changes.length);

      let maxUpdated = lastSync;
      const toPut: StoredMessage[] = [];
      for (const ch of changes) {
        const docId = ch.doc.id;
        if (docId === HISTORY_CANARY_ID || docId === HISTORY_ARCHIVE_ID) continue;
        const data = ch.doc.data();
        const updatedAt = Number(data.updatedAt || data.createdAt || 0);
        if (updatedAt > maxUpdated) maxUpdated = updatedAt;

        const isDeleted = Boolean(data.isDeleted);
        if (isDeleted) {
          await markMessageDeleted(docId).catch(() => undefined);
          toPut.push({
            id: docId,
            senderUid: String(data.senderUid || ''),
            type: (data.type as StoredMessage['type']) || 'TEXT',
            timestamp: Number(data.createdAt || updatedAt || Date.now()),
            status: 'DELETED',
            isDeleted: true,
            expiresAt: Number(data.createdAt || Date.now()) + 7 * 24 * 60 * 60 * 1000,
            text: '',
          });
          continue;
        }

        const ct = String(data.ciphertext || '');
        if (!ct) continue;
        try {
          const plainJson = await decryptHistoryPayload(ct, docId, historyKey);
          const payload = JSON.parse(plainJson) as {
            t?: string;
            body?: string;
            fn?: string;
            mt?: string;
            sz?: number;
            dur?: number;
            rt?: ReplyReference;
          };
          const createdAt = Number(data.createdAt || updatedAt || Date.now());
          toPut.push({
            id: docId,
            senderUid: String(data.senderUid || ''),
            type: (payload.t as StoredMessage['type']) || 'TEXT',
            timestamp: createdAt,
            status: String(data.senderUid || '') === uid ? 'SENT' : 'SEEN',
            isDeleted: false,
            expiresAt: createdAt + 7 * 24 * 60 * 60 * 1000,
            text: payload.body || '',
            fileName: payload.fn,
            mimeType: payload.mt,
            sizeBytes: payload.sz,
            durationMs: payload.dur,
            replyTo: payload.rt,
          });
        } catch {
          // Skip doc encrypted with a different passphrase
        }
      }

      if (toPut.length > 0 && !cancelled) {
        await putMessages(toPut).catch(() => undefined);
        setMessages((prev) => {
          const map = new Map(prev.map((m) => [m.id, m]));
          for (const item of toPut) {
            const existing = map.get(item.id);
            if (!existing || item.isDeleted) {
              map.set(item.id, existing?.mediaDataUrl && !item.isDeleted ? { ...item, mediaDataUrl: existing.mediaDataUrl, thumbnailBase64: existing.thumbnailBase64 } : item);
            }
          }
          return Array.from(map.values()).sort((a, b) => a.timestamp - b.timestamp);
        });
      }
      if (maxUpdated > lastSync) setLastHistorySyncMs(maxUpdated);
    });

    return () => {
      cancelled = true;
      unsubHistory();
    };
  }, [uid, historyKey, isDemoMode, cfD1Ready]);

  const writeSingleHistoryDoc = useCallback(async (
    msg: StoredMessage,
    payloadJson: string
  ): Promise<boolean> => {
    if (!uid || !historyKey || isDemoMode) return false;
    try {
      const ct = await encryptHistoryPayload(payloadJson, msg.id, historyKey);
      if (cfD1Ready) {
        const token = await auth?.currentUser?.getIdToken(false);
        if (token) {
          await cfSendMessage({
            id: msg.id,
            senderUid: msg.senderUid,
            type: msg.type,
            createdAt: msg.timestamp,
            ciphertext: ct,
          }, token);
          return true;
        }
      }
      if (!db) return false;
      await setDoc(doc(db, 'history', msg.id), {
        id: msg.id,
        senderUid: msg.senderUid,
        type: msg.type,
        createdAt: msg.timestamp,
        updatedAt: Date.now(),
        isDeleted: msg.isDeleted,
        ciphertext: ct,
      });
      recordFirestoreWrites(1);
      return true;
    } catch (err) {
      const msg = err instanceof Error ? err.message : String(err);
      console.warn('[ChatMate] Cloud message write failed:', err);
      if (cfD1Ready) reportSendError(`Cloudflare D1 send failed: ${msg}`);
      return false;
    }
  }, [uid, historyKey, isDemoMode, cfD1Ready, reportSendError]);

  const uploadMessagesToR2Archive = useCallback(async (
    list: StoredMessage[],
    onProgress?: (label: string) => void
  ): Promise<{ count: number; bytes: number }> => {
    if (!uid || !db || !historyKey || isDemoMode) {
      throw new Error('Enable Cloud History Sync passphrase first.');
    }
    if (!isR2Configured()) {
      throw new Error('Cloudflare R2 is not configured (add VITE_R2_WORKER_URL).');
    }
    const pUid = partnerUidFor(uid);
    const allowedSenders = new Set([uid, pUid].filter(Boolean) as string[]);
    const items = list
      .filter((m) => !m.isDeleted && allowedSenders.has(m.senderUid))
      .sort((a, b) => a.timestamp - b.timestamp);
    if (items.length === 0) throw new Error('No messages to archive.');

    onProgress?.(`Compressing ${items.length.toLocaleString()} messages…`);
    const compact = items.map((m) => {
      const rec: Record<string, unknown> = {
        id: m.id,
        s: m.senderUid,
        ts: m.timestamp,
        t: m.type,
      };
      if (m.text) rec.body = m.text;
      if (m.fileName) rec.fn = m.fileName;
      if (m.mimeType) rec.mt = m.mimeType;
      if (m.sizeBytes) rec.sz = m.sizeBytes;
      if (m.durationMs) rec.dur = m.durationMs;
      if (m.replyTo) rec.rt = m.replyTo;
      return rec;
    });

    const archiveId = `${Date.now()}_${Math.random().toString(36).slice(2, 8)}`;
    const objectPath = `${uid}/archive_${archiveId}.enc`;
    const encryptedBytes = await encryptArchiveBytes(JSON.stringify(compact), archiveId, historyKey);
    if (encryptedBytes.byteLength > 24 * 1024 * 1024) {
      throw new Error('Archive exceeds 24 MB single-file limit — split into smaller folders.');
    }

    const token = await auth?.currentUser?.getIdToken(false);
    if (!token) throw new Error('Auth token unavailable. Sign in again.');

    onProgress?.(`Uploading ${(encryptedBytes.byteLength / 1024 / 1024).toFixed(2)} MB to R2…`);
    await uploadEncryptedMedia(objectPath, encryptedBytes, token, (frac) => {
      onProgress?.(`Uploading to R2… ${Math.round(frac * 100)}%`);
    });

    // Read existing archive list and append new archive pointer (Cloudflare D1 when ready, else Firestore)
    onProgress?.('Updating encrypted archive pointer…');
    let existingCt = '';
    if (cfD1Ready) {
      const meta = await cfGetMeta(HISTORY_ARCHIVE_ID, token).catch(() => ({ exists: false, value: '' }));
      existingCt = meta.value || '';
    } else if (db) {
      const existingSnap = await getDoc(doc(db, 'history', HISTORY_ARCHIVE_ID));
      recordFirestoreReads(1);
      existingCt = existingSnap.exists() ? String(existingSnap.data().ciphertext || '') : '';
    }
    let archives: Array<{ archiveId: string; objectPath: string; count: number; createdAt: number }> = [];
    if (existingCt) {
      try {
        const parsed = JSON.parse(await decryptHistoryPayload(existingCt, HISTORY_ARCHIVE_ID, historyKey)) as {
          archives?: typeof archives;
        };
        if (Array.isArray(parsed.archives)) archives = parsed.archives;
      } catch {
        // Keep fresh list if old pointer was unreadable
      }
    }
    const now = Date.now();
    archives.push({ archiveId, objectPath, count: items.length, createdAt: now });
    if (archives.length > 50) archives = archives.slice(archives.length - 50);

    const ptrCt = await encryptHistoryPayload(JSON.stringify({ archives }), HISTORY_ARCHIVE_ID, historyKey);
    if (cfD1Ready) {
      await cfPutMeta(HISTORY_ARCHIVE_ID, ptrCt, token);
    } else if (db) {
      await setDoc(doc(db, 'history', HISTORY_ARCHIVE_ID), {
        id: HISTORY_ARCHIVE_ID,
        senderUid: uid,
        type: 'ARCHIVE',
        createdAt: now,
        updatedAt: now,
        isDeleted: false,
        ciphertext: ptrCt,
      });
      recordFirestoreWrites(1);
    }
    return { count: items.length, bytes: encryptedBytes.byteLength };
  }, [uid, historyKey, isDemoMode, cfD1Ready]);

  const restoreMessagesFromR2Archive = useCallback(async (
    onProgress?: (label: string) => void,
    overrideKey?: string,
    allowMissing?: boolean
  ): Promise<number> => {
    const activeKey = overrideKey || historyKey;
    if (!uid || !activeKey || isDemoMode) {
      throw new Error('Enable Cloud History Sync passphrase first.');
    }
    if (!isR2Configured()) {
      if (allowMissing) return 0;
      throw new Error('Cloudflare R2 is not configured (add VITE_R2_WORKER_URL).');
    }
    const token = await auth?.currentUser?.getIdToken(false);
    if (!token) throw new Error('Auth token unavailable. Sign in again.');

    onProgress?.('Reading archive index…');
    let ct = '';
    if (cfD1Ready) {
      const meta = await cfGetMeta(HISTORY_ARCHIVE_ID, token).catch(() => ({ exists: false, value: '' }));
      ct = meta.value || '';
    } else if (db) {
      const archSnap = await getDoc(doc(db, 'history', HISTORY_ARCHIVE_ID));
      recordFirestoreReads(1);
      ct = archSnap.exists() ? String(archSnap.data().ciphertext || '') : '';
    }
    if (!ct) {
      if (allowMissing) return 0;
      throw new Error('No R2 history archive found yet.');
    }
    const parsed = JSON.parse(await decryptHistoryPayload(ct, HISTORY_ARCHIVE_ID, activeKey)) as {
      archives?: Array<{ archiveId: string; objectPath: string; count: number; createdAt: number }>;
    };
    const archives = Array.isArray(parsed.archives) ? parsed.archives : [];
    if (archives.length === 0) {
      if (allowMissing) return 0;
      throw new Error('R2 history archive list is empty.');
    }

    const expiresAt = Date.now() + 7 * 24 * 60 * 60 * 1000;
    let totalRestored = 0;
    for (let idx = 0; idx < archives.length; idx++) {
      const entry = archives[idx];
      onProgress?.(`Downloading archive ${idx + 1}/${archives.length} from R2…`);
      const encBytes = await downloadEncryptedMedia(entry.objectPath, token);
      onProgress?.(`Decrypting archive ${idx + 1}/${archives.length}…`);
      const jsonText = await decryptArchiveBytes(encBytes, entry.archiveId, activeKey);
      const rows = JSON.parse(jsonText) as Array<Record<string, unknown>>;
      const converted: StoredMessage[] = [];
      for (const r of rows) {
        const id = String(r.id || '');
        const s = String(r.s || '');
        const ts = Number(r.ts || 0);
        if (!id || !s || !ts) continue;
        converted.push({
          id,
          senderUid: s,
          type: (String(r.t || 'TEXT') as StoredMessage['type']),
          timestamp: ts,
          status: s === uid ? 'SENT' : 'SEEN',
          isDeleted: false,
          expiresAt,
          text: typeof r.body === 'string' ? r.body : '',
          fileName: typeof r.fn === 'string' ? r.fn : undefined,
          mimeType: typeof r.mt === 'string' ? r.mt : undefined,
          sizeBytes: typeof r.sz === 'number' ? r.sz : undefined,
          durationMs: typeof r.dur === 'number' ? r.dur : undefined,
          replyTo: r.rt as ReplyReference | undefined,
        });
      }
      if (converted.length > 0) {
        // Chunk writes into IndexedDB for smooth memory usage on 100k+ messages
        for (let k = 0; k < converted.length; k += 2000) {
          await putMessages(converted.slice(k, k + 2000));
        }
        totalRestored += converted.length;
      }
    }
    setMessages(await getAllMessages());
    return totalRestored;
  }, [uid, historyKey, isDemoMode, cfD1Ready]);

  const handleQrLinked = useCallback(async (
    linkedUid: string,
    customToken: string,
    historyKeyBase64: string | null,
    syncCtx?: { sessionId: string; androidEcdhPubKey: string; privateKey: CryptoKey }
  ) => {
    if (!auth) throw new Error('Firebase Web config is missing.');
    if (!isAllowedUser(linkedUid)) {
      throw new Error('This account is not authorized for ChatMate.');
    }
    setLoginError(null);
    const cred = await signInWithCustomToken(auth, customToken);
    if (syncCtx?.androidEcdhPubKey) {
      // WhatsApp-style one-time initial chat push from Phone -> PC (deleted from R2 immediately after!)
      void cred.user.getIdToken(false).then(async (token) => {
        const rows = await fetchAndDecryptQrHistorySnapshot(
          syncCtx.sessionId,
          syncCtx.privateKey,
          syncCtx.androidEcdhPubKey,
          token
        );
        if (rows.length === 0) return;
        const expiresAt = Date.now() + 7 * 86400_000;
        const converted: StoredMessage[] = rows
          .map((r) => {
            const id = String(r.id || '');
            const s = String(r.s || '');
            const ts = Number(r.ts || 0);
            if (!id || !s || !ts) return null;
            return {
              id,
              senderUid: s,
              type: (String(r.t || 'TEXT') as StoredMessage['type']),
              timestamp: ts,
              status: s === linkedUid ? 'SENT' : 'SEEN',
              isDeleted: false,
              expiresAt,
              text: typeof r.body === 'string' ? r.body : '',
              fileName: typeof r.fn === 'string' ? r.fn : undefined,
              mimeType: typeof r.mt === 'string' ? r.mt : undefined,
              sizeBytes: typeof r.sz === 'number' ? r.sz : undefined,
              durationMs: typeof r.dur === 'number' ? r.dur : undefined,
              replyTo: r.rt as ReplyReference | undefined,
            } as StoredMessage;
          })
          .filter(Boolean) as StoredMessage[];
        if (converted.length > 0) {
          await putMessages(converted);
          setMessages(await getAllMessages());
        }
      }).catch(() => undefined);
    }
    if (historyKeyBase64) {
      saveHistoryKeyBase64(historyKeyBase64);
      resetLastHistorySyncMs();
      setHistoryKey(historyKeyBase64);
      setRestorePromptDismissed(true);
      setShowRestorePrompt(false);
    }
  }, []);

  const uploadMessagesToHistoryBatch = useCallback(async (
    list: StoredMessage[],
    onProgress?: (done: number, total: number) => void,
    overrideKey?: string
  ): Promise<number> => {
    const activeKey = overrideKey || historyKey;
    const pUid = uid ? partnerUidFor(uid) : null;
    if (!uid || (!db && !cfD1Ready) || !activeKey || isDemoMode) {
      throw new Error('Enable Cloud History Sync passphrase first.');
    }
    const allowedSenders = new Set([uid, pUid].filter(Boolean) as string[]);
    const items = list.filter((m) => !m.isDeleted);
    const total = items.length;
    const CHUNK = 400;
    const MAX_CT_LEN = 850_000;
    const UPLOADED_KEY = `chatmate_history_uploaded_ids_${uid}`;

    const uploadedSet = new Set<string>();
    try {
      const raw = localStorage.getItem(UPLOADED_KEY);
      if (raw) {
        const arr = JSON.parse(raw);
        if (Array.isArray(arr)) for (const id of arr) if (typeof id === 'string') uploadedSet.add(id);
      }
    } catch {
      // Ignore corrupt cache
    }
    const persistUploadedSet = () => {
      try {
        localStorage.setItem(UPLOADED_KEY, JSON.stringify(Array.from(uploadedSet)));
      } catch {
        // Ignore storage quota overflow on massive histories
      }
    };

    let processed = 0;
    let newlyUploaded = 0;
    let skipped = 0;
    const pending: StoredMessage[] = [];
    for (const m of items) {
      if (uploadedSet.has(m.id)) {
        processed++;
      } else {
        pending.push(m);
      }
    }
    if (processed > 0) {
      onProgress?.(processed, total);
    }

    for (let i = 0; i < pending.length; i += CHUNK) {
      const slice = pending.slice(i, i + CHUNK);
      const batchIds: string[] = [];
      let maxCtLen = 0;
      let badSenderCount = 0;

      if (cfD1Ready) {
        const token = await auth?.currentUser?.getIdToken(false);
        if (!token) throw new Error('Auth token unavailable.');
        const cfPayload: Array<{ id: string; senderUid: string; type: string; createdAt: number; ciphertext: string }> = [];
        for (const m of slice) {
          if (!allowedSenders.has(m.senderUid) || !m.id || m.id.includes('/')) {
            badSenderCount++;
            skipped++;
            processed++;
            continue;
          }
          const payloadObj: Record<string, unknown> = { t: m.type };
          if (m.text) payloadObj.body = m.text;
          if (m.fileName) payloadObj.fn = m.fileName;
          if (m.mimeType) payloadObj.mt = m.mimeType;
          if (m.sizeBytes) payloadObj.sz = m.sizeBytes;
          if (m.durationMs) payloadObj.dur = m.durationMs;
          if (m.replyTo) payloadObj.rt = m.replyTo;
          const ct = await encryptHistoryPayload(JSON.stringify(payloadObj), m.id, activeKey);
          if (ct.length > maxCtLen) maxCtLen = ct.length;
          if (ct.length >= MAX_CT_LEN) {
            skipped++;
            processed++;
            continue;
          }
          cfPayload.push({ id: m.id, senderUid: m.senderUid, type: m.type, createdAt: m.timestamp, ciphertext: ct });
          batchIds.push(m.id);
        }
        if (cfPayload.length > 0) {
          await cfSendBatch(cfPayload, token);
          for (const id of batchIds) uploadedSet.add(id);
          persistUploadedSet();
          newlyUploaded += batchIds.length;
          processed += batchIds.length;
        }
        onProgress?.(processed, total);
        continue;
      }

      if (!db) throw new Error('Database not initialized.');
      const batch = writeBatch(db);
      for (const m of slice) {
        if (!allowedSenders.has(m.senderUid) || !m.id || m.id.includes('/')) {
          badSenderCount++;
          skipped++;
          processed++;
          continue;
        }
        const payloadObj: Record<string, unknown> = { t: m.type };
        if (m.text) payloadObj.body = m.text;
        if (m.fileName) payloadObj.fn = m.fileName;
        if (m.mimeType) payloadObj.mt = m.mimeType;
        if (m.sizeBytes) payloadObj.sz = m.sizeBytes;
        if (m.durationMs) payloadObj.dur = m.durationMs;
        if (m.replyTo) payloadObj.rt = m.replyTo;
        const ct = await encryptHistoryPayload(JSON.stringify(payloadObj), m.id, activeKey);
        if (ct.length > maxCtLen) maxCtLen = ct.length;
        if (ct.length >= MAX_CT_LEN) {
          skipped++;
          processed++;
          continue;
        }
        batch.set(doc(db, 'history', m.id), {
          id: m.id,
          senderUid: m.senderUid,
          type: m.type,
          createdAt: m.timestamp,
          updatedAt: Date.now(),
          isDeleted: false,
          ciphertext: ct,
        });
        batchIds.push(m.id);
      }

      if (batchIds.length > 0) {
        try {
          await batch.commit();
        } catch (err) {
          persistUploadedSet();
          const code = (err as { code?: string })?.code || 'unknown';
          const msg = err instanceof Error ? err.message : String(err);
          throw new Error(
            `Stopped at ${processed}/${total} (${code}): ${msg} [batch=${batchIds.length}, maxCt=${maxCtLen}B, skipped=${badSenderCount}]`
          );
        }
        recordFirestoreWrites(batchIds.length);
        for (const id of batchIds) uploadedSet.add(id);
        persistUploadedSet();
        newlyUploaded += batchIds.length;
        processed += batchIds.length;
      }
      onProgress?.(processed, total);
    }
    return newlyUploaded;
  }, [uid, historyKey, isDemoMode, cfD1Ready]);

  const enableHistorySyncWithPassphrase = useCallback(async (passphrase: string): Promise<string> => {
    const pUid = uid ? partnerUidFor(uid) : null;
    if (!uid || !pUid) throw new Error('Sign in first.');
    const derived = await deriveHistoryKeyBase64(passphrase, uid, pUid);
    if (cfD1Ready) {
      const token = await auth?.currentUser?.getIdToken(false);
      if (!token) throw new Error('Auth token unavailable.');
      const meta = await cfGetMeta(HISTORY_CANARY_ID, token);
      if (meta.exists && meta.value) {
        try {
          const plain = await decryptHistoryPayload(meta.value, HISTORY_CANARY_ID, derived);
          if (plain !== HISTORY_CANARY_TEXT) throw new Error('Mismatch');
        } catch {
          throw new Error('Wrong Sync Passphrase — does not match existing cloud history.');
        }
      } else {
        const ct = await encryptHistoryPayload(HISTORY_CANARY_TEXT, HISTORY_CANARY_ID, derived);
        await cfPutMeta(HISTORY_CANARY_ID, ct, token);
      }
      saveHistoryKeyBase64(derived);
      resetLastHistorySyncMs();
      localStorage.removeItem('chatmate_cf_last_sync_ms');
      setHistoryKey(derived);
      setShowRestorePrompt(false);
      showStatus('Cloudflare D1 Sync enabled! Syncing encrypted messages…');
      return derived;
    }
    if (!db) throw new Error('Firebase is not initialized.');
    const metaRef = doc(db, 'history', HISTORY_CANARY_ID);
    const metaSnap = await getDoc(metaRef);
    recordFirestoreReads(1);
    if (metaSnap.exists()) {
      const ct = String(metaSnap.data().ciphertext || '');
      try {
        const plain = await decryptHistoryPayload(ct, HISTORY_CANARY_ID, derived);
        if (plain !== HISTORY_CANARY_TEXT) throw new Error('Mismatch');
      } catch {
        throw new Error('Wrong Sync Passphrase — does not match existing cloud history.');
      }
    } else {
      const ct = await encryptHistoryPayload(HISTORY_CANARY_TEXT, HISTORY_CANARY_ID, derived);
      await setDoc(metaRef, {
        id: HISTORY_CANARY_ID,
        senderUid: uid,
        type: 'META',
        createdAt: Date.now(),
        updatedAt: Date.now(),
        isDeleted: false,
        ciphertext: ct,
      });
      recordFirestoreWrites(1);
    }
    saveHistoryKeyBase64(derived);
    resetLastHistorySyncMs();
    setHistoryKey(derived);
    setShowRestorePrompt(false);
    showStatus('Cloud History Sync enabled! Syncing encrypted messages in the background…');
    return derived;
  }, [uid, cfD1Ready]);

  // Auto-prompt for Sync Passphrase only in legacy mode (WhatsApp relay mode needs NO passphrase!)
  useEffect(() => {
    if (!uid || historyKey || isDemoMode || restorePromptDismissed || cfRelayReady) return;
    let cancelled = false;
    void (async () => {
      try {
        if (cfD1Ready) {
          if (!cancelled) setShowRestorePrompt(true);
          return;
        }
        if (!db) return;
        const snap = await getDoc(doc(db, 'history', HISTORY_CANARY_ID));
        recordFirestoreReads(1);
        if (!cancelled && snap.exists()) {
          setShowRestorePrompt(true);
        }
      } catch {
        // Ignore offline/rule errors silently
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [uid, historyKey, isDemoMode, restorePromptDismissed, cfD1Ready]);

  const handleSendMedia = async (media: PreparedWebMedia, replyTo?: ReplyReference) => {
    if (!uid) return;
    const now = Date.now();
    const expiresAt = now + 7 * 24 * 60 * 60 * 1000;
    const logicalId = crypto.randomUUID();

    if (isDemoMode || !isSupabaseConfigured() || !auth?.currentUser) {
      const localMsg: StoredMessage = {
        id: logicalId,
        senderUid: uid,
        type: media.type,
        timestamp: now,
        status: isDemoMode ? 'SEEN' : 'PENDING',
        isDeleted: false,
        expiresAt,
        text: '',
        fileName: media.fileName,
        mimeType: media.mimeType,
        sizeBytes: media.sizeBytes,
        durationMs: media.durationMs,
        thumbnailBase64: media.thumbnailBase64,
        mediaDataUrl: media.dataUrl,
        replyTo,
      };
      if (!isDemoMode) await putMessage(localMsg);
      setMessages((prev) => [...prev, localMsg]);
      return;
    }

    if (cfD1Ready && !cfRelayReady && !historyKey) {
      setRestorePromptDismissed(false);
      setShowRestorePrompt(true);
      reportSendError('Enter your Sync Passphrase to send & receive media via Cloudflare D1.');
      return;
    }

    const objectPath = `${uid}/${logicalId}.enc`;
    const localMsg: StoredMessage = {
      id: logicalId,
      senderUid: uid,
      type: media.type,
      timestamp: now,
      status: 'UPLOADING',
      uploadProgress: 0.05,
      isDeleted: false,
      expiresAt,
      text: '',
      fileName: media.fileName,
      mimeType: media.mimeType,
      sizeBytes: media.sizeBytes,
      durationMs: media.durationMs,
      thumbnailBase64: media.thumbnailBase64,
      mediaDataUrl: media.dataUrl,
      mediaObjectPath: objectPath,
      replyTo,
    };
    await putMessage(localMsg);
    setMessages((prev) => [...prev, localMsg]);

    try {
      const { encryptedBytes, mediaKeyBase64 } = await encryptMediaBytes(media.bytes, logicalId);
      const idToken = await auth.currentUser.getIdToken(false);
      await uploadEncryptedMedia(objectPath, encryptedBytes, idToken, (fraction) => {
        setMessages((prev) =>
          prev.map((m) => (m.id === logicalId ? { ...m, uploadProgress: fraction } : m))
        );
      });

      const payloadJson = JSON.stringify({
        t: media.type,
        fn: media.fileName,
        mt: media.mimeType,
        sz: media.sizeBytes,
        dur: media.durationMs,
        mp: objectPath,
        mk: mediaKeyBase64,
        ...(media.thumbnailBase64 ? { th: media.thumbnailBase64 } : {}),
        ...(replyTo ? { rt: replyTo } : {}),
      });

      if (cfRelayReady) {
        const pUid = partnerUidFor(uid);
        if (pUid) {
          if (cfPartnerDevicesRef.current.length === 0) {
            const devs = await cfGetDevices(idToken).catch(() => null);
            if (devs) {
              cfSelfDevicesRef.current = devs.self;
              cfPartnerDevicesRef.current = devs.partner;
              lastCfDevicesFetchRef.current = Date.now();
            }
          }
          const myDevId = `web:${getWebDeviceId()}`;
          const partnerTargets = cfPartnerDevicesRef.current;
          const ownOtherTargets = cfSelfDevicesRef.current.filter((d) => d.deviceId !== myDevId);
          if (partnerTargets.length === 0 && ownOtherTargets.length === 0) {
            reportSendError('Waiting for partner to open ChatMate once (auto-registers device key).');
            const pendingMsg: StoredMessage = { ...localMsg, status: 'PENDING', uploadProgress: 1 };
            await putMessage(pendingMsg);
            setMessages((prev) => prev.map((m) => (m.id === logicalId ? pendingMsg : m)));
            return;
          }
          const envelopes: Array<{
            id: string;
            logicalId: string;
            recipientUid: string;
            targetDeviceId: string;
            isSelfSync?: boolean;
            type: string;
            senderPubKey: string;
            ciphertext: string;
            mediaObjectPath?: string;
            createdAt: number;
            expiresAt: number;
          }> = [];
          for (const d of partnerTargets) {
            const enc = await encryptEcdhMessage(payloadJson, d.pubKey, logicalId);
            envelopes.push({
              id: `${logicalId}_p_${d.deviceId}`,
              logicalId,
              recipientUid: pUid,
              targetDeviceId: d.deviceId,
              isSelfSync: false,
              type: media.type,
              senderPubKey: enc.senderPublicKeySpkiBase64,
              ciphertext: enc.ciphertextBase64,
              mediaObjectPath: objectPath,
              createdAt: now,
              expiresAt,
            });
          }
          for (const d of ownOtherTargets) {
            const enc = await encryptEcdhMessage(payloadJson, d.pubKey, logicalId);
            envelopes.push({
              id: `${logicalId}_s_${d.deviceId}`,
              logicalId,
              recipientUid: uid,
              targetDeviceId: d.deviceId,
              isSelfSync: true,
              type: media.type,
              senderPubKey: enc.senderPublicKeySpkiBase64,
              ciphertext: enc.ciphertextBase64,
              mediaObjectPath: objectPath,
              createdAt: now,
              expiresAt,
            });
          }
          await cfSendRelayEnvelopes(envelopes, idToken);
          const finalMsg: StoredMessage = { ...localMsg, status: 'SENT', uploadProgress: 1 };
          await putMessage(finalMsg);
          setMessages((prev) => prev.map((m) => (m.id === logicalId ? finalMsg : m)));
          return;
        }
      }

      const historyOk = await writeSingleHistoryDoc(
        localMsg,
        cfD1Ready
          ? payloadJson
          : JSON.stringify({
              t: media.type,
              fn: media.fileName,
              mt: media.mimeType,
              sz: media.sizeBytes,
              dur: media.durationMs,
              ...(replyTo ? { rt: replyTo } : {}),
            })
      );
      const result = cfD1Ready
        ? { ok: historyOk }
        : await dispatchRelayPayload(logicalId, media.type, payloadJson, now, expiresAt, objectPath);
      const finalMsg: StoredMessage = {
        ...localMsg,
        status: result.ok || historyOk ? 'SENT' : 'PENDING',
        uploadProgress: 1,
      };
      if (!result.ok && !historyOk && result.reason) reportSendError(result.reason);
      await putMessage(finalMsg);
      setMessages((prev) => prev.map((m) => (m.id === logicalId && m.status !== 'DELIVERED' && m.status !== 'SEEN' && m.status !== 'DELETED' ? finalMsg : m)));
    } catch {
      const failedMsg: StoredMessage = { ...localMsg, status: 'FAILED', uploadProgress: 0 };
      await putMessage(failedMsg);
      setMessages((prev) => prev.map((m) => (m.id === logicalId ? failedMsg : m)));
    }
  };

  const handleSendText = async (text: string, replyTo?: ReplyReference) => {
    if (!uid) return;
    typingActiveRef.current = false;
    const now = Date.now();
    const expiresAt = now + 7 * 24 * 60 * 60 * 1000;
    const logicalId = crypto.randomUUID();

    if (isDemoMode) {
      const demoMsg: StoredMessage = {
        id: logicalId,
        senderUid: uid,
        type: 'TEXT',
        timestamp: now,
        status: 'SEEN',
        isDeleted: false,
        expiresAt,
        text,
        replyTo,
      };
      setMessages((prev) => [...prev, demoMsg]);
      return;
    }

    typingActiveRef.current = false;
    const msg: StoredMessage = {
      id: logicalId,
      senderUid: uid,
      type: 'TEXT',
      timestamp: now,
      status: 'PENDING',
      isDeleted: false,
      expiresAt,
      text,
      replyTo,
    };
    await putMessage(msg);
    setMessages((prev) => [...prev, msg]);

    const payloadJson = JSON.stringify({
      t: 'TEXT',
      body: text,
      ...(replyTo ? { rt: replyTo } : {}),
    });
    if (cfRelayReady) {
      try {
        const pUid = partnerUidFor(uid);
        const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
        if (!token || !pUid) {
          reportSendError('Auth token unavailable.');
          return;
        }
        if (cfPartnerDevicesRef.current.length === 0) {
          const devs = await cfGetDevices(token).catch(() => null);
          if (devs) {
            cfSelfDevicesRef.current = devs.self;
            cfPartnerDevicesRef.current = devs.partner;
            lastCfDevicesFetchRef.current = Date.now();
          }
        }
        const myDevId = `web:${getWebDeviceId()}`;
        const partnerTargets = cfPartnerDevicesRef.current;
        const ownOtherTargets = cfSelfDevicesRef.current.filter((d) => d.deviceId !== myDevId);
        if (partnerTargets.length === 0 && ownOtherTargets.length === 0) {
          reportSendError('Waiting for partner to open ChatMate once (auto-registers device key).');
          return;
        }
        const envelopes: Array<{
          id: string;
          logicalId: string;
          recipientUid: string;
          targetDeviceId: string;
          isSelfSync?: boolean;
          type: string;
          senderPubKey: string;
          ciphertext: string;
          mediaObjectPath?: string;
          createdAt: number;
          expiresAt: number;
        }> = [];
        for (const d of partnerTargets) {
          const enc = await encryptEcdhMessage(payloadJson, d.pubKey, logicalId);
          envelopes.push({
            id: `${logicalId}_p_${d.deviceId}`,
            logicalId,
            recipientUid: pUid,
            targetDeviceId: d.deviceId,
            isSelfSync: false,
            type: 'TEXT',
            senderPubKey: enc.senderPublicKeySpkiBase64,
            ciphertext: enc.ciphertextBase64,
            createdAt: now,
            expiresAt,
          });
        }
        for (const d of ownOtherTargets) {
          const enc = await encryptEcdhMessage(payloadJson, d.pubKey, logicalId);
          envelopes.push({
            id: `${logicalId}_s_${d.deviceId}`,
            logicalId,
            recipientUid: uid,
            targetDeviceId: d.deviceId,
            isSelfSync: true,
            type: 'TEXT',
            senderPubKey: enc.senderPublicKeySpkiBase64,
            ciphertext: enc.ciphertextBase64,
            createdAt: now,
            expiresAt,
          });
        }
        await cfSendRelayEnvelopes(envelopes, token);
        const sentMsg: StoredMessage = { ...msg, status: 'SENT' };
        await putMessage(sentMsg);
        setMessages((prev) => prev.map((m) => (m.id === logicalId && m.status === 'PENDING' ? sentMsg : m)));
      } catch (err) {
        reportSendError(err instanceof Error ? `Relay send failed: ${err.message}` : 'Relay send failed.');
      }
      return;
    }

    if (cfD1Ready && !cfRelayReady && !historyKey) {
      setRestorePromptDismissed(false);
      setShowRestorePrompt(true);
      reportSendError('Enter your Sync Passphrase to send & receive via Cloudflare D1.');
      return;
    }
    try {
      const historyOk = await writeSingleHistoryDoc(msg, payloadJson);
      const result = cfD1Ready
        ? { ok: historyOk }
        : await dispatchRelayPayload(logicalId, 'TEXT', payloadJson, now, expiresAt);
      if (result.ok || historyOk) {
        const sentMsg: StoredMessage = { ...msg, status: 'SENT' };
        await putMessage(sentMsg);
        setMessages((prev) =>
          prev.map((m) =>
            m.id === logicalId && m.status === 'PENDING' ? sentMsg : m
          )
        );
      } else if (result.reason) {
        reportSendError(result.reason);
      }
    } catch (err) {
      console.error('[ChatMate] Send text failed:', err);
      reportSendError(err instanceof Error ? `Send failed: ${err.message}` : 'Send failed.');
    }
  };

  const retryPendingMessage = useCallback(async (messageId: string, showFeedback = false) => {
    if (!uid || isDemoMode || inFlightPendingIdsRef.current.has(messageId)) return;
    const msg = messagesRef.current.find((m) => m.id === messageId);
    if (!msg || msg.senderUid !== uid || msg.isDeleted || msg.status !== 'PENDING' || msg.type !== 'TEXT') return;
    if (msg.expiresAt && Date.now() > msg.expiresAt) return;

    inFlightPendingIdsRef.current.add(messageId);
    try {
      const payloadJson = JSON.stringify({
        t: 'TEXT',
        body: msg.text,
        ...(msg.replyTo ? { rt: msg.replyTo } : {}),
      });
      const result = await dispatchRelayPayload(msg.id, 'TEXT', payloadJson, msg.timestamp, msg.expiresAt);
      if (result.ok) {
        const sentMsg: StoredMessage = { ...msg, status: 'SENT' };
        await putMessage(sentMsg);
        setMessages((prev) =>
          prev.map((m) => (m.id === msg.id && m.status === 'PENDING' ? sentMsg : m))
        );
      } else if (showFeedback && result.reason) {
        reportSendError(result.reason);
      }
    } catch (err) {
      if (showFeedback) {
        reportSendError(err instanceof Error ? `Retry failed: ${err.message}` : 'Retry failed.');
      }
    } finally {
      inFlightPendingIdsRef.current.delete(messageId);
    }
  }, [uid, isDemoMode, dispatchRelayPayload, reportSendError]);

  const retryPendingRef = useRef(retryPendingMessage);
  useEffect(() => {
    retryPendingRef.current = retryPendingMessage;
  }, [retryPendingMessage]);

  // Automatically mark incoming DELIVERED messages as SEEN when chat is visible & unlocked
  const sendSeenReceipts = useCallback(async () => {
    if (!uid || !db || isDemoMode || isLocked || settingsOpen) return;
    if (document.visibilityState !== 'visible') return;
    const pUid = partnerUidFor(uid);
    if (!pUid) return;
    const unseen = messagesRef.current.filter(
      (m) =>
        m.senderUid !== uid &&
        !m.isDeleted &&
        m.status === 'DELIVERED' &&
        !sentSeenIdsRef.current.has(m.id)
    );
    if (unseen.length === 0) return;

    const unseenIds = new Set(unseen.map((m) => m.id));
    unseen.forEach((m) => sentSeenIdsRef.current.add(m.id));
    setMessages((prev) =>
      prev.map((m) => (unseenIds.has(m.id) ? { ...m, status: 'SEEN' } : m))
    );
    const now = Date.now();
    const expiresAt = now + 7 * 24 * 60 * 60 * 1000;
    const updatedList = unseen.map((m) => ({ ...m, status: 'SEEN' as const }));
    await putMessages(updatedList).catch(() => undefined);
    // Batch all unseen message IDs into ONE request (Cloudflare D1 when ready, else Firestore)
    const ids = unseen.map((m) => m.id);
    if (cfRelayReady) {
      const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
      if (token) {
        const targets = cfPartnerDevicesRef.current.length > 0
          ? cfPartnerDevicesRef.current
          : [{ deviceId: 'android', platform: 'android' as const, pubKey: '', updatedAt: now }];
        await cfSendRelayEvents(
          targets.map((d) => ({
            id: crypto.randomUUID(),
            recipientUid: pUid,
            targetDeviceId: d.deviceId,
            eventType: 'SEEN' as const,
            messageIds: ids.slice(0, 200),
          })),
          token
        ).catch(() => undefined);
        return;
      }
    }
    if (cfD1Ready) {
      const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
      if (token) {
        await cfUpdateStatus(ids, 'SEEN', token).catch(() => undefined);
        return;
      }
    }
    if (!db) return;
    const eid = crypto.randomUUID();
    await setDoc(doc(db, 'events', eid), {
      id: eid,
      senderUid: uid,
      recipientUid: pUid,
      messageId: ids[0],
      messageIds: ids,
      eventType: 'SEEN',
      createdAt: now,
      expiresAt,
    }).then(() => recordFirestoreWrites(1)).catch(() => undefined);
  }, [uid, isDemoMode, isLocked, settingsOpen, cfD1Ready]);

  useEffect(() => {
    void sendSeenReceipts();
  }, [messages.length, isLocked, settingsOpen, sendSeenReceipts]);

  useEffect(() => {
    const onVisSeen = () => {
      if (document.visibilityState === 'visible') {
        void sendSeenReceipts();
      }
    };
    document.addEventListener('visibilitychange', onVisSeen);
    return () => document.removeEventListener('visibilitychange', onVisSeen);
  }, [sendSeenReceipts]);

  const hasPartnerKey = Boolean(
    partnerPresence.ecdhPublicKey ||
      partnerPresence.webEcdhPublicKey ||
      (partnerPresence.webDevices && Object.keys(partnerPresence.webDevices).length > 0)
  );

  // Auto-retry any outgoing PENDING text messages once loaded, when reconnecting, or when partner key arrives
  useEffect(() => {
    if (!uid || isDemoMode || !isOnline || !db || !messagesLoaded) return;
    const pending = messagesRef.current.filter(
      (m) =>
        m.senderUid === uid &&
        !m.isDeleted &&
        m.type === 'TEXT' &&
        m.status === 'PENDING' &&
        (!m.expiresAt || Date.now() <= m.expiresAt) &&
        !inFlightPendingIdsRef.current.has(m.id)
    );
    if (pending.length === 0) return;
    pending.forEach((m) => {
      void retryPendingRef.current(m.id, false);
    });
  }, [uid, isDemoMode, isOnline, hasPartnerKey, messagesLoaded]);

  const handleDeleteMessage = async (id: string) => {
    await markMessageDeleted(id);
    setMessages((prev) =>
      prev.map((m) => (m.id === id ? { ...m, isDeleted: true, status: 'DELETED', text: '' } : m))
    );
    const pUid = uid ? partnerUidFor(uid) : null;
    if (!uid || !db || !pUid) return;
    if (cfRelayReady) {
      const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
      if (token) {
        const myDevId = `web:${getWebDeviceId()}`;
        const partnerTargets = cfPartnerDevicesRef.current.length > 0
          ? cfPartnerDevicesRef.current
          : [{ deviceId: 'android', platform: 'android' as const, pubKey: '', updatedAt: Date.now() }];
        const ownOthers = cfSelfDevicesRef.current.filter((d) => d.deviceId !== myDevId);
        const evs = [
          ...partnerTargets.map((d) => ({
            id: crypto.randomUUID(),
            recipientUid: pUid,
            targetDeviceId: d.deviceId,
            eventType: 'DELETE' as const,
            messageIds: [id],
            isSelfSync: false,
          })),
          ...ownOthers.map((d) => ({
            id: crypto.randomUUID(),
            recipientUid: uid,
            targetDeviceId: d.deviceId,
            eventType: 'DELETE' as const,
            messageIds: [id],
            isSelfSync: true,
          })),
        ];
        await cfSendRelayEvents(evs, token).catch(() => undefined);
        return;
      }
    }
    if (cfD1Ready) {
      const token = await auth?.currentUser?.getIdToken(false).catch(() => null);
      if (token) {
        await cfDeleteMessage(id, token).catch(() => undefined);
        return;
      }
    }
    if (!db) return;
    if (historyKey) {
      void encryptHistoryPayload('{}', id, historyKey)
        .then((ct) =>
          setDoc(doc(db!, 'history', id), {
            id,
            senderUid: uid,
            type: 'TEXT',
            createdAt: Date.now(),
            updatedAt: Date.now(),
            isDeleted: true,
            ciphertext: ct,
          })
        )
        .then(() => recordFirestoreWrites(1))
        .catch(() => undefined);
    }
    await deleteDoc(doc(db, 'relay', `${id}_a`)).catch(() => undefined);
    await deleteDoc(doc(db, 'relay', `${id}_w`)).catch(() => undefined);
    await deleteDoc(doc(db, 'relay', `${id}_self_a`)).catch(() => undefined);
    const myDeviceId = getWebDeviceId();
    const now = Date.now();
    const cutoff = now - 30 * 24 * 60 * 60 * 1000;
    const expiresAt = now + 7 * 24 * 60 * 60 * 1000;
    const eventId = crypto.randomUUID();
    const deleteWrites: Promise<unknown>[] = [
      setDoc(doc(db, 'events', eventId), {
        id: eventId,
        senderUid: uid,
        recipientUid: pUid,
        messageId: id,
        eventType: 'DELETE',
        mediaObjectPath: '',
        createdAt: now,
        expiresAt,
      }),
    ];
    if (myDeviceKeysRef.current.ecdhPublicKey) {
      const selfA = crypto.randomUUID();
      deleteWrites.push(
        setDoc(doc(db, 'events', selfA), {
          id: selfA,
          senderUid: uid,
          recipientUid: uid,
          messageId: id,
          eventType: 'DELETE',
          isSelfSync: true,
          targetPlatform: 'android',
          mediaObjectPath: '',
          createdAt: now,
          expiresAt,
        })
      );
    }
    const ownOtherWeb = Object.entries(myDeviceKeysRef.current.webDevices || {})
      .filter(
        ([devId, info]) =>
          devId !== myDeviceId &&
          Boolean(info?.pubKey) &&
          (!info?.updatedAt || Number(info.updatedAt) >= cutoff)
      )
      .slice(0, 2);
    for (const [devId] of ownOtherWeb) {
      const selfW = crypto.randomUUID();
      deleteWrites.push(
        setDoc(doc(db, 'events', selfW), {
          id: selfW,
          senderUid: uid,
          recipientUid: uid,
          messageId: id,
          eventType: 'DELETE',
          isSelfSync: true,
          targetPlatform: 'web',
          targetDeviceId: devId,
          mediaObjectPath: '',
          createdAt: now,
          expiresAt,
        })
      );
    }
    await Promise.allSettled(deleteWrites);
  };

  const showStatus = (msg: string, isErr = false) => {
    setStatusMessage(msg);
    setStatusError(isErr);
  };

  const runSyncDiagnostics = useCallback(async () => {
    setCheckingDiagnostics(true);
    try {
      const items: SyncCheckItem[] = [];
      const now = Date.now();
      const cutoff = now - 30 * 24 * 60 * 60 * 1000;

      items.push({
        label: 'Internet',
        state: navigator.onLine ? 'ok' : 'error',
        detail: navigator.onLine ? 'Connected' : 'Offline',
      });

      if (isDemoMode) {
        items.push({
          label: 'Mode',
          state: 'warn',
          detail: 'Local Demo Preview (no Firebase)',
        });
        setSyncDiagnostics({ checkedAt: now, items });
        return;
      }

      const signedIn = Boolean(uid && auth?.currentUser && db);
      items.push({
        label: 'Firebase Auth',
        state: signedIn ? 'ok' : 'error',
        detail: signedIn ? 'Signed in & authorized' : 'Not connected',
      });

      const pUid = uid ? partnerUidFor(uid) : null;
      if (db && uid && pUid) {
        try {
          const [selfSnap, partnerSnap] = await Promise.all([
            getDoc(doc(db, 'users', uid)),
            getDoc(doc(db, 'users', pUid)),
          ]);

          const pData = partnerSnap.exists() ? partnerSnap.data() : {};
          const pAndroid = Boolean(pData.ecdhPublicKey || pData.publicKey);
          const pWebMap = (pData.webDevices as Record<string, { pubKey?: string; updatedAt?: number }>) || {};
          const pWebCount = Object.values(pWebMap).filter(
            (v) => Boolean(v?.pubKey) && (!v?.updatedAt || Number(v.updatedAt) >= cutoff)
          ).length;

          items.push({
            label: 'Partner Android Key',
            state: pData.ecdhPublicKey ? 'ok' : pAndroid ? 'warn' : 'error',
            detail: pData.ecdhPublicKey
              ? 'Ready (Web ↔ Android)'
              : pAndroid
                ? 'Old app key only — update app'
                : 'Missing — ask partner to open app',
          });
          items.push({
            label: 'Partner Web Browsers',
            state: pWebCount > 0 || pData.webEcdhPublicKey ? 'ok' : 'warn',
            detail: pWebCount > 0 ? `${pWebCount} active device(s)` : pData.webEcdhPublicKey ? '1 legacy browser' : 'None yet',
          });

          const sData = selfSnap.exists() ? selfSnap.data() : {};
          const sWebMap = (sData.webDevices as Record<string, { pubKey?: string; updatedAt?: number }>) || {};
          const sWebCount = Object.values(sWebMap).filter(
            (v) => Boolean(v?.pubKey) && (!v?.updatedAt || Number(v.updatedAt) >= cutoff)
          ).length;
          items.push({
            label: 'Self-Sync Devices',
            state: sData.ecdhPublicKey || sWebCount > 1 ? 'ok' : 'warn',
            detail: `${sData.ecdhPublicKey ? 'Android OK' : 'No Android'} · ${sWebCount} Web`,
          });
        } catch (err) {
          items.push({
            label: 'Firestore Users',
            state: 'error',
            detail: err instanceof Error ? err.message : 'Read failed',
          });
        }

        try {
          await getDoc(doc(db, 'appConfig', 'update'));
          items.push({
            label: 'Firestore Rules (appConfig)',
            state: 'ok',
            detail: 'Readable (rules updated)',
          });
        } catch (err) {
          const msg = err instanceof Error ? err.message : 'Read denied';
          items.push({
            label: 'Firestore Rules (appConfig)',
            state: 'warn',
            detail: msg.includes('permission') ? 'PERMISSION_DENIED — update rules' : msg,
          });
        }
      }

      items.push({
        label: isR2Configured() ? 'Media Storage (Cloudflare R2)' : 'Media Storage',
        state: isSupabaseConfigured() ? 'ok' : 'warn',
        detail: isSupabaseConfigured() ? getActiveStorageLabel() : 'Add VITE_R2_WORKER_URL or Supabase',
      });

      const pendingCount = messagesRef.current.filter(
        (m) => m.senderUid === uid && !m.isDeleted && m.status === 'PENDING'
      ).length;
      items.push({
        label: 'Pending Queue',
        state: pendingCount === 0 ? 'ok' : 'warn',
        detail: pendingCount === 0 ? 'All messages sent' : `${pendingCount} message(s) pending`,
      });

      if (sendError?.text) {
        items.push({
          label: 'Last Send Error',
          state: 'error',
          detail: sendError.text,
        });
      }

      const q = getQuotaSnapshot();
      items.push({
        label: 'Cloudflare D1 Chat Sync',
        state: cfRelayReady || cfD1Ready ? 'ok' : 'warn',
        detail: cfRelayReady
          ? 'WhatsApp Relay Mode (E2EE · 0 cloud history)'
          : cfD1Ready
            ? 'Active (5M reads · 100K writes/day FREE)'
            : 'Using Firestore fallback (deploy updated worker.js)',
      });
      items.push({
        label: q.isWarning ? 'Firestore Quota WARNING (≥70%)' : 'Firestore Quota (Today)',
        state: q.isWarning ? 'error' : 'ok',
        detail: q.summaryLine,
      });

      setSyncDiagnostics({ checkedAt: now, items });
    } finally {
      setCheckingDiagnostics(false);
    }
  }, [uid, isDemoMode, sendError, cfD1Ready]);

  const cleanOldWebDevices = useCallback(async () => {
    if (!uid || !db || isDemoMode) return;
    try {
      const identity = await getOrCreateWebEcdhIdentity();
      const myDeviceId = getWebDeviceId();
      const now = Date.now();
      const onlyMe = {
        [myDeviceId]: {
          pubKey: identity.publicKeySpkiBase64,
          updatedAt: now,
        },
      };
      await updateDoc(doc(db, 'users', uid), {
        webEcdhPublicKey: identity.publicKeySpkiBase64,
        webDevices: onlyMe,
        updatedAt: now,
      });
      myDeviceKeysRef.current = {
        ...myDeviceKeysRef.current,
        webDevices: onlyMe,
      };
      showStatus('Old Web devices cleared. Only this browser is active now.');
      await runSyncDiagnostics();
    } catch (err) {
      showStatus(err instanceof Error ? err.message : 'Failed to clean old devices.', true);
    }
  }, [uid, isDemoMode, runSyncDiagnostics]);

  if (!authReady) {
    return (
      <div
        style={{
          height: '100dvh',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          gap: '14px',
          background: 'var(--bg)',
          color: 'var(--hint)',
        }}
      >
        <div
          className="spin"
          style={{
            width: '26px',
            height: '26px',
            borderRadius: '50%',
            border: '2.5px solid rgba(255,255,255,0.12)',
            borderTopColor: '#706bf5',
          }}
        />
        <div style={{ fontSize: '14px' }}>Loading ChatMate…</div>
        {authSlow && (
          <button
            type="button"
            onClick={() => setAuthReady(true)}
            style={{
              marginTop: '6px',
              padding: '7px 14px',
              borderRadius: '999px',
              background: 'var(--surface)',
              border: '1px solid var(--border-subtle)',
              color: 'var(--text)',
              fontSize: '12.5px',
            }}
          >
            Continue to login
          </button>
        )}
      </div>
    );
  }

  const startDemoPreview = () => {
    const now = Date.now();
    const demoUid = 'demo-me';
    const demoPartner = 'demo-partner';
    setIsDemoMode(true);
    setUid(demoUid);
    setMyProfile({
      uid: demoUid,
      email: 'arafat@example.com',
      displayName: 'Arafat',
    });
    setPartnerPresence({
      online: true,
      lastSeen: now,
      typing: true,
      typingAt: now,
      displayName: 'My love',
    });
    setMessages([
      {
        id: 'd1',
        senderUid: demoPartner,
        type: 'TEXT',
        timestamp: now - 3600_000 * 24,
        status: 'DELIVERED',
        isDeleted: false,
        expiresAt: now,
        text: 'Kal dekha hobe to?',
      },
      {
        id: 'd2',
        senderUid: demoUid,
        type: 'TEXT',
        timestamp: now - 3600_000 * 24 + 60_000,
        status: 'SEEN',
        isDeleted: false,
        expiresAt: now,
        text: 'Haan obosshoi! Ami chole ashbo ❤️',
      },
      {
        id: 'd3',
        senderUid: demoPartner,
        type: 'TEXT',
        timestamp: now - 240_000,
        status: 'DELIVERED',
        isDeleted: false,
        expiresAt: now,
        text: 'Khaiso?',
      },
      {
        id: 'd4',
        senderUid: demoPartner,
        type: 'TEXT',
        timestamp: now - 220_000,
        status: 'DELIVERED',
        isDeleted: false,
        expiresAt: now,
        text: 'Ami ektu pore call dibo tomake',
      },
      {
        id: 'd5',
        senderUid: demoUid,
        type: 'TEXT',
        timestamp: now - 120_000,
        status: 'SEEN',
        isDeleted: false,
        expiresAt: now,
        text: 'Haan, tumi khaiso?',
        replyTo: {
          id: 'd3',
          senderUid: demoPartner,
          senderName: 'My love',
          preview: 'Khaiso?',
          type: 'TEXT',
        },
      },
      {
        id: 'd6',
        senderUid: demoUid,
        type: 'TEXT',
        timestamp: now - 105_000,
        status: 'SEEN',
        isDeleted: false,
        expiresAt: now,
        text: 'Accha call dio, ami free achi ✨',
      },
      {
        id: 'd7',
        senderUid: demoUid,
        type: 'TEXT',
        timestamp: now - 40_000,
        status: 'DELIVERED',
        isDeleted: false,
        expiresAt: now,
        text: 'Notun UI ta kemon lagche? 😍',
      },
    ]);
  };

  if (!uid) {
    return (
      <LoginScreen
        onLinked={handleQrLinked}
        onStartDemoPreview={import.meta.env.DEV ? startDemoPreview : undefined}
        error={loginError}
      />
    );
  }

  if (false && isLocked && security.pinEnabled) {
    return (
      <LockScreen
        lockEpoch={lockEpoch}
        pinLength={security.pinLength}
        onVerifyPin={async (pin) => {
          const res = await verifyWebPin(pin);
          if (res.ok) setIsLocked(false);
          return res;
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
        syncDiagnostics={syncDiagnostics}
        checkingDiagnostics={checkingDiagnostics}
        onRunDiagnostics={runSyncDiagnostics}
        onCleanOldDevices={cleanOldWebDevices}
        historySyncEnabled={Boolean(historyKey)}
        r2Configured={isR2Configured()}
        onEnableHistorySync={async (pass) => {
          try {
            await enableHistorySyncWithPassphrase(pass);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Failed to enable Cloud Sync.', true);
            throw e;
          }
        }}
        onDisableHistorySync={() => {
          clearHistoryKey();
          setHistoryKey(null);
          showStatus('Cloud History Sync disabled on this browser (local chats kept).');
        }}
        onUploadLocalToHistory={async (onProgress) => {
          try {
            const all = await getAllMessages();
            const count = await uploadMessagesToHistoryBatch(all, onProgress);
            showStatus(`Uploaded ${count} encrypted message(s) to Firestore Cloud Sync!`);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Cloud upload failed.', true);
          }
        }}
        onArchiveToR2={async (onLabel) => {
          try {
            const all = await getAllMessages();
            const res = await uploadMessagesToR2Archive(all, onLabel);
            showStatus(`Archived ${res.count.toLocaleString()} msgs to Cloudflare R2 (${(res.bytes / 1024 / 1024).toFixed(2)} MB · 1 Firestore write)!`);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'R2 archive upload failed.', true);
          }
        }}
        onRestoreFromR2={async (onLabel) => {
          try {
            const count = await restoreMessagesFromR2Archive(onLabel);
            showStatus(`Restored ${count.toLocaleString()} encrypted message(s) from Cloudflare R2!`);
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'R2 archive restore failed.', true);
          }
        }}
        onParseInstagramFiles={parseInstagramExportFiles}
        onImportInstagramBundle={async (bundle, myIgName, onProgress) => {
          const pUid = partnerUidFor(uid);
          if (!pUid) {
            showStatus('Partner UID not configured.', true);
            return;
          }
          try {
            const converted = convertInstagramBundleToMessages(bundle, myIgName, uid, pUid);
            await putMessages(converted);
            const all = await getAllMessages();
            setMessages(all);
            if (historyKey && isR2Configured()) {
              const res = await uploadMessagesToR2Archive(converted, (label) => onProgress(0, converted.length, label));
              showStatus(`Imported ${converted.length.toLocaleString()} Instagram msgs & archived to Cloudflare R2 (${(res.bytes / 1024 / 1024).toFixed(2)} MB · 1 Firestore write)!`);
            } else if (historyKey) {
              const count = await uploadMessagesToHistoryBatch(converted, onProgress);
              showStatus(`Imported ${converted.length} Instagram message(s) & synced ${count} to Firestore!`);
            } else {
              showStatus(`Imported ${converted.length} Instagram message(s) locally! Enable Cloud History Sync to sync across all devices.`);
            }
          } catch (e) {
            showStatus(e instanceof Error ? e.message : 'Instagram import failed.', true);
          }
        }}
        onWipeLocalChats={async () => {
          await clearAllMessages().catch(() => undefined);
          resetLastHistorySyncMs();
          if (uid) {
            try { localStorage.removeItem(`chatmate_history_uploaded_ids_${uid}`); } catch { /* ignore */ }
          }
          setMessages([]);
          showStatus('Local browser chat cache wiped.');
        }}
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
          if (!isDemoMode && auth) {
            await setPresence(uid, false, false);
            await firebaseSignOut(auth).catch(() => undefined);
          }
          // Quick Fix: clear in-memory view only; keep encrypted local history intact across re-login!
          setIsDemoMode(false);
          clearSensitiveSessionState();
        }}
      />
    );
  }

  return (
    <>
      <ChatView
        myUid={uid}
        myProfile={myProfile}
        partnerName={partnerPresence.displayName || partnerNameFor(uid)}
        partnerPresence={partnerPresence}
        isOnline={isOnline}
        isDemoMode={isDemoMode}
        isInitialLoading={!messagesLoaded && !isDemoMode}
        canLockNow={false}
        messages={messages}
        onOpenSettings={() => {
          setStatusMessage(null);
          setSettingsOpen(true);
        }}
        onLockNow={() => {
          setIsLocked(true);
          setLockEpoch((e) => e + 1);
        }}
        onDraftChange={isDemoMode ? () => undefined : handleDraftChange}
        onSendText={handleSendText}
        onSendMedia={handleSendMedia}
        onDeleteMessage={handleDeleteMessage}
        onRetryMessage={(id) => retryPendingMessage(id, true)}
        sendError={sendError}
        quotaWarning={(() => {
          const q = getQuotaSnapshot();
          return q.isWarning ? `Firestore free quota ≥70%: ${q.summaryLine}` : null;
        })()}
      />

      {showRestorePrompt && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            background: 'rgba(0,0,0,0.72)',
            backdropFilter: 'blur(6px)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            zIndex: 999,
            padding: '16px',
          }}
        >
          <div
            style={{
              width: '100%',
              maxWidth: '380px',
              background: '#16161d',
              border: '1px solid rgba(255,255,255,0.1)',
              borderRadius: '20px',
              padding: '22px',
              display: 'flex',
              flexDirection: 'column',
              gap: '12px',
              boxShadow: '0 24px 64px rgba(0,0,0,0.65)',
            }}
          >
            <div style={{ fontSize: '18px', fontWeight: 700, color: '#fff' }}>
              Enable Cloud Sync
            </div>
            <div style={{ fontSize: '13px', lineHeight: '19px', color: 'rgba(255,255,255,0.68)' }}>
              Enter your shared Sync Passphrase (min 6 chars) to encrypt, send, receive, and restore all messages via Cloudflare D1.
            </div>
            <input
              type="password"
              className="field-input"
              placeholder="Sync Passphrase (min 6)"
              value={restorePromptInput}
              disabled={restorePromptBusy}
              onChange={(e) => {
                setRestorePromptInput(e.target.value);
                setRestorePromptError(null);
              }}
              style={{ height: '42px', width: '100%' }}
            />
            {restorePromptProgress && (
              <div style={{ fontSize: '12px', color: '#8f9dff' }}>{restorePromptProgress}</div>
            )}
            {restorePromptError && (
              <div style={{ fontSize: '12px', color: '#ff6b7a' }}>{restorePromptError}</div>
            )}
            <div style={{ display: 'flex', gap: '8px', marginTop: '4px' }}>
              <button
                type="button"
                className="btn-secondary"
                disabled={restorePromptBusy}
                style={{ flex: 1, height: '40px' }}
                onClick={() => {
                  setRestorePromptDismissed(true);
                  setShowRestorePrompt(false);
                }}
              >
                Not now
              </button>
              <button
                type="button"
                className="btn-primary"
                disabled={restorePromptBusy || restorePromptInput.length < 6}
                style={{ flex: 1, height: '40px' }}
                onClick={async () => {
                  setRestorePromptBusy(true);
                  setRestorePromptError(null);
                  setRestorePromptProgress('Verifying passphrase…');
                  try {
                    const derived = await enableHistorySyncWithPassphrase(restorePromptInput);
                    if (isR2Configured()) {
                      const count = await restoreMessagesFromR2Archive(
                        (label) => setRestorePromptProgress(label),
                        derived,
                        true
                      );
                      if (count > 0) {
                        showStatus(`Restored ${count.toLocaleString()} message(s) — auto-sync active!`);
                      }
                    }
                    setRestorePromptInput('');
                    setShowRestorePrompt(false);
                  } catch (err) {
                    setRestorePromptError(
                      err instanceof Error ? err.message : 'Restore failed.'
                    );
                  } finally {
                    setRestorePromptBusy(false);
                    setRestorePromptProgress(null);
                  }
                }}
              >
                {restorePromptBusy ? 'Unlocking…' : 'Unlock'}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
