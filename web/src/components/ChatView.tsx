import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  CheckCheck,
  Clock,
  Copy,
  Download,
  FileText,
  Film,
  Heart,
  Image as ImageIcon,
  Lock,
  Mic,
  Moon,
  MoreVertical,
  Palette,
  Paperclip,
  Pause,
  Pencil,
  Pin,
  Play,
  Reply,
  Search,
  Send,
  Settings,
  Shield,
  ShieldCheck,
  Smile,
  Sun,
  Trash2,
  UploadCloud,
  WifiOff,
  X,
} from 'lucide-react';
import { MyProfile, PartnerPresence, ReplyReference, StoredMessage } from '../types';
import { appConfig } from '../config';
import {
  WA_WALLPAPER_PRESETS,
  WaPrefs,
  applyWaTheme,
  loadWaPrefs,
  saveWaPrefs,
} from '../lib/waPrefs';
import {
  EmojiPickerPopup,
  MediaGalleryModal,
  WallpaperPickerModal,
} from './WhatsAppPanels';
import {
  MAX_VOICE_DURATION_SEC,
  PreparedWebMedia,
  formatDuration,
  formatFileSize,
  prepareGenericFile,
  prepareImageFile,
  prepareVideoFile,
  prepareVoiceBlob,
} from '../lib/media';

interface ChatViewProps {
  myUid: string;
  myProfile?: MyProfile;
  partnerName: string;
  partnerPresence: PartnerPresence;
  isOnline: boolean;
  isDemoMode?: boolean;
  isInitialLoading?: boolean;
  canLockNow?: boolean;
  messages: StoredMessage[];
  onOpenSettings: () => void;
  onLockNow?: () => void;
  onDraftChange: (text: string) => void;
  onSendText: (text: string, replyTo?: ReplyReference) => Promise<void>;
  onSendMedia: (media: PreparedWebMedia, replyTo?: ReplyReference) => Promise<void>;
  onDeleteMessage: (id: string) => Promise<void>;
  onRetryMessage?: (id: string) => Promise<void>;
  sendError?: { text: string; id: number } | null;
  quotaWarning?: string | null;
}

const WAVEFORM_HEIGHTS = [10, 18, 24, 14, 28, 20, 12, 22, 26, 16, 14, 20, 24, 12, 18, 10];

function formatTime(ts: number): string {
  return new Date(ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
}

function formatDateSep(ts: number): string {
  const now = new Date();
  const d = new Date(ts);
  if (now.toDateString() === d.toDateString()) return 'Today';
  const y = new Date(now);
  y.setDate(now.getDate() - 1);
  if (y.toDateString() === d.toDateString()) return 'Yesterday';
  return d.toLocaleDateString([], { weekday: 'short', month: 'short', day: 'numeric' });
}

function isSameDay(a: number, b: number): boolean {
  return new Date(a).toDateString() === new Date(b).toDateString();
}

const VoiceMessageBubble: React.FC<{
  src?: string;
  durationMs?: number;
  isMine: boolean;
}> = ({ src, durationMs, isMine }) => {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [playing, setPlaying] = useState(false);
  const [progress, setProgress] = useState(0);
  const [currentMs, setCurrentMs] = useState(0);
  const [speed, setSpeed] = useState<1 | 1.5 | 2>(1);

  useEffect(() => {
    return () => {
      audioRef.current?.pause();
    };
  }, []);

  const cycleSpeed = () => {
    const next: 1 | 1.5 | 2 = speed === 1 ? 1.5 : speed === 1.5 ? 2 : 1;
    setSpeed(next);
    if (audioRef.current) audioRef.current.playbackRate = next;
  };

  const togglePlay = () => {
    if (!src) return;
    if (!audioRef.current) {
      const audio = new Audio(src);
      audio.playbackRate = speed;
      audio.ontimeupdate = () => {
        setCurrentMs(audio.currentTime * 1000);
        if (audio.duration && Number.isFinite(audio.duration)) {
          setProgress(audio.currentTime / audio.duration);
        }
      };
      audio.onended = () => {
        setPlaying(false);
        setProgress(0);
        setCurrentMs(0);
      };
      audioRef.current = audio;
    }
    if (playing) {
      audioRef.current.pause();
      setPlaying(false);
    } else {
      audioRef.current.playbackRate = speed;
      audioRef.current.play().then(() => setPlaying(true)).catch(() => undefined);
    }
  };

  return (
    <div
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: '9px',
        padding: '9px 12px',
        minWidth: '236px',
        maxWidth: '300px',
      }}
    >
      <button
        type="button"
        onClick={togglePlay}
        disabled={!src}
        aria-label={playing ? 'Pause voice message' : 'Play voice message'}
        style={{
          width: '34px',
          height: '34px',
          borderRadius: '50%',
          background: 'var(--accent)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          flexShrink: 0,
        }}
      >
        {playing ? <Pause size={15} color="#FFFFFF" /> : <Play size={15} color="#FFFFFF" style={{ marginLeft: '2px' }} />}
      </button>

      <div className="voice-bars" style={{ flex: 1 }}>
        {WAVEFORM_HEIGHTS.map((h, i) => {
          const active = i / WAVEFORM_HEIGHTS.length <= progress;
          return (
            <span
              key={i}
              className="voice-bar"
              style={{
                height: `${h}px`,
                background: active
                  ? 'var(--accent-bright)'
                  : isMine
                    ? 'rgba(255,255,255,0.34)'
                    : 'rgba(134,150,160,0.45)',
              }}
            />
          );
        })}
      </div>

      <span style={{ fontSize: '11px', color: 'var(--hint)', fontVariantNumeric: 'tabular-nums', flexShrink: 0 }}>
        {playing ? formatDuration(currentMs) : formatDuration(durationMs)}
      </span>

      <button
        type="button"
        onClick={cycleSpeed}
        title="Playback speed"
        style={{
          fontSize: '10.5px',
          fontWeight: 700,
          color: 'var(--text)',
          background: 'rgba(134,150,160,0.2)',
          borderRadius: '999px',
          padding: '2px 7px',
          flexShrink: 0,
        }}
      >
        {speed}x
      </button>
    </div>
  );
};

