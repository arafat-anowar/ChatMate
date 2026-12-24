import React, { useEffect, useRef, useState } from 'react';
import {
  Check,
  CheckCheck,
  Clock,
  FileText,
  Heart,
  Image as ImageIcon,
  Send,
  Settings,
  Shield,
  Trash2,
  WifiOff,
} from 'lucide-react';
import { PartnerPresence, StoredMessage } from '../types';
import { appConfig } from '../config';

interface ChatViewProps {
  myUid: string;
  partnerName: string;
  partnerPresence: PartnerPresence;
  isOnline: boolean;
  messages: StoredMessage[];
  onOpenSettings: () => void;
  onDraftChange: (text: string) => void;
  onSendText: (text: string) => Promise<void>;
  onDeleteMessage: (id: string) => Promise<void>;
}

function formatTime(ts: number): string {
  return new Date(ts).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
}

function formatDateSep(ts: number): string {
  const now = new Date();
  const d = new Date(ts);
  if (now.toDateString() === d.toDateString()) return `Today ${formatTime(ts)}`;
  const y = new Date(now);
  y.setDate(now.getDate() - 1);
  if (y.toDateString() === d.toDateString()) return `Yesterday ${formatTime(ts)}`;
  return `${d.toLocaleDateString([], { month: 'short', day: 'numeric' })}, ${formatTime(ts)}`;
}

function isSameDay(a: number, b: number): boolean {
  return new Date(a).toDateString() === new Date(b).toDateString();
}

