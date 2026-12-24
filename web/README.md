# ChatMate Web

Dark Instagram-style web companion for ChatMate (`React + TypeScript + Vite + Firebase + Web Crypto + IndexedDB`).

## Setup (Local — Never commit `.env.local`)
1. Copy [`web/.env.example`](.env.example) to `web/.env.local` (already gitignored).
2. Add your **Firebase Web App config** (from Firebase Console → Project Settings → Your apps → Add Web app), plus your Supabase URL/key and the two allowed UIDs.
3. Install & run locally:
   ```powershell
   cd web
   npm.cmd install
   npm.cmd run dev
   ```
4. Production build:
   ```powershell
   npm.cmd run build
   ```
   Output goes to `web/dist/` (ready for Firebase Hosting, Vercel, Netlify, or Cloudflare Pages).

## Features
- **Email/password login** restricted to the exact two allowed Firebase UIDs (no sign-up).
- **Live presence & typing indicator** synced with the Android app (animated 3-dot bouncing bubble + heartbeat + auto-timeout).
- **Settings**:
  - Profile photo edit with interactive **circular Crop & Zoom** (drag, wheel, slider, Reset) — syncs live to Android!
  - Display name edit (syncs live to Android!)
  - Email edit (`verifyBeforeUpdateEmail`) & Password change (with current password re-authentication)
  - **App PIN lock** (4 or 6 digits, PBKDF2-SHA256 hashed) with **randomly shuffled keypad** on every lock / tab hide
  - **Encrypted `.cmbak` Backup & Restore** — 100% byte-for-byte compatible with Android's Google Drive encrypted backups (`PBKDF2-SHA256` + `AES-256-GCM` + `GZIP`)
