import React, { useState } from 'react';
import { isFirebaseConfigured } from '../config';

interface LoginScreenProps {
  onLogin: (email: string, password: string) => Promise<void>;
  error: string | null;
  loading: boolean;
}

export const LoginScreen: React.FC<LoginScreenProps> = ({ onLogin, error, loading }) => {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const configured = isFirebaseConfigured();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!email.trim() || !password) return;
    await onLogin(email.trim(), password);
  };

  return (
    <div
      style={{
        height: '100dvh',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '24px',
        background: 'var(--bg)',
      }}
    >
      <form
        onSubmit={handleSubmit}
        style={{
          width: '100%',
          maxWidth: '340px',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          gap: '12px',
        }}
      >
        <h1 style={{ fontSize: '36px', fontWeight: 600, marginBottom: '24px', letterSpacing: '-0.5px' }}>
          ChatMate
        </h1>

        {!configured && (
          <div
            style={{
              width: '100%',
              background: 'var(--surface)',
              border: '1px solid var(--border)',
              borderRadius: '10px',
              padding: '12px',
              fontSize: '12px',
              color: 'var(--hint)',
              textAlign: 'center',
              marginBottom: '6px',
            }}
          >
            Backend config missing — copy <code>web/.env.example</code> to <code>web/.env.local</code> and add your Firebase Web keys.
          </div>
        )}

        <input
          type="email"
          placeholder="Email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          autoComplete="email"
          style={{
            width: '100%',
            height: '50px',
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            borderRadius: '10px',
            padding: '0 16px',
            fontSize: '15px',
            outline: 'none',
          }}
        />

        <input
          type="password"
          placeholder="Password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          autoComplete="current-password"
          style={{
            width: '100%',
            height: '50px',
            background: 'var(--surface)',
            border: '1px solid var(--border)',
            borderRadius: '10px',
            padding: '0 16px',
            fontSize: '15px',
            outline: 'none',
          }}
        />

        {error && (
          <p style={{ color: 'var(--danger)', fontSize: '12px', textAlign: 'center', width: '100%' }}>
            {error}
          </p>
        )}

        <button
          type="submit"
          disabled={loading}
          style={{
            width: '100%',
            height: '48px',
            marginTop: '8px',
            borderRadius: '10px',
            background: 'var(--accent)',
            color: 'var(--text)',
            fontSize: '15px',
            fontWeight: 600,
          }}
        >
          {loading ? 'Signing in…' : 'Log in'}
        </button>
      </form>
    </div>
  );
};
