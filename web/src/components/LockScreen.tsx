import React, { useMemo, useState } from 'react';
import { Delete, Lock, Shuffle } from 'lucide-react';

interface LockScreenProps {
  lockEpoch: number;
  pinLength: 4 | 6;
  onVerifyPin: (pin: string) => Promise<{ ok: boolean; lockoutSeconds?: number }>;
}

function shuffleDigits(): number[] {
  const arr = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9];
  const rand = new Uint32Array(arr.length);
  crypto.getRandomValues(rand);
  for (let i = arr.length - 1; i > 0; i--) {
    const j = rand[i] % (i + 1);
    [arr[i], arr[j]] = [arr[j], arr[i]];
  }
  return arr;
}

export const LockScreen: React.FC<LockScreenProps> = ({ lockEpoch, pinLength, onVerifyPin }) => {
  const digits = useMemo(() => shuffleDigits(), [lockEpoch]);
  const [entered, setEntered] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [shaking, setShaking] = useState(false);

  const handleDigit = async (digit: number) => {
    if (entered.length >= pinLength) return;
    setError(null);
    const next = entered + digit;
    setEntered(next);
    if (next.length === pinLength) {
      const res = await onVerifyPin(next);
      if (!res.ok) {
        setError(
          res.lockoutSeconds && res.lockoutSeconds > 0
            ? `Too many attempts. Try again in ${res.lockoutSeconds}s.`
            : 'Wrong PIN. Try again.'
        );
        setShaking(true);
        setTimeout(() => {
          setShaking(false);
          setEntered('');
        }, 320);
      }
    }
  };

  return (
    <div className="auth-stage">
      <div className="auth-card" style={{ maxWidth: '370px', padding: '32px 26px 28px' }}>
        <div
          style={{
            width: '58px',
            height: '58px',
            borderRadius: '50%',
            background: 'var(--accent-gradient)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            boxShadow: '0 10px 28px rgba(75,72,214,0.38)',
            marginBottom: '14px',
          }}
        >
          <Lock size={25} color="#FFFFFF" />
        </div>

        <h2 style={{ fontSize: '20px', fontWeight: 600, letterSpacing: '-0.3px' }}>
          ChatMate is locked
        </h2>
        <div
          style={{
            display: 'inline-flex',
            alignItems: 'center',
            gap: '5px',
            marginTop: '8px',
            padding: '4px 10px',
            borderRadius: '999px',
            background: 'rgba(255,255,255,0.05)',
            border: '1px solid var(--border-subtle)',
            fontSize: '11.5px',
            color: 'var(--hint)',
          }}
        >
          <Shuffle size={12} color="#706bf5" />
          <span>{pinLength}-digit randomized keypad</span>
        </div>

        <div
          className={shaking ? 'pin-shake' : undefined}
          style={{ display: 'flex', gap: '16px', margin: '24px 0 8px' }}
        >
          {Array.from({ length: pinLength }).map((_, idx) => {
            const filled = idx < entered.length;
            return (
              <div
                key={idx}
                style={{
                  width: '15px',
                  height: '15px',
                  borderRadius: '50%',
                  background: error
                    ? 'var(--danger)'
                    : filled
                      ? 'var(--accent-bright)'
                      : 'rgba(255,255,255,0.08)',
                  border: `1.5px solid ${
                    error ? 'var(--danger)' : filled ? 'var(--accent-bright)' : 'var(--border)'
                  }`,
                  boxShadow: filled && !error ? '0 0 12px rgba(112,107,245,0.6)' : 'none',
                  transition: 'all 0.14s ease',
                  transform: filled ? 'scale(1.12)' : 'scale(1)',
                }}
              />
            );
          })}
        </div>

        <p style={{ fontSize: '12px', color: 'var(--danger)', height: '18px', marginBottom: '8px' }}>
          {error || ''}
        </p>

        <div
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(3, 72px)',
            gap: '13px 18px',
          }}
        >
          {digits.slice(0, 9).map((d) => (
            <button
              key={d}
              type="button"
              className="pin-key"
              onClick={() => handleDigit(d)}
            >
              {d}
            </button>
          ))}

          <div />

          <button
            type="button"
            className="pin-key"
            onClick={() => handleDigit(digits[9])}
          >
            {digits[9]}
          </button>

          <button
            type="button"
            className="pin-key"
            aria-label="Delete digit"
            onClick={() => {
              setEntered((prev) => prev.slice(0, -1));
              setError(null);
            }}
          >
            <Delete size={22} />
          </button>
        </div>
      </div>
    </div>
  );
};