export const ChatView: React.FC<ChatViewProps> = ({
  myUid,
  myProfile,
  partnerName,
  partnerPresence,
  isOnline,
  isDemoMode,
  isInitialLoading,
  canLockNow,
  messages,
  onOpenSettings,
  onLockNow,
  onDraftChange,
  onSendText,
  onSendMedia,
  onDeleteMessage,
  onRetryMessage,
  sendError,
  quotaWarning,
}) => {
  const [draft, setDraft] = useState('');
  const [visibleCount, setVisibleCount] = useState(appConfig.pageSize);
  const [viewerItem, setViewerItem] = useState<{ src: string; fileName?: string } | null>(null);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [emojiOpen, setEmojiOpen] = useState(false);
  const [attachOpen, setAttachOpen] = useState(false);
  const [toast, setToast] = useState<{ text: string; isError?: boolean } | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const [isPreparingMedia, setIsPreparingMedia] = useState(false);
  const [replyingTo, setReplyingTo] = useState<ReplyReference | null>(null);
  const [highlightedId, setHighlightedId] = useState<string | null>(null);

  // WhatsApp UI & Power Feature state
  const [waPrefs, setWaPrefs] = useState<WaPrefs>(() => loadWaPrefs());
  const [menuOpen, setMenuOpen] = useState(false);
  const [mediaGalleryOpen, setMediaGalleryOpen] = useState(false);
  const [wallpaperOpen, setWallpaperOpen] = useState(false);
  const [editingMsgId, setEditingMsgId] = useState<string | null>(null);

  useEffect(() => {
    applyWaTheme('dark');
    saveWaPrefs({ ...waPrefs, theme: 'dark' });
  }, [waPrefs]);

  const updateWaPrefs = (patch: Partial<WaPrefs>) => {
    setWaPrefs((prev) => ({ ...prev, ...patch }));
  };

  const togglePin = (id: string) => {
    setWaPrefs((prev) => {
      const next = prev.pinnedId === id ? null : id;
      showToast(next ? 'Message pinned' : 'Message unpinned');
      return { ...prev, pinnedId: next };
    });
  };

  const startEdit = (msg: StoredMessage) => {
    const currentText = waPrefs.editedMap[msg.id]?.text ?? msg.text;
    setEditingMsgId(msg.id);
    setReplyingTo(null);
    setDraft(currentText);
    inputRef.current?.focus();
  };

  // Voice recording state
  const [isRecording, setIsRecording] = useState(false);
  const [recSeconds, setRecSeconds] = useState(0);
  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const recChunksRef = useRef<Blob[]>([]);
  const recTimerRef = useRef<number | null>(null);
  const recStartMsRef = useRef<number>(0);

  const imageInputRef = useRef<HTMLInputElement>(null);
  const videoInputRef = useRef<HTMLInputElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const wasAtBottomRef = useRef(true);
  const dragCounterRef = useRef(0);

  const showToast = (text: string, isError = false) => {
    setToast({ text, isError });
    window.setTimeout(() => {
      setToast((curr) => (curr?.text === text ? null : curr));
    }, 3200);
  };

  useEffect(() => {
    if (sendError?.text) {
      showToast(sendError.text, true);
    }
  }, [sendError?.id]);

  const activeMessages = useMemo(
    () => messages.filter((m) => !m.isDeleted),
    [messages]
  );

  const filteredMessages = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return activeMessages;
    return activeMessages.filter((m) => {
      const txt = waPrefs.editedMap[m.id]?.text ?? m.text;
      return (
        !m.isDeleted &&
        (txt.toLowerCase().includes(q) || (m.fileName || '').toLowerCase().includes(q))
      );
    });
  }, [activeMessages, searchQuery, waPrefs.editedMap]);

  const pinnedMsg = useMemo(
    () => (waPrefs.pinnedId ? messages.find((m) => m.id === waPrefs.pinnedId && !m.isDeleted) || null : null),
    [messages, waPrefs.pinnedId]
  );

  const wallpaperStyle = useMemo<React.CSSProperties>(() => {
    if (waPrefs.wallpaper === 'custom' && waPrefs.customWallpaperUrl) {
      return {
        backgroundImage: `url(${waPrefs.customWallpaperUrl})`,
        backgroundSize: 'cover',
        backgroundPosition: 'center',
      };
    }
    const preset = WA_WALLPAPER_PRESETS.find((p) => p.id === waPrefs.wallpaper);
    if (!preset || preset.id === 'doodle' || preset.id === 'solid') return {};
    return { background: waPrefs.theme === 'dark' ? preset.darkBg : preset.lightBg };
  }, [waPrefs.wallpaper, waPrefs.customWallpaperUrl, waPrefs.theme]);

  const visibleMessages = filteredMessages.slice(Math.max(0, filteredMessages.length - visibleCount));
  const hasOlder = filteredMessages.length > visibleCount;
  const lastMsg = activeMessages.length > 0 ? activeMessages[activeMessages.length - 1] : null;

  // Contentless browser desktop notification + subtle chime when tab is hidden on incoming message
  const lastNotifiedMsgIdRef = useRef<string | null>(null);
  useEffect(() => {
    if (!lastMsg) return;
    if (lastNotifiedMsgIdRef.current === null) {
      lastNotifiedMsgIdRef.current = lastMsg.id;
      return;
    }
    if (lastMsg.id === lastNotifiedMsgIdRef.current) return;
    lastNotifiedMsgIdRef.current = lastMsg.id;
    if (lastMsg.senderUid === myUid || lastMsg.isDeleted) return;
    if (!document.hidden) return;
    try {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      if (AudioCtx) {
        const ctx = new AudioCtx();
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(660, ctx.currentTime);
        osc.frequency.exponentialRampToValueAtTime(880, ctx.currentTime + 0.09);
        gain.gain.setValueAtTime(0.06, ctx.currentTime);
        gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.22);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start();
        osc.stop(ctx.currentTime + 0.22);
      }
    } catch {
      // ignore audio autoplay block
    }
    try {
      if (typeof Notification !== 'undefined' && Notification.permission === 'granted') {
        new Notification('Screen Recorder', { body: 'New message' });
      }
    } catch {
      // ignore notification error
    }
  }, [lastMsg, myUid]);

  useEffect(() => {
    const el = scrollRef.current;
    if (el && wasAtBottomRef.current && !searchQuery.trim()) {
      el.scrollTop = el.scrollHeight;
    }
  }, [messages.length, partnerPresence.typing, searchQuery]);

  useEffect(() => {
    return () => {
      if (recTimerRef.current) window.clearInterval(recTimerRef.current);
      mediaRecorderRef.current?.stream.getTracks().forEach((t) => t.stop());
    };
  }, []);

  const handleScroll = () => {
    const el = scrollRef.current;
    if (!el) return;
    wasAtBottomRef.current = el.scrollHeight - el.scrollTop - el.clientHeight < 120;
    if (el.scrollTop < 60 && hasOlder) {
      const prevHeight = el.scrollHeight;
      setVisibleCount((c) => c + appConfig.pageSize);
      requestAnimationFrame(() => {
        if (scrollRef.current) {
          scrollRef.current.scrollTop = scrollRef.current.scrollHeight - prevHeight;
        }
      });
    }
  };

  const buildReplyRef = (msg: StoredMessage): ReplyReference => {
    const preview = msg.isDeleted
      ? 'Message deleted'
      : msg.type === 'PHOTO'
        ? 'Photo'
        : msg.type === 'VIDEO'
          ? 'Video'
          : msg.type === 'VOICE'
            ? `Voice (${formatDuration(msg.durationMs)})`
            : msg.type === 'FILE'
              ? msg.fileName || 'File'
              : msg.text.slice(0, 120);
    return {
      id: msg.id,
      senderUid: msg.senderUid,
      senderName: msg.senderUid === myUid ? (myProfile?.displayName || 'You') : partnerName,
      preview,
      type: msg.type,
    };
  };

  const startReply = (msg: StoredMessage) => {
    if (msg.isDeleted) return;
    setReplyingTo(buildReplyRef(msg));
    inputRef.current?.focus();
  };

  const scrollToMessage = (id: string) => {
    const el = document.getElementById(`chat-msg-${id}`);
    if (el) {
      el.scrollIntoView({ behavior: 'smooth', block: 'center' });
      setHighlightedId(id);
      window.setTimeout(() => {
        setHighlightedId((curr) => (curr === id ? null : curr));
      }, 1100);
    }
  };

  const handleFilePicked = async (file: File, kindHint?: 'image' | 'video' | 'file') => {
    setAttachOpen(false);
    setEmojiOpen(false);
    setIsPreparingMedia(true);
    try {
      let prepared: PreparedWebMedia;
      if (kindHint === 'image' || (!kindHint && file.type.startsWith('image/'))) {
        prepared = await prepareImageFile(file);
      } else if (kindHint === 'video' || (!kindHint && file.type.startsWith('video/'))) {
        prepared = await prepareVideoFile(file);
      } else {
        prepared = await prepareGenericFile(file);
      }
      const replySnapshot = replyingTo || undefined;
      setReplyingTo(null);
      wasAtBottomRef.current = true;
      await onSendMedia(prepared, replySnapshot);
    } catch (err) {
      showToast(err instanceof Error ? err.message : 'Could not attach file.', true);
    } finally {
      setIsPreparingMedia(false);
    }
  };

  const startVoiceRecording = async () => {
    setAttachOpen(false);
    setEmojiOpen(false);
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      showToast('Voice recording is not supported in this browser.', true);
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const preferredMime = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
        ? 'audio/webm;codecs=opus'
        : MediaRecorder.isTypeSupported('audio/mp4')
          ? 'audio/mp4'
          : '';
      const recorder = preferredMime
        ? new MediaRecorder(stream, { mimeType: preferredMime })
        : new MediaRecorder(stream);

      recChunksRef.current = [];
      recorder.ondataavailable = (ev) => {
        if (ev.data.size > 0) recChunksRef.current.push(ev.data);
      };
      recorder.start();
      mediaRecorderRef.current = recorder;
      recStartMsRef.current = Date.now();
      setRecSeconds(0);
      setIsRecording(true);
      recTimerRef.current = window.setInterval(() => {
        setRecSeconds((s) => {
          const next = s + 1;
          if (next >= MAX_VOICE_DURATION_SEC) {
            stopAndSendVoiceRecording();
          }
          return next;
        });
      }, 1000);
    } catch {
      showToast('Microphone permission denied.', true);
    }
  };

  const cancelVoiceRecording = () => {
    if (recTimerRef.current) {
      window.clearInterval(recTimerRef.current);
      recTimerRef.current = null;
    }
    const r = mediaRecorderRef.current;
    mediaRecorderRef.current = null;
    if (r) {
      r.ondataavailable = null;
      r.onstop = null;
      if (r.state !== 'inactive') r.stop();
      r.stream.getTracks().forEach((t) => t.stop());
    }
    recChunksRef.current = [];
    setIsRecording(false);
    setRecSeconds(0);
  };

  const stopAndSendVoiceRecording = () => {
    if (recTimerRef.current) {
      window.clearInterval(recTimerRef.current);
      recTimerRef.current = null;
    }
    const r = mediaRecorderRef.current;
    if (!r) return;
    const durationMs = Date.now() - recStartMsRef.current;
    mediaRecorderRef.current = null;
    setIsRecording(false);
    setRecSeconds(0);

    r.onstop = async () => {
      r.stream.getTracks().forEach((t) => t.stop());
      const mime = r.mimeType || 'audio/webm';
      const blob = new Blob(recChunksRef.current, { type: mime });
      recChunksRef.current = [];
      if (blob.size === 0) return;
      try {
        const prepared = await prepareVoiceBlob(blob, durationMs);
        const replySnapshot = replyingTo || undefined;
        setReplyingTo(null);
        wasAtBottomRef.current = true;
        await onSendMedia(prepared, replySnapshot);
      } catch (err) {
        showToast(err instanceof Error ? err.message : 'Voice send failed.', true);
      }
    };
    r.stop();
  };

  const handleSend = async () => {
    const text = draft.trim();
    if (!text) return;
    if (editingMsgId) {
      const targetId = editingMsgId;
      setEditingMsgId(null);
      setDraft('');
      setEmojiOpen(false);
      updateWaPrefs({
        editedMap: {
          ...waPrefs.editedMap,
          [targetId]: { text, editedAt: Date.now() },
        },
      });
      showToast('Message edited');
      inputRef.current?.focus();
      return;
    }
    const replySnapshot = replyingTo || undefined;
    setDraft('');
    setReplyingTo(null);
    setEmojiOpen(false);
    setAttachOpen(false);
    onDraftChange('');
    wasAtBottomRef.current = true;
    await onSendText(text, replySnapshot);
    inputRef.current?.focus();
  };

  const handleCopy = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      showToast('Copied to clipboard');
    } catch {
      // ignore
    }
  };

  const statusText = partnerPresence.typing
    ? 'Typing…'
    : partnerPresence.online
      ? 'Active now'
      : partnerPresence.lastSeen > 0
        ? `Last seen ${formatTime(partnerPresence.lastSeen)}`
        : 'Offline';

  const lastPreview = lastMsg
    ? lastMsg.isDeleted
      ? 'Message deleted'
      : lastMsg.type === 'PHOTO'
        ? 'Photo'
        : lastMsg.type === 'VIDEO'
          ? 'Video'
          : lastMsg.type === 'VOICE'
            ? 'Voice message'
            : lastMsg.type === 'FILE'
              ? lastMsg.fileName || 'File'
              : lastMsg.text || 'Attachment'
    : 'No messages yet';

  const renderPartnerAvatar = (size: number, iconSize: number) => (
    <div style={{ position: 'relative', width: size, height: size, flexShrink: 0 }}>
      <div
        style={{
          width: size,
          height: size,
          borderRadius: '50%',
          background: 'var(--accent-gradient)',
          overflow: 'hidden',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
          boxShadow: '0 4px 16px rgba(75,72,214,0.28)',
        }}
      >
        {partnerPresence.photoBase64 ? (
          <img
            src={`data:image/jpeg;base64,${partnerPresence.photoBase64}`}
            alt={partnerName}
            style={{ width: '100%', height: '100%', objectFit: 'cover' }}
          />
        ) : (
          <Heart size={iconSize} color="#FFFFFF" strokeWidth={2.2} />
        )}
      </div>
      {(partnerPresence.online || partnerPresence.typing) && (
        <span className="online-dot" style={{ position: 'absolute', right: -1, bottom: -1 }} />
      )}
    </div>
  );

  return (
    <div className="workspace-root">
      {/* Desktop Left Sidebar */}
      <aside className="chat-sidebar">
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', padding: '4px 8px 18px' }}>
          <div
            style={{
              width: '36px',
              height: '36px',
              borderRadius: '11px',
              background: 'var(--accent-gradient)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              boxShadow: '0 6px 18px rgba(75,72,214,0.34)',
            }}
          >
            <Heart size={18} color="#FFFFFF" strokeWidth={2.2} />
          </div>
          <div style={{ flex: 1 }}>
            <div style={{ fontSize: '17px', fontWeight: 700, letterSpacing: '-0.3px' }}>ChatMate</div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '4px', fontSize: '11px', color: 'var(--online)' }}>
              <ShieldCheck size={11} /> E2E Encrypted
            </div>
          </div>
        </div>

        <div
          style={{
            fontSize: '11px',
            fontWeight: 600,
            letterSpacing: '0.06em',
            color: 'var(--hint)',
            padding: '0 10px 8px',
          }}
        >
          CONVERSATION
        </div>

        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '12px',
            padding: '12px',
            borderRadius: '16px',
            background: 'rgba(82, 79, 226, 0.14)',
            border: '1px solid rgba(112, 107, 245, 0.28)',
          }}
        >
          {renderPartnerAvatar(46, 20)}
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '6px' }}>
              <span style={{ fontSize: '14.5px', fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                {partnerName}
              </span>
              {lastMsg && (
                <span style={{ fontSize: '11px', color: 'var(--hint)', flexShrink: 0 }}>
                  {formatTime(lastMsg.timestamp)}
                </span>
              )}
            </div>
            <div
              style={{
                fontSize: '12.5px',
                color: partnerPresence.typing ? 'var(--online)' : 'var(--hint)',
                whiteSpace: 'nowrap',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                marginTop: '2px',
              }}
            >
              {partnerPresence.typing ? 'Typing…' : lastPreview}
            </div>
          </div>
        </div>

        {isDemoMode && (
          <div
            style={{
              marginTop: '14px',
              padding: '10px 12px',
              borderRadius: '12px',
              background: 'rgba(255,255,255,0.035)',
              border: '1px solid var(--border-subtle)',
              fontSize: '11.5px',
              lineHeight: '16px',
              color: 'var(--hint)',
            }}
          >
            Local UI Preview Mode active. Try attaching a photo, video, file, or recording a voice message!
          </div>
        )}

        <div style={{ flex: 1 }} />

        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '10px',
            padding: '10px',
            borderRadius: '14px',
            background: 'var(--surface)',
            border: '1px solid var(--border-subtle)',
          }}
        >
          <div
            style={{
              width: '36px',
              height: '36px',
              borderRadius: '50%',
              background: 'var(--received)',
              overflow: 'hidden',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              fontSize: '13px',
              fontWeight: 600,
              flexShrink: 0,
            }}
          >
            {myProfile?.photoBase64 ? (
              <img src={`data:image/jpeg;base64,${myProfile.photoBase64}`} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
            ) : (
              (myProfile?.displayName || 'M').slice(0, 1).toUpperCase()
            )}
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontSize: '13.5px', fontWeight: 600, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {myProfile?.displayName || 'Me'}
            </div>
            <div style={{ fontSize: '11px', color: 'var(--hint)' }}>
              {isOnline ? 'Connected' : 'Offline'}
            </div>
          </div>
          {canLockNow && onLockNow && (
            <button type="button" className="icon-btn" aria-label="Lock now" onClick={onLockNow} title="Lock now">
              <Lock size={16} />
            </button>
          )}
          <button type="button" className="icon-btn" aria-label="Settings" onClick={onOpenSettings} title="Settings">
            <Settings size={17} />
          </button>
        </div>
      </aside>

      {/* Main Chat Area with Drag & Drop */}
      <main
        className="chat-main"
        onDragEnter={(e) => {
          e.preventDefault();
          dragCounterRef.current += 1;
          setIsDragging(true);
        }}
        onDragOver={(e) => e.preventDefault()}
        onDragLeave={(e) => {
          e.preventDefault();
          dragCounterRef.current -= 1;
          if (dragCounterRef.current <= 0) {
            dragCounterRef.current = 0;
            setIsDragging(false);
          }
        }}
        onDrop={(e) => {
          e.preventDefault();
          dragCounterRef.current = 0;
          setIsDragging(false);
          const f = e.dataTransfer.files?.[0];
          if (f) handleFilePicked(f);
        }}
      >
        {isDragging && (
          <div className="drop-overlay">
            <UploadCloud size={44} color="#706bf5" />
            <div style={{ fontSize: '17px', fontWeight: 600 }}>Drop to send encrypted file</div>
            <div style={{ fontSize: '12.5px', color: 'var(--hint)' }}>Photo, video, or document (max 25 MB)</div>
          </div>
        )}

        {/* Glassmorphic Header */}
        <header
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '12px',
            padding: '12px 18px',
            background: 'var(--surface-glass)',
            backdropFilter: 'blur(20px)',
            WebkitBackdropFilter: 'blur(20px)',
            borderBottom: '1px solid var(--border-subtle)',
            zIndex: 10,
          }}
        >
          {renderPartnerAvatar(42, 19)}

          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontSize: '15.5px', fontWeight: 600, letterSpacing: '-0.2px', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
              {partnerName}
            </div>
            <div style={{ fontSize: '12px', color: partnerPresence.online || partnerPresence.typing ? 'var(--online)' : 'var(--hint)' }}>
              {statusText}
            </div>
          </div>

          <button
            type="button"
            className="icon-btn"
            aria-label="Search messages"
            onClick={() => {
              setSearchOpen((v) => !v);
              setSearchQuery('');
              setMenuOpen(false);
            }}
            style={{
              background: searchOpen ? 'var(--accent-glow)' : undefined,
              color: searchOpen ? 'var(--accent)' : undefined,
            }}
          >
            <Search size={19} />
          </button>

          {canLockNow && onLockNow && (
            <button type="button" className="icon-btn" aria-label="Lock ChatMate" onClick={onLockNow}>
              <Lock size={19} />
            </button>
          )}

          <button
            type="button"
            className="icon-btn"
            aria-label="More options"
            onClick={() => setMenuOpen((v) => !v)}
          >
            <MoreVertical size={20} />
          </button>

          {menuOpen && (
            <div className="wa-menu-dropdown" onClick={() => setMenuOpen(false)}>
              <button type="button" className="wa-menu-item" onClick={() => setMediaGalleryOpen(true)}>
                <ImageIcon size={16} color="var(--accent)" /> Media, docs &amp; links
              </button>
              <button type="button" className="wa-menu-item" onClick={() => setWallpaperOpen(true)}>
                <Palette size={16} color="var(--accent)" /> Wallpaper
              </button>
              <button type="button" className="wa-menu-item" onClick={onOpenSettings}>
                <Settings size={16} color="var(--hint)" /> Settings
              </button>
            </div>
          )}
        </header>

        {pinnedMsg && (
          <div className="wa-pin-banner">
            <Pin size={14} color="var(--accent)" />
            <button
              type="button"
              onClick={() => scrollToMessage(pinnedMsg.id)}
              style={{
                flex: 1,
                minWidth: 0,
                textAlign: 'left',
                whiteSpace: 'nowrap',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
              }}
            >
              <b style={{ color: 'var(--accent)', marginRight: '6px' }}>Pinned:</b>
              {waPrefs.editedMap[pinnedMsg.id]?.text ?? pinnedMsg.text ?? pinnedMsg.fileName ?? pinnedMsg.type}
            </button>
            <button
              type="button"
              className="icon-btn"
              onClick={() => updateWaPrefs({ pinnedId: null })}
              style={{ width: 24, height: 24 }}
              aria-label="Unpin"
            >
              <X size={13} />
            </button>
          </div>
        )}

        {searchOpen && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '8px',
              padding: '8px 16px',
              background: 'var(--bg-elevated)',
              borderBottom: '1px solid var(--border-subtle)',
              animation: 'fadeIn 0.14s ease',
            }}
          >
            <Search size={15} color="#8f8f9b" />
            <input
              type="text"
              autoFocus
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search messages or filenames…"
              style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', fontSize: '13.5px', padding: '4px 0' }}
            />
            {searchQuery && (
              <span style={{ fontSize: '11.5px', color: 'var(--hint)' }}>
                {filteredMessages.length} found
              </span>
            )}
            <button
              type="button"
              className="icon-btn"
              style={{ width: '28px', height: '28px' }}
              onClick={() => {
                setSearchQuery('');
                setSearchOpen(false);
              }}
            >
              <X size={15} />
            </button>
          </div>
        )}

        {quotaWarning && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: '6px',
              padding: '6px 12px',
              background: 'rgba(255, 92, 92, 0.14)',
              borderBottom: '1px solid rgba(255, 92, 92, 0.35)',
              color: '#ff8a8a',
              fontSize: '12px',
            }}
          >
            ⚠️ {quotaWarning}
          </div>
        )}

        {!isOnline && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: '6px',
              padding: '6px 12px',
              background: 'rgba(255, 193, 7, 0.1)',
              borderBottom: '1px solid rgba(255, 193, 7, 0.2)',
              color: '#f7c948',
              fontSize: '12px',
            }}
          >
            <WifiOff size={13} /> Offline — messages will sync once reconnected
          </div>
        )}

        {/* Messages Stream */}
        <div
          ref={scrollRef}
          onScroll={handleScroll}
          className={waPrefs.wallpaper === 'doodle' ? 'wa-doodle-layer' : undefined}
          style={{
            flex: 1,
            overflowY: 'auto',
            padding: '16px clamp(12px, 3vw, 28px)',
            display: 'flex',
            flexDirection: 'column',
            gap: '4px',
            ...wallpaperStyle,
          }}
        >
          {hasOlder && (
            <button
              type="button"
              onClick={() => setVisibleCount((c) => c + appConfig.pageSize)}
              style={{
                alignSelf: 'center',
                fontSize: '12px',
                color: 'var(--text-secondary)',
                padding: '6px 14px',
                borderRadius: '999px',
                background: 'var(--surface)',
                border: '1px solid var(--border-subtle)',
                marginBottom: '10px',
              }}
            >
              Load older messages
            </button>
          )}

          {isInitialLoading && visibleMessages.length === 0 ? (
            <div
              aria-label="Loading messages"
              style={{
                flex: 1,
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'flex-end',
                gap: '12px',
                padding: '12px 4px',
              }}
            >
              {[
                { mine: false, w: '46%', h: 38, avatar: true },
                { mine: false, w: '32%', h: 36, avatar: false },
                { mine: true, w: '42%', h: 38, avatar: false },
                { mine: false, w: '56%', h: 54, avatar: true },
                { mine: true, w: '36%', h: 36, avatar: false },
                { mine: true, w: '50%', h: 42, avatar: false },
                { mine: false, w: '40%', h: 38, avatar: true },
              ].map((item, idx) => (
                <div
                  key={idx}
                  style={{
                    display: 'flex',
                    alignItems: 'flex-end',
                    justifyContent: item.mine ? 'flex-end' : 'flex-start',
                    gap: '8px',
                  }}
                >
                  {!item.mine && (
                    <div
                      className={item.avatar ? 'skeleton-bubble' : undefined}
                      style={{
                        width: '28px',
                        height: '28px',
                        borderRadius: '50%',
                        flexShrink: 0,
                        visibility: item.avatar ? 'visible' : 'hidden',
                      }}
                    />
                  )}
                  <div
                    className="skeleton-bubble"
                    style={{
                      width: item.w,
                      maxWidth: '300px',
                      height: `${item.h}px`,
                      borderRadius: item.mine
                        ? '20px 20px 6px 20px'
                        : '20px 20px 20px 6px',
                      border: '1px solid rgba(255,255,255,0.04)',
                    }}
                  />
                </div>
              ))}
            </div>
          ) : visibleMessages.length === 0 ? (
            <div
              style={{
                flex: 1,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'center',
                gap: '12px',
                textAlign: 'center',
                padding: '24px',
              }}
            >
              <div
                style={{
                  width: '66px',
                  height: '66px',
                  borderRadius: '22px',
                  background: 'rgba(82,79,226,0.14)',
                  border: '1px solid rgba(112,107,245,0.28)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <Shield size={28} color="#706bf5" />
              </div>
              <div style={{ fontSize: '17px', fontWeight: 600 }}>
                {searchQuery ? 'No matching messages' : 'Private & End-to-End Encrypted'}
              </div>
              <div style={{ fontSize: '13px', color: 'var(--hint)', maxWidth: '320px', lineHeight: '19px' }}>
                {searchQuery
                  ? 'Try a different word or clear the search filter.'
                  : 'Send a message, drag & drop a photo/video/file, or record a voice note below.'}
              </div>
            </div>
          ) : (
            visibleMessages.map((msg, i) => {
              const isMine = msg.senderUid === myUid;
              const prev = i > 0 ? visibleMessages[i - 1] : null;
              const next = i < visibleMessages.length - 1 ? visibleMessages[i + 1] : null;

              const showDate = !prev || !isSameDay(prev.timestamp, msg.timestamp);
              const sameAsPrev =
                !showDate && prev !== null && prev.senderUid === msg.senderUid && msg.timestamp - prev.timestamp < 5 * 60 * 1000;
              const sameAsNext =
                next !== null &&
                isSameDay(msg.timestamp, next.timestamp) &&
                next.senderUid === msg.senderUid &&
                next.timestamp - msg.timestamp < 5 * 60 * 1000;

              const borderRadius = isMine
                ? `${sameAsPrev ? '8px' : '22px'} 22px 22px ${sameAsNext ? '8px' : '22px'}`
                : `22px ${sameAsPrev ? '8px' : '22px'} ${sameAsNext ? '8px' : '22px'} 22px`;

              const showMeta = !sameAsNext || msg.status === 'FAILED' || msg.status === 'UPLOADING';
              const photoSrc =
                msg.mediaDataUrl ||
                (msg.thumbnailBase64 ? `data:image/jpeg;base64,${msg.thumbnailBase64}` : null);
              const isUploading = msg.status === 'UPLOADING';

              return (
                <React.Fragment key={msg.id}>
                  {showDate && (
                    <div style={{ display: 'flex', justifyContent: 'center', margin: '16px 0 10px' }}>
                      <span
                        style={{
                          fontSize: '11.5px',
                          fontWeight: 500,
                          color: 'var(--hint)',
                          background: 'rgba(255,255,255,0.045)',
                          border: '1px solid var(--border-subtle)',
                          padding: '4px 12px',
                          borderRadius: '999px',
                        }}
                      >
                        {formatDateSep(msg.timestamp)}
                      </span>
                    </div>
                  )}

                  <div
                    id={`chat-msg-${msg.id}`}
                    onDoubleClick={() => startReply(msg)}
                    className={`msg-row msg-enter ${highlightedId === msg.id ? 'msg-highlight' : ''}`}
                    style={{
                      alignItems: isMine ? 'flex-end' : 'flex-start',
                      marginTop: sameAsPrev ? '2px' : '8px',
                    }}
                  >
                    {msg.replyTo && !msg.isDeleted && (
                      <div
                        className={`reply-quote ${isMine ? 'mine' : ''}`}
                        onClick={() => scrollToMessage(msg.replyTo!.id)}
                        title="Jump to replied message"
                      >
                        <span
                          style={{
                            fontSize: '11px',
                            fontWeight: 600,
                            color: isMine ? 'rgba(255,255,255,0.9)' : 'var(--accent-bright)',
                          }}
                        >
                          {msg.replyTo.senderName}
                        </span>
                        <span
                          style={{
                            fontSize: '12px',
                            color: isMine ? 'rgba(255,255,255,0.75)' : 'var(--hint)',
                            whiteSpace: 'nowrap',
                            overflow: 'hidden',
                            textOverflow: 'ellipsis',
                          }}
                        >
                          {msg.replyTo.preview}
                        </span>
                      </div>
                    )}

                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        gap: '8px',
                        flexDirection: isMine ? 'row' : 'row-reverse',
                      }}
                    >
                      {!msg.isDeleted && (
                        <div className="msg-actions">
                          <button type="button" className="msg-action-btn" aria-label="Reply" title="Reply" onClick={() => startReply(msg)}>
                            <Reply size={13} />
                          </button>
                          <button
                            type="button"
                            className="msg-action-btn"
                            aria-label="Pin"
                            title={waPrefs.pinnedId === msg.id ? 'Unpin' : 'Pin'}
                            onClick={() => togglePin(msg.id)}
                          >
                            <Pin size={13} color={waPrefs.pinnedId === msg.id ? 'var(--accent)' : undefined} />
                          </button>
                          {isMine && msg.type === 'TEXT' && (Date.now() - msg.timestamp) < 15 * 60 * 1000 && (
                            <button type="button" className="msg-action-btn" aria-label="Edit" title="Edit message" onClick={() => startEdit(msg)}>
                              <Pencil size={13} />
                            </button>
                          )}
                          {msg.text && (
                            <button type="button" className="msg-action-btn" aria-label="Copy" onClick={() => handleCopy(waPrefs.editedMap[msg.id]?.text ?? msg.text)}>
                              <Copy size={13} />
                            </button>
                          )}
                          {msg.mediaDataUrl && (
                            <a
                              href={msg.mediaDataUrl}
                              download={msg.fileName || 'chatmate-media'}
                              className="msg-action-btn"
                              aria-label="Download"
                            >
                              <Download size={13} />
                            </a>
                          )}
                          {isMine && (
                            <button type="button" className="msg-action-btn danger" aria-label="Delete" onClick={() => onDeleteMessage(msg.id)}>
                              <Trash2 size={13} />
                            </button>
                          )}
                        </div>
                      )}

                      {msg.isDeleted ? (
                        <div
                          style={{
                            maxWidth: '280px',
                            borderRadius,
                            background: 'rgba(255,255,255,0.04)',
                            border: '1px solid var(--border-subtle)',
                            padding: '9px 14px',
                            fontSize: '13.5px',
                            fontStyle: 'italic',
                            color: 'var(--hint)',
                          }}
                        >
                          Message deleted
                        </div>
                      ) : msg.type === 'PHOTO' ? (
                        <div
                          onClick={() => photoSrc && setViewerItem({ src: photoSrc, fileName: msg.fileName })}
                          style={{
                            position: 'relative',
                            width: '250px',
                            height: '195px',
                            borderRadius: '20px',
                            background: 'var(--received)',
                            border: '1px solid var(--border-subtle)',
                            overflow: 'hidden',
                            cursor: photoSrc ? 'pointer' : 'default',
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                          }}
                        >
                          {photoSrc ? (
                            <img src={photoSrc} alt={msg.fileName || 'Photo'} style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                          ) : (
                            <ImageIcon size={28} color="#8f8f9b" />
                          )}
                          {isUploading && (
                            <div
                              style={{
                                position: 'absolute',
                                inset: 0,
                                background: 'rgba(0,0,0,0.58)',
                                display: 'flex',
                                alignItems: 'center',
                                justifyContent: 'center',
                                fontSize: '13px',
                                fontWeight: 600,
                              }}
                            >
                              {Math.round((msg.uploadProgress || 0) * 100)}%
                            </div>
                          )}
                        </div>
                      ) : msg.type === 'VIDEO' ? (
                        <div
                          style={{
                            position: 'relative',
                            width: '270px',
                            borderRadius: '20px',
                            background: '#000',
                            border: '1px solid var(--border-subtle)',
                            overflow: 'hidden',
                          }}
                        >
                          {msg.mediaDataUrl ? (
                            <video
                              src={msg.mediaDataUrl}
                              poster={msg.thumbnailBase64 ? `data:image/jpeg;base64,${msg.thumbnailBase64}` : undefined}
                              controls
                              playsInline
                              style={{ width: '100%', maxHeight: '260px', display: 'block' }}
                            />
                          ) : (
                            <div style={{ height: '160px', display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '8px', color: 'var(--hint)' }}>
                              <Film size={24} /> <span>{msg.fileName || 'Video'}</span>
                            </div>
                          )}
                          {msg.durationMs ? (
                            <span
                              style={{
                                position: 'absolute',
                                top: '8px',
                                right: '8px',
                                background: 'rgba(0,0,0,0.68)',
                                padding: '2px 7px',
                                borderRadius: '6px',
                                fontSize: '11px',
                                pointerEvents: 'none',
                              }}
                            >
                              {formatDuration(msg.durationMs)}
                            </span>
                          ) : null}
                        </div>
                      ) : msg.type === 'VOICE' ? (
                        <div
                          style={{
                            borderRadius,
                            background: isMine ? 'var(--accent-gradient)' : 'var(--received)',
                            boxShadow: isMine ? '0 4px 16px rgba(75,72,214,0.22)' : 'none',
                          }}
                        >
                          <VoiceMessageBubble src={msg.mediaDataUrl} durationMs={msg.durationMs} isMine={isMine} />
                        </div>
                      ) : msg.type === 'FILE' ? (
                        <div
                          style={{
                            maxWidth: '300px',
                            borderRadius,
                            background: isMine ? 'var(--accent-gradient)' : 'var(--received)',
                            padding: '11px 14px',
                            display: 'flex',
                            alignItems: 'center',
                            gap: '11px',
                            boxShadow: isMine ? '0 4px 16px rgba(75,72,214,0.22)' : 'none',
                          }}
                        >
                          <div
                            style={{
                              width: '38px',
                              height: '38px',
                              borderRadius: '11px',
                              background: isMine ? 'rgba(255,255,255,0.18)' : 'rgba(82,79,226,0.22)',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              flexShrink: 0,
                            }}
                          >
                            <FileText size={19} color="#FFFFFF" />
                          </div>
                          <div style={{ flex: 1, minWidth: 0 }}>
                            <div style={{ fontSize: '13.5px', fontWeight: 500, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                              {msg.fileName || 'Attachment'}
                            </div>
                            <div style={{ fontSize: '11px', color: 'rgba(255,255,255,0.72)' }}>
                              {formatFileSize(msg.sizeBytes)}
                              {isUploading ? ` · ${Math.round((msg.uploadProgress || 0) * 100)}%` : ''}
                            </div>
                          </div>
                          {msg.mediaDataUrl && (
                            <a
                              href={msg.mediaDataUrl}
                              download={msg.fileName || 'attachment'}
                              aria-label="Download file"
                              style={{
                                width: '32px',
                                height: '32px',
                                borderRadius: '50%',
                                background: 'rgba(255,255,255,0.14)',
                                display: 'flex',
                                alignItems: 'center',
                                justifyContent: 'center',
                                flexShrink: 0,
                              }}
                            >
                              <Download size={15} color="#FFFFFF" />
                            </a>
                          )}
                        </div>
                      ) : (
                        <div
                          className={`wa-bubble ${isMine ? 'mine' : 'theirs'} ${!sameAsPrev ? (isMine ? 'tail-out' : 'tail-in') : ''}`}
                          style={{
                            maxWidth: 'min(72vw, 460px)',
                            padding: '7px 10px 6px 11px',
                            fontSize: '14.5px',
                            lineHeight: '20px',
                            wordBreak: 'break-word',
                            whiteSpace: 'pre-wrap',
                          }}
                        >
                          <span>{waPrefs.editedMap[msg.id]?.text ?? msg.text}</span>
                          <span
                            style={{
                              display: 'inline-flex',
                              alignItems: 'center',
                              gap: '3px',
                              marginLeft: '8px',
                              verticalAlign: 'bottom',
                              fontSize: '10.5px',
                              color: isMine ? 'rgba(233,237,239,0.72)' : 'var(--hint)',
                              float: 'right',
                              marginTop: '4px',
                            }}
                          >
                            {waPrefs.editedMap[msg.id] && <span>Edited</span>}
                            <span>{formatTime(msg.timestamp)}</span>
                            {isMine && !msg.isDeleted && (
                              msg.status === 'PENDING' ? (
                                <button
                                  type="button"
                                  onClick={() => onRetryMessage?.(msg.id)}
                                  title="Pending — tap to retry"
                                  style={{ display: 'inline-flex', padding: 0, color: 'inherit' }}
                                >
                                  <Clock size={11} />
                                </button>
                              ) : msg.status === 'UPLOADING' ? (
                                <Clock size={11} />
                              ) : msg.status === 'SENT' ? (
                                <Check size={13} color="currentColor" />
                              ) : msg.status === 'DELIVERED' ? (
                                <CheckCheck size={13} color="currentColor" />
                              ) : msg.status === 'SEEN' ? (
                                <CheckCheck size={13} color="var(--tick-blue)" />
                              ) : null
                            )}
                          </span>
                        </div>
                      )}
                    </div>

                    {showMeta && msg.type !== 'TEXT' && (
                      <div
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          gap: '4px',
                          marginTop: '3px',
                          padding: '0 6px',
                          fontSize: '11px',
                          color: 'var(--hint)',
                        }}
                      >
                        <span>{formatTime(msg.timestamp)}</span>
                        {isMine && !msg.isDeleted && (
                          <>
                            {msg.status === 'PENDING' ? (
                              <button
                                type="button"
                                onClick={() => onRetryMessage?.(msg.id)}
                                title="Pending — tap to retry"
                                aria-label="Retry sending message"
                                style={{
                                  display: 'inline-flex',
                                  alignItems: 'center',
                                  color: 'var(--hint)',
                                  cursor: onRetryMessage ? 'pointer' : 'default',
                                  padding: 0,
                                }}
                              >
                                <Clock size={12} />
                              </button>
                            ) : msg.status === 'UPLOADING' ? (
                              <Clock size={12} />
                            ) : msg.status === 'SENT' ? (
                              <Check size={13} color="#9FA3AD" />
                            ) : msg.status === 'DELIVERED' ? (
                              <CheckCheck size={13} color="#9FA3AD" />
                            ) : msg.status === 'SEEN' ? (
                              <CheckCheck size={13} color="#34B7F1" />
                            ) : null}
                          </>
                        )}
                      </div>
                    )}
                  </div>
                </React.Fragment>
              );
            })
          )}

          {partnerPresence.typing && (
            <div className="msg-enter" style={{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '8px' }}>
              {renderPartnerAvatar(28, 14)}
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: '5px',
                  padding: '13px 16px',
                  borderRadius: '22px',
                  background: 'var(--received)',
                }}
              >
                <span className="typing-dot" />
                <span className="typing-dot" />
                <span className="typing-dot" />
              </div>
            </div>
          )}
        </div>

        {/* Hidden file inputs */}
        <input
          ref={imageInputRef}
          type="file"
          accept="image/*"
          hidden
          onChange={(e) => {
            const f = e.target.files?.[0];
            e.target.value = '';
            if (f) handleFilePicked(f, 'image');
          }}
        />
        <input
          ref={videoInputRef}
          type="file"
          accept="video/*"
          hidden
          onChange={(e) => {
            const f = e.target.files?.[0];
            e.target.value = '';
            if (f) handleFilePicked(f, 'video');
          }}
        />
        <input
          ref={fileInputRef}
          type="file"
          hidden
          onChange={(e) => {
            const f = e.target.files?.[0];
            e.target.value = '';
            if (f) handleFilePicked(f, 'file');
          }}
        />

        {/* Toast notification */}
        {toast && (
          <div
            style={{
              position: 'absolute',
              bottom: '84px',
              left: '50%',
              transform: 'translateX(-50%)',
              background: toast.isError ? 'rgba(48, 18, 20, 0.96)' : 'rgba(26,26,33,0.95)',
              border: `1px solid ${toast.isError ? 'rgba(255,92,92,0.45)' : 'var(--border)'}`,
              padding: '8px 15px',
              borderRadius: '999px',
              fontSize: '12.5px',
              color: toast.isError ? 'var(--danger)' : 'var(--text)',
              boxShadow: 'var(--shadow-lg)',
              animation: 'popIn 0.14s ease',
              zIndex: 25,
            }}
          >
            {toast.text}
          </div>
        )}

        {/* Composer / Voice Recording Bar */}
        <div
          style={{
            padding: '10px clamp(12px, 3vw, 24px) 16px',
            background: 'linear-gradient(to top, var(--bg) 60%, transparent)',
          }}
        >
          {replyingTo && !isRecording && (
            <div className="reply-composer-bar">
              <Reply size={15} color="#706bf5" style={{ flexShrink: 0 }} />
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: '11.5px', fontWeight: 600, color: 'var(--accent-bright)' }}>
                  Replying to {replyingTo.senderName}
                </div>
                <div
                  style={{
                    fontSize: '12.5px',
                    color: 'var(--hint)',
                    whiteSpace: 'nowrap',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                  }}
                >
                  {replyingTo.preview}
                </div>
              </div>
              <button
                type="button"
                className="icon-btn"
                aria-label="Cancel reply"
                style={{ width: '28px', height: '28px' }}
                onClick={() => setReplyingTo(null)}
              >
                <X size={15} />
              </button>
            </div>
          )}

          {isRecording ? (
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '12px',
                background: 'var(--surface)',
                border: '1px solid rgba(255, 92, 92, 0.45)',
                borderRadius: '30px',
                padding: '6px 6px 6px 12px',
                boxShadow: '0 8px 30px rgba(0,0,0,0.4)',
              }}
            >
              <button
                type="button"
                className="icon-btn"
                aria-label="Cancel recording"
                onClick={cancelVoiceRecording}
                style={{ width: '36px', height: '36px', color: 'var(--danger)' }}
              >
                <Trash2 size={18} />
              </button>
              <span className="rec-dot" />
              <span style={{ fontSize: '14px', fontWeight: 500, fontVariantNumeric: 'tabular-nums', flex: 1 }}>
                Recording voice… {formatDuration(recSeconds * 1000)}
              </span>
              <button
                type="button"
                aria-label="Send voice message"
                onClick={stopAndSendVoiceRecording}
                style={{
                  width: '40px',
                  height: '40px',
                  borderRadius: '50%',
                  background: 'var(--accent-gradient)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  boxShadow: '0 4px 16px rgba(75,72,214,0.4)',
                }}
              >
                <Send size={17} color="#FFFFFF" />
              </button>
            </div>
          ) : (
            <div
              style={{
                position: 'relative',
                display: 'flex',
                alignItems: 'center',
                gap: '4px',
                background: 'var(--surface)',
                border: '1px solid var(--border)',
                borderRadius: '30px',
                padding: '6px 6px 6px 8px',
                boxShadow: '0 8px 30px rgba(0,0,0,0.4)',
              }}
            >
              {editingMsgId && (
                <div
                  className="reply-composer-bar"
                  style={{ position: 'absolute', bottom: '62px', left: 0, right: 0, zIndex: 25 }}
                >
                  <Pencil size={15} color="var(--accent)" />
                  <div style={{ flex: 1, fontSize: '12.5px', color: 'var(--text-secondary)' }}>
                    Editing message — press Enter to save
                  </div>
                  <button
                    type="button"
                    className="icon-btn"
                    style={{ width: 26, height: 26 }}
                    onClick={() => {
                      setEditingMsgId(null);
                      setDraft('');
                    }}
                  >
                    <X size={14} />
                  </button>
                </div>
              )}

              {emojiOpen && (
                <EmojiPickerPopup
                  onPick={(em) => {
                    const next = draft + em;
                    setDraft(next);
                    onDraftChange(next);
                    inputRef.current?.focus();
                  }}
                  onClose={() => setEmojiOpen(false)}
                />
              )}

              {attachOpen && (
                <div className="attach-popover">
                  <button type="button" className="attach-item" onClick={() => imageInputRef.current?.click()}>
                    <span className="attach-icon-badge" style={{ background: 'rgba(82,79,226,0.22)', color: '#706bf5' }}>
                      <ImageIcon size={17} />
                    </span>
                    <div>
                      <div>Photo</div>
                      <div style={{ fontSize: '10.5px', color: 'var(--hint)' }}>Auto-compressed JPEG</div>
                    </div>
                  </button>
                  <button type="button" className="attach-item" onClick={() => videoInputRef.current?.click()}>
                    <span className="attach-icon-badge" style={{ background: 'rgba(236,72,153,0.2)', color: '#f472b6' }}>
                      <Film size={17} />
                    </span>
                    <div>
                      <div>Video</div>
                      <div style={{ fontSize: '10.5px', color: 'var(--hint)' }}>MP4 / WebM up to 25 MB</div>
                    </div>
                  </button>
                  <button type="button" className="attach-item" onClick={() => fileInputRef.current?.click()}>
                    <span className="attach-icon-badge" style={{ background: 'rgba(61,220,132,0.18)', color: '#3ddc84' }}>
                      <FileText size={17} />
                    </span>
                    <div>
                      <div>File / Document</div>
                      <div style={{ fontSize: '10.5px', color: 'var(--hint)' }}>Any file up to 25 MB</div>
                    </div>
                  </button>
                </div>
              )}

              <button
                type="button"
                className="icon-btn"
                aria-label="Insert emoji"
                onClick={() => {
                  setEmojiOpen((v) => !v);
                  setAttachOpen(false);
                }}
                style={{ width: '38px', height: '38px', color: emojiOpen ? 'var(--accent-bright)' : 'var(--hint)' }}
              >
                <Smile size={20} />
              </button>

              <button
                type="button"
                className="icon-btn"
                aria-label="Attach photo, video or file"
                disabled={isPreparingMedia}
                onClick={() => {
                  setAttachOpen((v) => !v);
                  setEmojiOpen(false);
                }}
                style={{ width: '38px', height: '38px', color: attachOpen ? 'var(--accent-bright)' : 'var(--hint)' }}
              >
                <Paperclip size={19} />
              </button>

              <input
                ref={inputRef}
                type="text"
                value={draft}
                placeholder={isPreparingMedia ? 'Encrypting attachment…' : 'Write a message…'}
                onChange={(e) => {
                  setDraft(e.target.value);
                  onDraftChange(e.target.value);
                }}
                onPaste={(e) => {
                  const items = e.clipboardData?.items;
                  if (!items) return;
                  for (const item of items) {
                    if (item.type.startsWith('image/')) {
                      const file = item.getAsFile();
                      if (file) {
                        e.preventDefault();
                        handleFilePicked(file, 'image');
                        break;
                      }
                    }
                  }
                }}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' && !e.shiftKey) {
                    e.preventDefault();
                    handleSend();
                  }
                }}
                style={{
                  flex: 1,
                  background: 'transparent',
                  border: 'none',
                  outline: 'none',
                  fontSize: '14.5px',
                  padding: '8px 4px',
                }}
              />

              {draft.trim() ? (
                <button
                  type="button"
                  aria-label="Send message"
                  onClick={handleSend}
                  className="wa-send-btn"
                >
                  <Send size={17} color="#FFFFFF" />
                </button>
              ) : (
                <button
                  type="button"
                  aria-label="Record voice message"
                  onClick={startVoiceRecording}
                  title="Record voice message"
                  className="wa-send-btn"
                >
                  <Mic size={18} color="#FFFFFF" />
                </button>
              )}
            </div>
          )}
        </div>

        {mediaGalleryOpen && (
          <MediaGalleryModal
            messages={messages}
            onClose={() => setMediaGalleryOpen(false)}
            onJumpToMessage={scrollToMessage}
            onViewMedia={(src, fileName) => {
              setMediaGalleryOpen(false);
              setViewerItem({ src, fileName });
            }}
          />
        )}

        {wallpaperOpen && (
          <WallpaperPickerModal
            theme={waPrefs.theme}
            activeId={waPrefs.wallpaper}
            onSelectPreset={(id) => {
              updateWaPrefs({ wallpaper: id });
              showToast('Wallpaper updated');
            }}
            onSelectCustomImage={(dataUrl) => {
              updateWaPrefs({ wallpaper: 'custom', customWallpaperUrl: dataUrl });
              showToast('Custom wallpaper applied');
            }}
            onClose={() => setWallpaperOpen(false)}
          />
        )}

        {/* Lightbox Image Viewer with Download */}
        {viewerItem && (
          <div
            onClick={() => setViewerItem(null)}
            style={{
              position: 'fixed',
              inset: 0,
              zIndex: 90,
              background: 'rgba(0,0,0,0.94)',
              backdropFilter: 'blur(8px)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              padding: '24px',
              cursor: 'zoom-out',
            }}
          >
            <div
              style={{ position: 'absolute', top: '18px', right: '18px', display: 'flex', gap: '8px' }}
              onClick={(e) => e.stopPropagation()}
            >
              <a
                href={viewerItem.src}
                download={viewerItem.fileName || 'chatmate-photo.jpg'}
                className="icon-btn"
                style={{ background: 'rgba(255,255,255,0.12)', color: '#fff' }}
                aria-label="Download photo"
              >
                <Download size={19} />
              </a>
              <button
                type="button"
                className="icon-btn"
                style={{ background: 'rgba(255,255,255,0.12)', color: '#fff' }}
                onClick={() => setViewerItem(null)}
                aria-label="Close viewer"
              >
                <X size={20} />
              </button>
            </div>
            <img
              src={viewerItem.src}
              alt="Full preview"
              style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain', borderRadius: '12px' }}
            />
          </div>
        )}
      </main>
    </div>
  );
};