export const ChatView: React.FC<ChatViewProps> = ({
  myUid,
  partnerName,
  partnerPresence,
  isOnline,
  messages,
  onOpenSettings,
  onDraftChange,
  onSendText,
  onDeleteMessage,
}) => {
  const [draft, setDraft] = useState('');
  const [visibleCount, setVisibleCount] = useState(appConfig.pageSize);
  const [hoveredId, setHoveredId] = useState<string | null>(null);
  const [viewerSrc, setViewerSrc] = useState<string | null>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const wasAtBottomRef = useRef(true);

  const visibleMessages = messages.slice(Math.max(0, messages.length - visibleCount));
  const hasOlder = messages.length > visibleCount;

  useEffect(() => {
    const el = scrollRef.current;
    if (el && wasAtBottomRef.current) {
      el.scrollTop = el.scrollHeight;
    }
  }, [messages.length, partnerPresence.typing]);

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
    onDraftChange('');
    wasAtBottomRef.current = true;
    await onSendText(text);
  };

  const statusText = partnerPresence.typing
    ? 'Typing…'
    : partnerPresence.online
      ? 'Active now'
      : partnerPresence.lastSeen > 0
        ? `Last seen ${formatTime(partnerPresence.lastSeen)}`
        : 'Offline';

  return (
    <div className="app-shell">
      {/* Header: Avatar + Name + Status + Single Settings Icon */}
      <header
        style={{
          display: 'flex',
          alignItems: 'center',
          gap: '12px',
          padding: '10px 14px',
          borderBottom: '1px solid var(--received)',
        }}
      >
        <div
          style={{
            width: '44px',
            height: '44px',
            borderRadius: '50%',
            background: 'var(--accent)',
            overflow: 'hidden',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            flexShrink: 0,
          }}
        >
          {partnerPresence.photoBase64 ? (
            <img
              src={`data:image/jpeg;base64,${partnerPresence.photoBase64}`}
              alt={partnerName}
              style={{ width: '100%', height: '100%', objectFit: 'cover' }}
            />
          ) : (
            <Heart size={20} color="#F5F5F5" />
          )}
        </div>

        <div style={{ flex: 1, minWidth: 0 }}>
          <div
            style={{
              fontSize: '16px',
              fontWeight: 600,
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
          aria-label="Settings"
          onClick={onOpenSettings}
          style={{
            width: '44px',
            height: '44px',
            borderRadius: '50%',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Settings size={22} color="#F5F5F5" />
        </button>
      </header>

      {!isOnline && (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            gap: '6px',
            padding: '6px 12px',
            background: 'var(--surface)',
            color: 'var(--hint)',
            fontSize: '12px',
          }}
        >
          <WifiOff size={13} /> Offline — changes will sync when reconnected
        </div>
      )}

      {/* Messages */}
      <div
        ref={scrollRef}
        onScroll={handleScroll}
        style={{
          flex: 1,
          overflowY: 'auto',
          padding: '12px 14px',
          display: 'flex',
          flexDirection: 'column',
          gap: '8px',
        }}
      >
        {hasOlder && (
          <button
            type="button"
            onClick={() => setVisibleCount((c) => c + appConfig.pageSize)}
            style={{
              alignSelf: 'center',
              fontSize: '12px',
              color: 'var(--hint)',
              padding: '6px 14px',
              borderRadius: '999px',
              background: 'var(--surface)',
              border: '1px solid var(--border)',
              marginBottom: '6px',
            }}
          >
            Load older messages
          </button>
        )}

        {messages.length === 0 ? (
          <div
            style={{
              flex: 1,
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              justifyContent: 'center',
              gap: '10px',
              textAlign: 'center',
              padding: '24px',
            }}
          >
            <div
              style={{
                width: '60px',
                height: '60px',
                borderRadius: '50%',
                background: 'var(--surface)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <Shield size={26} color="#4B48D6" />
            </div>
            <div style={{ fontSize: '16px', fontWeight: 600 }}>No messages yet</div>
            <div style={{ fontSize: '13px', color: 'var(--hint)', maxWidth: '300px' }}>
              Restore an encrypted <code>.cmbak</code> backup from Settings or start chatting below.
            </div>
          </div>
        ) : (
          visibleMessages.map((msg, i) => {
            const isMine = msg.senderUid === myUid;
            const prev = i > 0 ? visibleMessages[i - 1] : null;
            const showDate = !prev || !isSameDay(prev.timestamp, msg.timestamp);
            const photoSrc =
              msg.mediaDataUrl ||
              (msg.thumbnailBase64 ? `data:image/jpeg;base64,${msg.thumbnailBase64}` : null);

            return (
              <React.Fragment key={msg.id}>
                {showDate && (
                  <div
                    style={{
                      textAlign: 'center',
                      fontSize: '12px',
                      color: 'var(--hint)',
                      padding: '10px 0 4px',
                    }}
                  >
                    {formatDateSep(msg.timestamp)}
                  </div>
                )}

                <div
                  onMouseEnter={() => setHoveredId(msg.id)}
                  onMouseLeave={() => setHoveredId(null)}
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: isMine ? 'flex-end' : 'flex-start',
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                    {isMine && !msg.isDeleted && hoveredId === msg.id && (
                      <button
                        type="button"
                        aria-label="Delete message"
                        onClick={() => onDeleteMessage(msg.id)}
                        style={{ color: 'var(--hint)', padding: '4px' }}
                      >
                        <Trash2 size={14} />
                      </button>
                    )}

                    {msg.isDeleted ? (
                      <div
                        style={{
                          maxWidth: '280px',
                          borderRadius: '22px',
                          background: 'var(--surface)',
                          border: '1px solid var(--border)',
                          padding: '10px 14px',
                          fontSize: '14px',
                          color: 'var(--hint)',
                        }}
                      >
                        Message deleted
                      </div>
                    ) : msg.type === 'PHOTO' ? (
                      <div
                        onClick={() => photoSrc && setViewerSrc(photoSrc)}
                        style={{
                          width: '220px',
                          height: '170px',
                          borderRadius: '20px',
                          background: 'var(--received)',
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
                          <ImageIcon size={28} color="#A8A8A8" />
                        )}
                      </div>
                    ) : msg.type === 'FILE' ? (
                      <div
                        style={{
                          maxWidth: '280px',
                          borderRadius: '22px',
                          background: isMine ? 'var(--accent)' : 'var(--received)',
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
                          maxWidth: 'min(72vw, 380px)',
                          borderRadius: '22px',
                          background: isMine ? 'var(--accent)' : 'var(--received)',
                          padding: '10px 15px',
                          fontSize: '15px',
                          lineHeight: '21px',
                          wordBreak: 'break-word',
                          whiteSpace: 'pre-wrap',
                        }}
                      >
                        {msg.text || (msg.type === 'VOICE' ? '🎤 Voice message' : msg.type === 'VIDEO' ? '🎬 Video' : '')}
                      </div>
                    )}
                  </div>

                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '4px',
                      marginTop: '3px',
                      padding: '0 4px',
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
                          <CheckCheck size={12} color="#4B48D6" />
                        ) : null}
                      </>
                    )}
                  </div>
                </div>
              </React.Fragment>
            );
          })
        )}

        {/* Live Animated 3-dot Typing Indicator Bubble */}
        {partnerPresence.typing && (
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '4px' }}>
            <div
              style={{
                width: '26px',
                height: '26px',
                borderRadius: '50%',
                background: 'var(--accent)',
                overflow: 'hidden',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
              }}
            >
              {partnerPresence.photoBase64 ? (
                <img
                  src={`data:image/jpeg;base64,${partnerPresence.photoBase64}`}
                  alt=""
                  style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                />
              ) : (
                <Heart size={13} color="#F5F5F5" />
              )}
            </div>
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

      {/* Input pill */}
      <div style={{ padding: '10px 12px 14px' }}>
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '10px',
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            borderRadius: '30px',
            padding: '6px 6px 6px 18px',
          }}
        >
          <input
            type="text"
            value={draft}
            placeholder="Message..."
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
              fontSize: '15px',
              padding: '8px 0',
            }}
          />
          <button
            type="button"
            aria-label="Send"
            disabled={!draft.trim()}
            onClick={handleSend}
            style={{
              width: '40px',
              height: '40px',
              borderRadius: '50%',
              background: 'var(--accent)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              flexShrink: 0,
            }}
          >
            <Send size={18} color="#F5F5F5" />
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
            background: 'rgba(0,0,0,0.95)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '20px',
            cursor: 'zoom-out',
          }}
        >
          <img src={viewerSrc} alt="Full preview" style={{ maxWidth: '100%', maxHeight: '100%', objectFit: 'contain' }} />
        </div>
      )}
    </div>
  );
};
