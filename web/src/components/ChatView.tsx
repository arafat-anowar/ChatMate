import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  CheckCheck,
  Clock,
  Copy,
  FileText,
  Heart,
  Image as ImageIcon,
  Lock,
  Search,
  Send,
  Settings,
  Shield,
  ShieldCheck,
  Smile,
  Trash2,
  WifiOff,
  X,
} from 'lucide-react';
import { MyProfile, PartnerPresence, StoredMessage } from '../types';
import { appConfig } from '../config';

interface ChatViewProps {
  myUid: string;
  myProfile?: MyProfile;
  partnerName: string;
  partnerPresence: PartnerPresence;
  isOnline: boolean;
  isDemoMode?: boolean;
  canLockNow?: boolean;
  messages: StoredMessage[];
  onOpenSettings: () => void;
  onLockNow?: () => void;
  onDraftChange: (text: string) => void;
  onSendText: (text: string) => Promise<void>;
  onDeleteMessage: (id: string) => Promise<void>;
}

const QUICK_EMOJIS = [
  '❤️', '😍', '😘', '😊', '🥰', '😂', '🥺', '✨',
  '🔥', '👍', '🙏', '😭', '😅', '🤝', '🎉', '🤍',
  '💜', '🫶', '🙈', '😴', '☕', '🌙', '💫', '🌹',
];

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

