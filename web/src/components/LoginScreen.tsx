import React, { useState } from 'react';
import { Eye, EyeOff, Heart, Lock, ShieldCheck, Sparkles } from 'lucide-react';
import { isFirebaseConfigured } from '../config';

interface LoginScreenProps {
  onLogin: (email: string, password: string) => Promise<void>;
  onStartDemoPreview?: () => void;
  error: string | null;
  loading: boolean;
}

export const LoginScreen: React.FC<LoginScreenProps> = ({
  onLogin,
  onStartDemoPreview,
  error,
  loading,
}) => {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const configured = isFirebaseConfigured();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.trim() || !password) return;
    await onLogin(email.trim(), password);
  };

  return (
    <div className="auth-stage">
      <div className="auth-card">
        <div
          style={{
            width: '62px',
            height: '62px',
            borderRadius: '20px',
            background: 'var(--accent-gradient)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            boxShadow: '0 12px 32px rgba(75,72,214,0.4)',
            marginBottom: '18px',
          }}
        >
          <Heart size={28} color="#FFFFFF" strokeWidth={2.2} />
        </div>

        <h1
          style={{
            fontSize: '30px',
            fontWeight: 700,
            letterSpacing: '-0.6px',
            marginBottom: '6px',
          }}
        >
          ChatMate
        </h1>
        <p style={{ fontSize: '13.5px', color: 'var(--hint)', marginBottom: '26px', textAlign: 'center' }}>
          Private end-to-end encrypted space for two
        </p>

        {!configured && (
          <div
            style={{
              width: '100%',
              background: 'rgba(82, 79, 226, 0.1)',
              border: '1px solid rgba(112, 107, 245, 0.28)',
              borderRadius: '12px',
              padding: '10px 12px',
              fontSize: '12px',
              lineHeight: '17px',
              color: 'var(--text-secondary)',
              textAlign: 'center',
              marginBottom: '16px',
            }}
          >
            Add your Firebase Web config to <code>web/.env.local</code> to sign in live.
          </div>
        )}

        <form
          onSubmit={handleSubmit}
          style={{ width: '100%', display: 'flex', flexDirection: 'column', gap: '12px' }}
        >
          <div className="field-wrap">
            <input
              type="email"
              className="field-input"
              placeholder="Email address"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              autoComplete="email"
            />
          </div>

          <div className="field-wrap">
            <input
              type={showPassword ? 'text' : 'password'}
              className="field-input"
              placeholder="Password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="current-password"
              style={{ paddingRight: '44px' }}
            />
            <button
              type="button"
              aria-label={showPassword ? 'Hide password' : 'Show password'}
              onClick={() => setShowPassword((v) => !v)}
              style={{
                position: 'absolute',
                right: '8px',
                width: '32px',
                height: '32px',
                borderRadius: '8px',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                color: 'var(--hint)',
              }}
            >
              {showPassword ? <EyeOff size={17} /> : <Eye size={17} />}
            </button>
          </div>

          {error && (
            <div
              style={{
                background: 'var(--danger-bg)',
                color: 'var(--danger)',
                fontSize: '12.5px',
                borderRadius: '10px',
                padding: '9px 12px',
                textAlign: 'center',
              }}
            >
              {error}
            </div>
          )}

          <button
            type="submit"
            disabled={loading}
            className="btn-primary"
            style={{ width: '100%', marginTop: '6px' }}
          >
            <Lock size={16} />
            {loading ? 'Signing in…' : 'Sign in'}
          </button>
        </form>

        {import.meta.env.DEV && onStartDemoPreview && (
          <button
            type="button"
            onClick={onStartDemoPreview}
            className="btn-secondary"
            style={{ width: '100%', marginTop: '10px', fontSize: '13.5px' }}
          >
            <Sparkles size={15} color="#706bf5" />
            Preview UI locally (demo mode)
          </button>
        )}

        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            gap: '6px',
            marginTop: '22px',
            fontSize: '11.5px',
            color: 'var(--hint)',
          }}
        >
          <ShieldCheck size={14} color="#3ddc84" />
          <span>ECDH P-256 · AES-256-GCM encrypted</span>
        </div>
      </div>
    </div>
  );
};
