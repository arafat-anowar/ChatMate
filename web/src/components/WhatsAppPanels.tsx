import React, { useMemo, useRef, useState } from 'react';
import {
  Check,
  Clock,
  ExternalLink,
  FileText,
  Film,
  Image as ImageIcon,
  Link2,
  Star,
  Upload,
  X,
} from 'lucide-react';
import { StoredMessage } from '../types';
import {
  DisappearingSec,
  WA_WALLPAPER_PRESETS,
  WaTheme,
  WaWallpaperId,
  formatDisappearingLabel,
} from '../lib/waPrefs';
import { formatFileSize } from '../lib/media';

const EMOJI_CATEGORIES: Array<{ label: string; emojis: string[] }> = [
  {
    label: 'Smileys',
    emojis: [
      '😀', '😁', '😂', '🤣', '😊', '😍', '🥰', '😘', '😗', '😙',
      '😚', '😉', '😎', '🤩', '🥳', '😇', '🙂', '🙃', '😌', '😏',
      '🥺', '😢', '😭', '😤', '😡', '🤯', '😳', '🤔', '🤗', '😴',
    ],
  },
  {
    label: 'Hearts',
    emojis: [
      '❤️', '🧡', '💛', '💚', '💙', '💜', '🖤', '🤍', '🤎', '💖',
      '💗', '💓', '💞', '💕', '💘', '💝', '🫶', '🤝', '🫂', '💋',
    ],
  },
  {
    label: 'Gestures',
    emojis: [
      '👍', '👎', '👌', '✌️', '🤞', '🤟', '🤘', '👏', '🙌', '🙏',
      '💪', '👀', '🤦', '🤷', '🫡', '🔥', '✨', '💫', '⭐', '🎉',
    ],
  },
  {
    label: 'Vibes',
    emojis: [
      '🌹', '🌸', '🌺', '🌻', '🌙', '☀️', '🌈', '☕', '🧋', '🍕',
      '🎂', '🍫', '🎵', '📸', '✈️', '🏠', '💎', '🎁', '✅', '💯',
    ],
  },
];

export const EmojiPickerPopup: React.FC<{
  onPick: (emoji: string) => void;
  onClose: () => void;
}> = ({ onPick, onClose }) => {
  const [catIdx, setCatIdx] = useState(0);
  return (
    <div
      className="wa-popup"
      style={{
        position: 'absolute',
        bottom: '64px',
        left: '0',
        width: 'min(320px, 88vw)',
        background: 'var(--surface)',
        border: '1px solid var(--border)',
        borderRadius: '16px',
        boxShadow: 'var(--shadow-lg)',
        overflow: 'hidden',
        zIndex: 35,
      }}
    >
      <div
        style={{
          display: 'flex',
          alignItems: 'center',
          borderBottom: '1px solid var(--border-subtle)',
          padding: '4px 6px',
          gap: '4px',
        }}
      >
        {EMOJI_CATEGORIES.map((c, idx) => (
          <button
            key={c.label}
            type="button"
            onClick={() => setCatIdx(idx)}
            style={{
              flex: 1,
              padding: '6px 4px',
              borderRadius: '8px',
              fontSize: '11.5px',
              fontWeight: catIdx === idx ? 600 : 500,
              color: catIdx === idx ? 'var(--accent)' : 'var(--hint)',
              background: catIdx === idx ? 'var(--accent-glow)' : 'transparent',
            }}
          >
            {c.label}
          </button>
        ))}
        <button type="button" className="icon-btn" onClick={onClose} style={{ width: 28, height: 28 }}>
          <X size={14} />
        </button>
      </div>
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(8, 1fr)',
          gap: '2px',
          padding: '8px',
          maxHeight: '210px',
          overflowY: 'auto',
        }}
      >
        {EMOJI_CATEGORIES[catIdx].emojis.map((e) => (
          <button
            key={e}
            type="button"
            onClick={() => onPick(e)}
            style={{
              fontSize: '21px',
              height: '34px',
              borderRadius: '8px',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            {e}
          </button>
        ))}
      </div>
    </div>
  );
};