export const ChatView: React.FC<ChatViewProps> = ({
  myUid,
  myProfile,
  partnerName,
  partnerPresence,
  isOnline,
  isDemoMode,
  canLockNow,
  messages,
  onOpenSettings,
  onLockNow,
  onDraftChange,
  onSendText,
  onDeleteMessage,
}) => {
  const [draft, setDraft] = useState('');
  const [visibleCount, setVisibleCount] = useState(appConfig.pageSize);
  const [viewerSrc, setViewerSrc] = useState<string | null>(null);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [emojiOpen, setEmojiOpen] = useState(false);
  const [copiedToast, setCopiedToast] = useState(false);
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const wasAtBottomRef = useRef(true);

  const filteredMessages = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return messages;
    return messages.filter((m) => !m.isDeleted && m.text.toLowerCase().includes(q));
  }, [messages, searchQuery]);

  const visibleMessages = filteredMessages.slice(Math.max(0, filteredMessages.length - visibleCount));
  const hasOlder = filteredMessages.length > visibleCount;
  const lastMsg = messages.length > 0 ? messages[messages.length - 1] : null;

  useEffect(() => {
    const el = scrollRef.current;
    if (el && wasAtBottomRef.current && !searchQuery.trim()) {
      el.scrollTop = el.scrollHeight;
    }
  }, [messages.length, partnerPresence.typing, searchQuery]);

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

  const handleSend = async () => {
    const text = draft.trim();
    if (!text) return;
    setDraft('');
    setEmojiOpen(false);
    onDraftChange('');
    wasAtBottomRef.current = true;
    await onSendText(text);
    inputRef.current?.focus();
  };

  const handleCopy = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopiedToast(true);
      setTimeout(() => setCopiedToast(false), 1400);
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
        : lastMsg.type === 'VOICE'
          ? 'Voice message'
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
        <span
          className="online-dot"
          style={{ position: 'absolute', right: -1, bottom: -1 }}
        />
      )}
    </div>
  );

  return (
    <div className="workspace-root">
      {/* Desktop Left Sidebar */}
      <aside className="chat-sidebar">
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '10px',
            padding: '4px 8px 18px',
          }}
        >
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

        {/* Active Conversation Card */}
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
              <span
                style={{
                  fontSize: '14.5px',
                  fontWeight: 600,
                  whiteSpace: 'nowrap',
                  overflow: 'hidden',
                  textOverflow: 'ellipsis',
                }}
              >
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
            Local UI Preview Mode active. No data is sent to Firebase or production.
          </div>
        )}

        <div style={{ flex: 1 }} />

        {/* Sidebar footer with user chip + quick actions */}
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
              <img
                src={`data:image/jpeg;base64,${myProfile.photoBase64}`}
                alt=""
                style={{ width: '100%', height: '100%', objectFit: 'cover' }}
              />
            ) : (
              (myProfile?.displayName || 'M').slice(0, 1).toUpperCase()
            )}
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div
              style={{
                fontSize: '13.5px',
                fontWeight: 600,
                whiteSpace: 'nowrap',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
              }}
            >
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

      {/* Main Chat Area */}
      <main className="chat-main">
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
            <div
              style={{
                fontSize: '15.5px',
                fontWeight: 600,
                letterSpacing: '-0.2px',
                whiteSpace: 'nowrap',
                overflow: 'hidden',
                textOverflow: 'ellipsis',
              }}
            >
              {partnerName}
            </div>
            <div
              style={{
                fontSize: '12px',
                color: partnerPresence.online || partnerPresence.typing ? 'var(--online)' : 'var(--hint)',
              }}
            >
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
            }}
            style={{
              background: searchOpen ? 'rgba(82,79,226,0.22)' : undefined,
              color: searchOpen ? 'var(--accent-bright)' : undefined,
            }}
          >
            <Search size={19} />
          </button>

          {canLockNow && onLockNow && (
            <button type="button" className="icon-btn" aria-label="Lock ChatMate" onClick={onLockNow}>
              <Lock size={19} />
            </button>
          )}

          <button type="button" className="icon-btn" aria-label="Settings" onClick={onOpenSettings}>
            <Settings size={20} />
          </button>
        </header>

        {/* Expandable Search Bar */}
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
              placeholder="Search in conversation…"
              style={{
                flex: 1,
                background: 'transparent',
                border: 'none',
                outline: 'none',
                fontSize: '13.5px',
                padding: '4px 0',
              }}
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
          style={{
            flex: 1,
            overflowY: 'auto',
            padding: '16px clamp(12px, 3vw, 28px)',
            display: 'flex',
            flexDirection: 'column',
            gap: '4px',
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

          {visibleMessages.length === 0 ? (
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
              <div style={{ fontSize: '13px', color: 'var(--hint)', maxWidth: '310px', lineHeight: '19px' }}>
                {searchQuery
                  ? 'Try a different word or clear the search filter.'
                  : 'Restore an encrypted .cmbak backup from Settings or send your first message below.'}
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

              // Dynamic Instagram-style grouped bubble corner radii
              const borderRadius = isMine
                ? `${sameAsPrev ? '8px' : '22px'} 22px 22px ${sameAsNext ? '8px' : '22px'}`
                : `22px ${sameAsPrev ? '8px' : '22px'} ${sameAsNext ? '8px' : '22px'} 22px`;

              const showMeta = !sameAsNext || msg.status === 'FAILED';
              const photoSrc =
                msg.mediaDataUrl ||
                (msg.thumbnailBase64 ? `data:image/jpeg;base64,${msg.thumbnailBase64}` : null);

              return (
                <React.Fragment key={msg.id}>
                  {showDate && (
                    <div
                      style={{
                        display: 'flex',
                        justifyContent: 'center',
                        margin: '16px 0 10px',
                      }}
                    >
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
                    className="msg-row msg-enter"
                    style={{
                      alignItems: isMine ? 'flex-end' : 'flex-start',
                      marginTop: sameAsPrev ? '2px' : '8px',
                    }}
                  >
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
                          {msg.text && (
                            <button
                              type="button"
                              className="msg-action-btn"
                              aria-label="Copy message"
                              onClick={() => handleCopy(msg.text)}
                            >
                              <Copy size={13} />
                            </button>
                          )}
                          {isMine && (
                            <button
                              type="button"
                              className="msg-action-btn danger"
                              aria-label="Delete message"
                              onClick={() => onDeleteMessage(msg.id)}
                            >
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
                          onClick={() => photoSrc && setViewerSrc(photoSrc)}
                          style={{
                            width: '240px',
                            height: '185px',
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
                            <img
                              src={photoSrc}
                              alt="Photo"
                              style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                            />
                          ) : (
                            <ImageIcon size={28} color="#8f8f9b" />
                          )}
                        </div>
                      ) : msg.type === 'FILE' ? (
                        <div
                          style={{
                            maxWidth: '290px',
                            borderRadius,
                            background: isMine ? 'var(--accent-gradient)' : 'var(--received)',
                            padding: '11px 15px',
                            display: 'flex',
                            alignItems: 'center',
                            gap: '10px',
                          }}
                        >
                          <FileText size={20} />
                          <span style={{ fontSize: '14px' }}>{msg.fileName || 'Attachment'}</span>
                        </div>
                      ) : (
                        <div
                          style={{
                            maxWidth: 'min(70vw, 440px)',
                            borderRadius,
                            background: isMine ? 'var(--accent-gradient)' : 'var(--received)',
                            padding: '10px 15px',
                            fontSize: '14.5px',
                            lineHeight: '21px',
                            wordBreak: 'break-word',
                            whiteSpace: 'pre-wrap',
                            boxShadow: isMine ? '0 4px 16px rgba(75,72,214,0.22)' : 'none',
                          }}
                        >
                          {msg.text ||
                            (msg.type === 'VOICE'
                              ? 'Voice message'
                              : msg.type === 'VIDEO'
                                ? 'Video message'
                                : '')}
                        </div>
                      )}
                    </div>

                    {showMeta && (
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
                            {msg.status === 'PENDING' || msg.status === 'UPLOADING' ? (
                              <Clock size={12} />
                            ) : msg.status === 'SENT' ? (
                              <Check size={12} />
                            ) : msg.status === 'DELIVERED' ? (
                              <CheckCheck size={12} />
                            ) : msg.status === 'SEEN' ? (
                              <CheckCheck size={12} color="#706bf5" />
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

          {/* Animated Typing Indicator Bubble */}
          {partnerPresence.typing && (
            <div
              className="msg-enter"
              style={{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '8px' }}
            >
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

        {/* Copied toast */}
        {copiedToast && (
          <div
            style={{
              position: 'absolute',
              bottom: '84px',
              left: '50%',
              transform: 'translateX(-50%)',
              background: 'rgba(26,26,33,0.95)',
              border: '1px solid var(--border)',
              padding: '7px 14px',
              borderRadius: '999px',
              fontSize: '12.5px',
              color: 'var(--text)',
              boxShadow: 'var(--shadow-lg)',
              animation: 'popIn 0.14s ease',
              zIndex: 25,
            }}
          >
            Copied to clipboard
          </div>
        )}

        {/* Glassmorphic Composer Bar */}
        <div
          style={{
            padding: '10px clamp(12px, 3vw, 24px) 16px',
            background: 'linear-gradient(to top, var(--bg) 60%, transparent)',
          }}
        >
          <div
            style={{
              position: 'relative',
              display: 'flex',
              alignItems: 'center',
              gap: '8px',
              background: 'var(--surface)',
              border: '1px solid var(--border)',
              borderRadius: '30px',
              padding: '6px 6px 6px 8px',
              boxShadow: '0 8px 30px rgba(0,0,0,0.4)',
            }}
          >
            {emojiOpen && (
              <div className="emoji-popover">
                {QUICK_EMOJIS.map((em) => (
                  <button
                    key={em}
                    type="button"
                    className="emoji-btn"
                    onClick={() => {
                      const next = draft + em;
                      setDraft(next);
                      onDraftChange(next);
                      inputRef.current?.focus();
                    }}
                  >
                    {em}
                  </button>
                ))}
              </div>
            )}

            <button
              type="button"
              className="icon-btn"
              aria-label="Insert emoji"
              onClick={() => setEmojiOpen((v) => !v)}
              style={{
                width: '38px',
                height: '38px',
                color: emojiOpen ? 'var(--accent-bright)' : 'var(--hint)',
              }}
            >
              <Smile size={21} />
            </button>

            <input
              ref={inputRef}
              type="text"
              value={draft}
              placeholder="Write a message…"
              onChange={(e) => {
                setDraft(e.target.value);
                onDraftChange(e.target.value);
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

            <button
              type="button"
              aria-label="Send message"
              disabled={!draft.trim()}
              onClick={handleSend}
              style={{
                width: '40px',
                height: '40px',
                borderRadius: '50%',
                background: draft.trim() ? 'var(--accent-gradient)' : 'var(--received)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
                boxShadow: draft.trim() ? '0 4px 16px rgba(75,72,214,0.4)' : 'none',
              }}
            >
              <Send size={17} color="#FFFFFF" />
            </button>
          </div>
        </div>

        {viewerSrc && (
          <div
            onClick={() => setViewerSrc(null)}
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
            <img
              src={viewerSrc}
              alt="Full preview"
              style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain', borderRadius: '12px' }}
            />
          </div>
        )}
      </main>
    </div>
  );
};
