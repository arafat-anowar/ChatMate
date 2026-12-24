import React, { useMemo, useState } from 'react';
import { Delete, Lock } from 'lucide-react';

interface LockScreenProps {
  lockEpoch: number;
  pinLength: 4 | 6;
  onVerifyPin: (pin: string) => Promise<boolean>;
}

function shuffleDigits(): number[] {
  const arr = [0, 1, 2, 3, 4, 5, 6, 7, 8, 9];
  for (let i = arr.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [arr[i], arr[j]] = [arr[j], arr[i]];
  }
  return arr;
}

export const LockScreen: React.FC<LockScreenProps> = ({ lockEpoch, pinLength, onVerifyPin }) => {
  const digits = useMemo(() => shuffleDigits(), [lockEpoch]);
  const [entered, setEntered] = useState('');
  const [error, setError] = useState<string | null>(null);

  const handleDigit = async (digit: number) => {
    if (entered.length >= pinLength) return;
    setError(null);
    const next = entered + digit;
    setEntered(next);
    if (next.length === pinLength) {
      const ok = await onVerifyPin(next);
      if (!ok) {
        setError('Wrong PIN. Try again.');
        setEntered('');
      }
    }
  };

  return (
    <div
      style={{
        height: '100dvh',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        background: 'var(--bg)',
        padding: '24px',
        gap: '14px',
      }}
    >
      <div
        style={{
          width: '64px',
          height: '64px',
          borderRadius: '50%',
          background: 'var(--accent)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <Lock size={28} color="#F5F5F5" />
      </div>

      <h2 style={{ fontSize: '20px', fontWeight: 600 }}>ChatMate is locked</h2>
      <p style={{ fontSize: '12px', color: 'var(--hint)' }}>
        Enter your {pinLength}-digit PIN (randomized keypad)
      </p>

      <div style={{ display: 'flex', gap: '16px', margin: '10px 0 4px' }}>
        {Array.from({ length: pinLength }).map((_, idx) => {
          const filled = idx < entered.length;
          return (
            <div
              key={idx}
              style={{
                width: '15px',
                height: '15px',
                borderRadius: '50%',
                background: filled ? 'var(--accent)' : 'var(--surface)',
                border: `1.5px solid ${error ? 'var(--danger)' : filled ? 'var(--accent)' : 'var(--border)'}`,
              }}
            />
          );
        })}
      </div>

      <p style={{ fontSize: '12px', color: 'var(--danger)', height: '16px' }}>{error || ''}</p>

      <div
        style={{
          display: 'grid',
          gridTemplateColumns: 'repeat(3, 72px)',
          gap: '14px 22px',
          marginTop: '6px',
        }}
      >
        {digits.slice(0, 9).map((d) => (
          <button
            key={d}
            type="button"
            onClick={() => handleDigit(d)}
            style={{
              width: '72px',
              height: '72px',
              borderRadius: '50%',
              background: 'var(--surface)',
              border: '1px solid var(--border)',
              fontSize: '25px',
              fontWeight: 500,
            }}
          >
            {d}
          </button>
        ))}

        <div />

        <button
          type="button"
          onClick={() => handleDigit(digits[9])}
          style={{
            width: '72px',
            height: '72px',
            borderRadius: '50%',
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            fontSize: '25px',
            fontWeight: 500,
          }}
        >
          {digits[9]}
        </button>

        <button
          type="button"
          aria-label="Delete digit"
          onClick={() => {
            setEntered((prev) => prev.slice(0, -1));
            setError(null);
          }}
          style={{
            width: '72px',
            height: '72px',
            borderRadius: '50%',
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          <Delete size={22} />
        </button>
      </div>
    </div>
  );
};