export const MediaGalleryModal: React.FC<{
  messages: StoredMessage[];
  onClose: () => void;
  onJumpToMessage: (id: string) => void;
  onViewMedia: (src: string, fileName?: string) => void;
}> = ({ messages, onClose, onJumpToMessage, onViewMedia }) => {
  const [tab, setTab] = useState<'media' | 'docs' | 'links'>('media');

  const mediaItems = useMemo(
    () => messages.filter((m) => !m.isDeleted && (m.type === 'PHOTO' || m.type === 'VIDEO')).reverse(),
    [messages]
  );
  const docItems = useMemo(
    () => messages.filter((m) => !m.isDeleted && m.type === 'FILE').reverse(),
    [messages]
  );
  const linkItems = useMemo(() => {
    const urlRegex = /https?:\/\/[^\s<>"{}|\\^`[\]]+/gi;
    const out: Array<{ msgId: string; url: string; ts: number }> = [];
    for (const m of [...messages].reverse()) {
      if (m.isDeleted || !m.text) continue;
      const matches = m.text.match(urlRegex);
      if (matches) {
        for (const url of matches) out.push({ msgId: m.id, url, ts: m.timestamp });
      }
    }
    return out;
  }, [messages]);

  return (
    <div className="wa-modal-backdrop" onClick={onClose}>
      <div className="wa-modal-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: '520px' }}>
        <div className="wa-modal-header">
          <span style={{ fontWeight: 700, fontSize: '16px' }}>Media, docs &amp; links</span>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div style={{ display: 'flex', borderBottom: '1px solid var(--border-subtle)', padding: '0 12px', gap: '8px' }}>
          {[
            { id: 'media' as const, label: `Media (${mediaItems.length})` },
            { id: 'docs' as const, label: `Docs (${docItems.length})` },
            { id: 'links' as const, label: `Links (${linkItems.length})` },
          ].map((t) => (
            <button
              key={t.id}
              type="button"
              onClick={() => setTab(t.id)}
              style={{
                flex: 1,
                padding: '11px 6px',
                fontSize: '13px',
                fontWeight: 600,
                color: tab === t.id ? 'var(--accent)' : 'var(--hint)',
                borderBottom: tab === t.id ? '2.5px solid var(--accent)' : '2.5px solid transparent',
              }}
            >
              {t.label}
            </button>
          ))}
        </div>

        <div style={{ padding: '14px', maxHeight: '62vh', overflowY: 'auto' }}>
          {tab === 'media' && (
            mediaItems.length === 0 ? (
              <div className="wa-empty-hint">No photos or videos yet</div>
            ) : (
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: '6px' }}>
                {mediaItems.map((m) => {
                  const src = m.mediaDataUrl || (m.thumbnailBase64 ? `data:image/jpeg;base64,${m.thumbnailBase64}` : '');
                  return (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => (m.type === 'PHOTO' && src ? onViewMedia(src, m.fileName) : onJumpToMessage(m.id))}
                      style={{
                        position: 'relative',
                        aspectRatio: '1 / 1',
                        borderRadius: '10px',
                        overflow: 'hidden',
                        background: 'var(--bg-elevated)',
                        border: '1px solid var(--border-subtle)',
                      }}
                    >
                      {src ? (
                        <img src={src} alt="" style={{ width: '100%', height: '100%', objectFit: 'cover' }} />
                      ) : m.type === 'VIDEO' ? (
                        <Film size={22} color="var(--hint)" />
                      ) : (
                        <ImageIcon size={22} color="var(--hint)" />
                      )}
                      {m.type === 'VIDEO' && (
                        <span
                          style={{
                            position: 'absolute',
                            bottom: 4,
                            right: 4,
                            background: 'rgba(0,0,0,0.65)',
                            color: '#fff',
                            borderRadius: 6,
                            padding: '2px 5px',
                            fontSize: 10,
                          }}
                        >
                          VIDEO
                        </span>
                      )}
                    </button>
                  );
                })}
              </div>
            )
          )}

          {tab === 'docs' && (
            docItems.length === 0 ? (
              <div className="wa-empty-hint">No documents shared yet</div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                {docItems.map((m) => (
                  <button
                    key={m.id}
                    type="button"
                    onClick={() => {
                      onClose();
                      onJumpToMessage(m.id);
                    }}
                    className="wa-list-row"
                  >
                    <FileText size={18} color="var(--accent)" />
                    <div style={{ flex: 1, minWidth: 0, textAlign: 'left' }}>
                      <div style={{ fontSize: '13.5px', fontWeight: 500, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {m.fileName || 'Document'}
                      </div>
                      <div style={{ fontSize: '11.5px', color: 'var(--hint)' }}>
                        {formatFileSize(m.sizeBytes)} · {new Date(m.timestamp).toLocaleDateString()}
                      </div>
                    </div>
                  </button>
                ))}
              </div>
            )
          )}

          {tab === 'links' && (
            linkItems.length === 0 ? (
              <div className="wa-empty-hint">No links shared yet</div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                {linkItems.map((item, idx) => (
                  <a
                    key={`${item.msgId}-${idx}`}
                    href={item.url}
                    target="_blank"
                    rel="noreferrer noopener"
                    className="wa-list-row"
                    style={{ textDecoration: 'none' }}
                  >
                    <Link2 size={16} color="var(--accent)" />
                    <div style={{ flex: 1, minWidth: 0 }}>
                      <div style={{ fontSize: '13px', color: 'var(--accent)', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {item.url}
                      </div>
                      <div style={{ fontSize: '11px', color: 'var(--hint)' }}>
                        {new Date(item.ts).toLocaleString()}
                      </div>
                    </div>
                    <ExternalLink size={14} color="var(--hint)" />
                  </a>
                ))}
              </div>
            )
          )}
        </div>
      </div>
    </div>
  );
};

export const StarredMessagesModal: React.FC<{
  messages: StoredMessage[];
  starredIds: string[];
  myUid: string;
  partnerName: string;
  onUnstar: (id: string) => void;
  onJumpToMessage: (id: string) => void;
  onClose: () => void;
}> = ({ messages, starredIds, myUid, partnerName, onUnstar, onJumpToMessage, onClose }) => {
  const starSet = useMemo(() => new Set(starredIds), [starredIds]);
  const items = useMemo(
    () => messages.filter((m) => !m.isDeleted && starSet.has(m.id)).reverse(),
    [messages, starSet]
  );

  return (
    <div className="wa-modal-backdrop" onClick={onClose}>
      <div className="wa-modal-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: '460px' }}>
        <div className="wa-modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', fontWeight: 700, fontSize: '16px' }}>
            <Star size={17} color="#f5b301" fill="#f5b301" />
            <span>Starred messages ({items.length})</span>
          </div>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={18} />
          </button>
        </div>

        <div style={{ padding: '12px', maxHeight: '60vh', overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: '8px' }}>
          {items.length === 0 ? (
            <div className="wa-empty-hint">No starred messages yet. Use the menu on any message to star it.</div>
          ) : (
            items.map((m) => (
              <div key={m.id} className="wa-list-row" style={{ alignItems: 'flex-start' }}>
                <button
                  type="button"
                  onClick={() => {
                    onClose();
                    onJumpToMessage(m.id);
                  }}
                  style={{ flex: 1, minWidth: 0, textAlign: 'left' }}
                >
                  <div style={{ fontSize: '11.5px', fontWeight: 600, color: 'var(--accent)', marginBottom: '2px' }}>
                    {m.senderUid === myUid ? 'You' : partnerName} · {new Date(m.timestamp).toLocaleString()}
                  </div>
                  <div style={{ fontSize: '13.5px', color: 'var(--text)', wordBreak: 'break-word' }}>
                    {m.text || m.fileName || m.type}
                  </div>
                </button>
                <button
                  type="button"
                  className="icon-btn"
                  title="Unstar"
                  onClick={() => onUnstar(m.id)}
                  style={{ width: 28, height: 28 }}
                >
                  <X size={14} />
                </button>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};

export const WallpaperPickerModal: React.FC<{
  theme: WaTheme;
  activeId: WaWallpaperId;
  onSelectPreset: (id: WaWallpaperId) => void;
  onSelectCustomImage: (dataUrl: string) => void;
  onClose: () => void;
}> = ({ theme, activeId, onSelectPreset, onSelectCustomImage, onClose }) => {
  const fileRef = useRef<HTMLInputElement>(null);
  return (
    <div className="wa-modal-backdrop" onClick={onClose}>
      <div className="wa-modal-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: '420px' }}>
        <div className="wa-modal-header">
          <span style={{ fontWeight: 700, fontSize: '16px' }}>Chat wallpaper</span>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={18} />
          </button>
        </div>
        <div style={{ padding: '14px', display: 'flex', flexDirection: 'column', gap: '12px' }}>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: '10px' }}>
            {WA_WALLPAPER_PRESETS.map((p) => {
              const selected = activeId === p.id;
              return (
                <button
                  key={p.id}
                  type="button"
                  onClick={() => onSelectPreset(p.id)}
                  style={{
                    position: 'relative',
                    height: '76px',
                    borderRadius: '12px',
                    background: theme === 'dark' ? p.darkBg : p.lightBg,
                    border: selected ? '2.5px solid var(--accent)' : '1px solid var(--border)',
                    display: 'flex',
                    alignItems: 'flex-end',
                    justifyContent: 'center',
                    padding: '6px',
                    overflow: 'hidden',
                  }}
                >
                  {selected && (
                    <span
                      style={{
                        position: 'absolute',
                        top: 6,
                        right: 6,
                        width: 18,
                        height: 18,
                        borderRadius: '50%',
                        background: 'var(--accent)',
                        color: '#fff',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      <Check size={11} />
                    </span>
                  )}
                  <span style={{ fontSize: '11.5px', fontWeight: 600, color: theme === 'dark' ? '#e9edef' : '#111b21' }}>
                    {p.label}
                  </span>
                </button>
              );
            })}
          </div>

          <input
            ref={fileRef}
            type="file"
            accept="image/jpeg,image/png,image/webp"
            hidden
            onChange={(e) => {
              const file = e.target.files?.[0];
              e.target.value = '';
              if (!file) return;
              if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) return;
              if (file.size > 3 * 1024 * 1024) return;
              const reader = new FileReader();
              reader.onload = () => {
                if (typeof reader.result === 'string' && /^data:image\/(jpeg|png|webp);base64,/i.test(reader.result)) {
                  onSelectCustomImage(reader.result);
                }
              };
              reader.readAsDataURL(file);
            }}
          />
          <button
            type="button"
            className="btn-secondary"
            style={{ width: '100%', height: '40px' }}
            onClick={() => fileRef.current?.click()}
          >
            <Upload size={15} /> Choose custom photo wallpaper
          </button>
        </div>
      </div>
    </div>
  );
};

export const DisappearingModal: React.FC<{
  value: DisappearingSec;
  onChange: (v: DisappearingSec) => void;
  onClose: () => void;
}> = ({ value, onChange, onClose }) => {
  const options: DisappearingSec[] = [86400, 604800, 7776000, 0];
  return (
    <div className="wa-modal-backdrop" onClick={onClose}>
      <div className="wa-modal-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: '380px' }}>
        <div className="wa-modal-header">
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', fontWeight: 700, fontSize: '16px' }}>
            <Clock size={17} color="var(--accent)" />
            <span>Disappearing messages</span>
          </div>
          <button type="button" className="icon-btn" onClick={onClose}>
            <X size={18} />
          </button>
        </div>
        <div style={{ padding: '14px', display: 'flex', flexDirection: 'column', gap: '8px' }}>
          <div style={{ fontSize: '12.5px', color: 'var(--hint)', lineHeight: '18px', marginBottom: '4px' }}>
            Auto-hide messages older than this duration on this device. Cloud backups stay safe unless you delete them.
          </div>
          {options.map((opt) => (
            <button
              key={opt}
              type="button"
              className="wa-list-row"
              onClick={() => {
                onChange(opt);
                onClose();
              }}
              style={{
                borderColor: value === opt ? 'var(--accent)' : 'var(--border-subtle)',
                background: value === opt ? 'var(--accent-glow)' : 'var(--bg-elevated)',
              }}
            >
              <span style={{ flex: 1, fontWeight: 600, fontSize: '14px', textAlign: 'left' }}>
                {formatDisappearingLabel(opt)}
              </span>
              {value === opt && <Check size={16} color="var(--accent)" />}
            </button>
          ))}
        </div>
      </div>
    </div>
  );
};
