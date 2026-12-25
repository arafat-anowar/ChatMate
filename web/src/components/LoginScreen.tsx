import React, { useCallback, useEffect, useRef, useState } from 'react';
import QRCode from 'qrcode';
import { Heart, Loader2, RefreshCw, ShieldCheck, Smartphone, Sparkles } from 'lucide-react';
import {
  QrLinkSession,
  isQrLinkConfigured,
  pollQrLinkSession,
  startQrLinkSession,
} from '../lib/qrLink';

interface LoginScreenProps {
  onLinked: (
    uid: string,
    customToken: string,
    historyKeyBase64: string | null,
    syncCtx?: { sessionId: string; androidEcdhPubKey: string; privateKey: CryptoKey }
  ) => Promise<void>;
  onStartDemoPreview?: () => void;
  error: string | null;
}

export const LoginScreen: React.FC<LoginScreenProps> = ({
  onLinked,
  onStartDemoPreview,
  error,
}) => {
  const [qrDataUrl, setQrDataUrl] = useState<string | null>(null);
  const [status, setStatus] = useState<'loading' | 'waiting' | 'linking' | 'expired' | 'error'>('loading');
  const [localError, setLocalError] = useState<string | null>(null);
  const [qrLinkReady, setQrLinkReady] = useState<boolean>(true);
  const [secondsLeft, setSecondsLeft] = useState<number>(120);
  const sessionRef = useRef<QrLinkSession | null>(null);
  const pollTimerRef = useRef<number | null>(null);
  const countdownRef = useRef<number | null>(null);
  const mountedRef = useRef(true);

  const clearTimers = () => {
    if (pollTimerRef.current !== null) {
      window.clearInterval(pollTimerRef.current);
      pollTimerRef.current = null;
    }
    if (countdownRef.current !== null) {
      window.clearInterval(countdownRef.current);
      countdownRef.current = null;
    }
  };

  const initSession = useCallback(async () => {
    clearTimers();
    setLocalError(null);
    setStatus('loading');
    setQrDataUrl(null);

    if (!isQrLinkConfigured()) {
      setStatus('error');
      setLocalError('Set VITE_R2_WORKER_URL in web/.env.local to enable live QR linking.');
      return;
    }

    try {
      const session = await startQrLinkSession();
      if (!mountedRef.current) return;
      sessionRef.current = session;
      setQrLinkReady(session.qrLinkReady);

      const url = await QRCode.toDataURL(session.qrPayload, {
        width: 240,
        margin: 2,
        color: {
          dark: '#0E0E18',
          light: '#FFFFFF',
        },
        errorCorrectionLevel: 'M',
      });
      if (!mountedRef.current) return;
      setQrDataUrl(url);
      setStatus('waiting');
      setSecondsLeft(Math.max(0, Math.floor((session.expiresAt - Date.now()) / 1000)));

      countdownRef.current = window.setInterval(() => {
        const left = Math.max(0, Math.floor((session.expiresAt - Date.now()) / 1000));
        setSecondsLeft(left);
        if (left <= 0) {
          clearTimers();
          setStatus('expired');
        }
      }, 1000);

      pollTimerRef.current = window.setInterval(async () => {
        const active = sessionRef.current;
        if (!active) return;
        try {
          const res = await pollQrLinkSession(active);
          if (!mountedRef.current) return;
          if (res.status === 'expired') {
            clearTimers();
            setStatus('expired');
          } else if (res.status === 'approved') {
            clearTimers();
            setStatus('linking');
            try {
              await onLinked(res.uid, res.customToken, res.historyKeyBase64, {
                sessionId: res.sessionId,
                androidEcdhPubKey: res.androidEcdhPubKey,
                privateKey: res.privateKey,
              });
            } catch (linkErr) {
              if (!mountedRef.current) return;
              setStatus('error');
              setLocalError(
                linkErr instanceof Error ? linkErr.message : 'Failed to finish linking device.'
              );
            }
          }
        } catch {
          // Keep polling through brief network blips
        }
      }, 2000);
    } catch (err) {
      if (!mountedRef.current) return;
      setStatus('error');
      setLocalError(err instanceof Error ? err.message : 'Could not start QR session.');
    }
  }, [onLinked]);

  useEffect(() => {
    mountedRef.current = true;
    void initSession();
    return () => {
      mountedRef.current = false;
      clearTimers();
    };
  }, [initSession]);

  const combinedError = localError || error;
  const pct = Math.max(0, Math.min(100, (secondsLeft / 120) * 100));

  return (
    <div
      className="auth-stage"
      style={{
        background:
          'radial-gradient(ellipse 65% 55% at 50% -5%, rgba(82,79,226,0.22), transparent 65%), radial-gradient(ellipse 45% 45% at 85% 95%, rgba(102,94,233,0.12), transparent 60%), var(--bg)',
      }}
    >
      <div
        className="auth-card"
        style={{
          maxWidth: '760px',
          width: 'min(94vw, 760px)',
          padding: '30px 32px',
          borderRadius: '26px',
          background: 'rgba(18, 18, 22, 0.82)',
          backdropFilter: 'blur(24px)',
          WebkitBackdropFilter: 'blur(24px)',
          border: '1px solid rgba(255,255,255,0.09)',
          boxShadow: '0 28px 80px rgba(0,0,0,0.6)',
          display: 'flex',
          flexDirection: 'column',
          gap: '26px',
        }}
      >
        {/* Minimal brand header */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', width: '100%' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
            <div
              style={{
                width: '42px',
                height: '42px',
                borderRadius: '14px',
                background: 'var(--accent-gradient)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                boxShadow: '0 8px 24px rgba(82,79,226,0.42)',
                flexShrink: 0,
              }}
            >
              <Heart size={20} color="#FFFFFF" strokeWidth={2.2} />
            </div>
            <div>
              <div style={{ fontSize: '19px', fontWeight: 700, letterSpacing: '-0.4px' }}>
                ChatMate Web
              </div>
              <div style={{ fontSize: '12px', color: 'var(--hint)' }}>
                Linked directly with your phone
              </div>
            </div>
          </div>

          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: '6px',
              padding: '5px 11px',
              borderRadius: '999px',
              background: 'rgba(61, 220, 132, 0.1)',
              border: '1px solid rgba(61, 220, 132, 0.22)',
              fontSize: '11.5px',
              fontWeight: 500,
              color: '#3ddc84',
            }}
          >
            <ShieldCheck size={13} />
            <span>E2EE</span>
          </div>
        </div>

        {/* Main 2-column pairing layout */}
        <div
          style={{
            display: 'flex',
            flexWrap: 'wrap',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: '28px',
            width: '100%',
          }}
        >
          {/* Left: steps */}
          <div style={{ flex: '1 1 290px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
            <div>
              <h1 style={{ fontSize: '26px', fontWeight: 700, letterSpacing: '-0.5px', lineHeight: 1.2 }}>
                Link your browser
              </h1>
              <p style={{ fontSize: '13.5px', color: 'var(--hint)', marginTop: '6px', lineHeight: '19px' }}>
                No email or password needed on PC. Scan once with your phone to sync everything.
              </p>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '12px' }}>
              {[
                { n: '1', text: <>Open <b style={{ color: 'var(--text)' }}>Screen Recorder</b> on your phone</> },
                { n: '2', text: <>Go to <b style={{ color: 'var(--text)' }}>Settings → Linked devices</b></> },
                { n: '3', text: <>Tap <b style={{ color: 'var(--text)' }}>Link a device</b> and scan the QR</> },
              ].map((step) => (
                <div key={step.n} style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                  <span
                    style={{
                      width: '26px',
                      height: '26px',
                      borderRadius: '50%',
                      background: 'rgba(82, 79, 226, 0.18)',
                      border: '1px solid rgba(112, 107, 245, 0.35)',
                      color: '#8f9dff',
                      fontSize: '12px',
                      fontWeight: 700,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      flexShrink: 0,
                    }}
                  >
                    {step.n}
                  </span>
                  <span style={{ fontSize: '13.5px', color: 'var(--text-secondary)', lineHeight: '19px' }}>
                    {step.text}
                  </span>
                </div>
              ))}
            </div>

            {!qrLinkReady && status === 'waiting' && (
              <div
                style={{
                  background: 'rgba(255, 196, 61, 0.09)',
                  border: '1px solid rgba(255, 196, 61, 0.28)',
                  color: '#ffd666',
                  fontSize: '12px',
                  lineHeight: '17px',
                  borderRadius: '12px',
                  padding: '9px 12px',
                }}
              >
                Add Worker secret <code>FIREBASE_SERVICE_ACCOUNT_JSON</code> in Cloudflare Dashboard to complete live sign-in.
              </div>
            )}

            {combinedError && (
              <div
                style={{
                  background: 'var(--danger-bg)',
                  color: 'var(--danger)',
                  fontSize: '12.5px',
                  borderRadius: '12px',
                  padding: '9px 12px',
                }}
              >
                {combinedError}
              </div>
            )}

            {import.meta.env.DEV && onStartDemoPreview && (
              <button
                type="button"
                onClick={onStartDemoPreview}
                className="btn-secondary"
                style={{ alignSelf: 'flex-start', padding: '0 16px', height: '38px', fontSize: '12.5px', borderRadius: '12px' }}
              >
                <Sparkles size={14} color="#706bf5" />
                Preview UI locally
              </button>
            )}
          </div>

          {/* Right: glass-framed QR card */}
          <div
            style={{
              flex: '0 0 auto',
              margin: '0 auto',
              display: 'flex',
              flexDirection: 'column',
              alignItems: 'center',
              gap: '12px',
              padding: '16px',
              borderRadius: '24px',
              background: 'rgba(255,255,255,0.03)',
              border: '1px solid rgba(255,255,255,0.08)',
            }}
          >
            <div
              style={{
                position: 'relative',
                width: '238px',
                height: '238px',
                borderRadius: '18px',
                background: '#FFFFFF',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                padding: '10px',
                boxShadow: '0 14px 40px rgba(82,79,226,0.22)',
                overflow: 'hidden',
              }}
            >
              {qrDataUrl && (
                <img
                  src={qrDataUrl}
                  alt="Scan to link ChatMate Web"
                  style={{
                    width: '218px',
                    height: '218px',
                    display: 'block',
                    filter: status === 'expired' || status === 'linking' ? 'blur(5px)' : 'none',
                    opacity: status === 'expired' ? 0.3 : 1,
                    transition: 'filter 0.2s ease, opacity 0.2s ease',
                  }}
                />
              )}

              {(status === 'loading' || status === 'linking') && (
                <div
                  style={{
                    position: 'absolute',
                    inset: 0,
                    background: 'rgba(12,12,18,0.78)',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: '10px',
                    color: '#FFFFFF',
                    fontSize: '13px',
                    fontWeight: 600,
                  }}
                >
                  <Loader2 size={26} className="spin" color="#8f9dff" />
                  <span>{status === 'loading' ? 'Generating QR…' : 'Linking & syncing…'}</span>
                </div>
              )}

              {(status === 'expired' || status === 'error') && (
                <button
                  type="button"
                  onClick={() => void initSession()}
                  style={{
                    position: 'absolute',
                    inset: 0,
                    background: 'rgba(12,12,18,0.85)',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: '8px',
                    color: '#FFFFFF',
                    fontSize: '13px',
                    fontWeight: 600,
                    cursor: 'pointer',
                  }}
                >
                  <RefreshCw size={24} color="#8f9dff" />
                  <span>{status === 'expired' ? 'Tap to refresh QR' : 'Retry QR'}</span>
                </button>
              )}
            </div>

            {/* Countdown bar */}
            {status === 'waiting' && (
              <div
                style={{
                  width: '100%',
                  height: '3px',
                  borderRadius: '999px',
                  background: 'rgba(255,255,255,0.08)',
                  overflow: 'hidden',
                }}
              >
                <div
                  style={{
                    width: `${pct}%`,
                    height: '100%',
                    background: 'var(--accent-gradient)',
                    transition: 'width 1s linear',
                  }}
                />
              </div>
            )}

            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                width: '100%',
                fontSize: '12px',
                color: status === 'waiting' ? '#3ddc84' : 'var(--hint)',
              }}
            >
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: '6px' }}>
                <Smartphone size={13} />
                {status === 'waiting'
                  ? `Waiting (${secondsLeft}s)`
                  : status === 'linking'
                    ? 'Syncing chats…'
                    : status === 'expired'
                      ? 'Expired'
                      : status === 'loading'
                        ? 'Connecting…'
                        : 'Unavailable'}
              </span>
              <button
                type="button"
                onClick={() => void initSession()}
                title="Refresh QR code"
                style={{
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: '4px',
                  fontSize: '11.5px',
                  color: '#8f9dff',
                  padding: '2px 6px',
                  borderRadius: '6px',
                }}
              >
                <RefreshCw size={12} /> Refresh
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
};
