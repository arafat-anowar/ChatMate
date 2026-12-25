# ChatMate Cloudflare R2 E2EE Media Worker (10 GB Free · $0 Egress)

Deploy this zero-dependency Worker in front of your private Cloudflare R2 bucket so **no R2 secrets ever live inside the Android APK or Web app**.

## Quick Setup (Dashboard — 3 minutes)

1. **Create R2 Bucket:**
   - Go to **Cloudflare Dashboard → R2 → Create bucket**
   - Name: `chatmate-media` (keep it **private** — do NOT enable public access).
2. **Create Worker:**
   - Go to **Workers & Pages → Create → Create Worker**
   - Name: `chatmate-r2-worker` → **Deploy** → **Edit code**
   - Replace the code with the contents of `worker.js` and click **Deploy**.
3. **Bind R2 & Add Variables:**
   - In the Worker → **Settings → Bindings → Add → R2 bucket**:
     - Variable name: `MEDIA_BUCKET`
     - R2 bucket: `chatmate-media`
   - *(Replaces Firestore daily limits with 5M reads/day + 100K writes/day FREE!)*:
     - Go to **Storage & Databases → D1 SQL Database → Create** (name: `chatmate-db`).
     - In the Worker → **Settings → Bindings → Add → D1 database**:
       - Variable name: `CHAT_DB`
       - D1 database: `chatmate-db`
     - Tables auto-create on first request (SQL reference in `schema.sql`).
   - In the Worker → **Settings → Variables and Secrets**:
     - `FIREBASE_PROJECT_ID` = `your-firebase-project-id`
     - `ALLOWED_UID_A` = UID of user A
     - `ALLOWED_UID_B` = UID of user B
     - `ALLOWED_ORIGIN` = `https://arafat-anowar.github.io`
     - *(Optional — for WhatsApp-style QR linked-device login on Web):* add **encrypted Secret** `FIREBASE_SERVICE_ACCOUNT_JSON` with the contents of your Firebase Admin service account JSON. Never commit or put this JSON inside Android/Web code.
4. **Connect to Android & Web:**
   - Copy your Worker URL (e.g. `https://chatmate-r2-worker.<subdomain>.workers.dev`).
   - **Android (`local.properties`):** add `R2_WORKER_URL=https://chatmate-r2-worker.<subdomain>.workers.dev`
   - **Web (GitHub Repository Secrets):** add `VITE_R2_WORKER_URL` = same URL, then re-run GitHub Pages deploy!
