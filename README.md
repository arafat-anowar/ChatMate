# ChatMate

A private 1-to-1 end-to-end encrypted Android chat app for two people (`com.veylco.chatmate`).

> **Security notice:** Never commit real Firebase/Supabase IDs, `app/google-services.json`, `local.properties`, `.env`, signing keystores (`.jks`), or Firebase service account JSON files to GitHub. All of these are already blocked by [`.gitignore`](.gitignore).

## Planning Docs
- [01-requirements.md](01-requirements.md) — Functional, security, and storage requirements
- [02-antigravity-prompt.md](02-antigravity-prompt.md) — Implementation specification and Windows roadmap
- [03-design-spec.md](03-design-spec.md) — Colors, typography, and screen specs (`UI/` mockups)

## Architecture Overview
- **Android UI:** Kotlin, Jetpack Compose, Material 3 (dark Instagram-style DM layout), MVVM, Coroutines/Flow
- **E2EE:** Google Tink (`ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM` hybrid keys stored in Android Keystore; per-file random `AES-256-GCM` keys for media; 60-digit symmetric safety code)
- **Local storage:** Room encrypted with SQLCipher (indexed for fast Paging 3 loading of 30 messages at a time; rows are decrypted only as loaded and cleared from memory/cache on lock). Encrypted media files live permanently in app-private `filesDir/media/` (never `cacheDir`).
- **Temporary cloud relay:**
  - Firebase Auth (email/password, no sign-up, exactly 2 allowed UIDs)
  - Cloud Firestore (`users`, `relay`, `events` — relay docs deleted immediately after receiver saves locally; 7-day TTL expiry)
  - Firebase Cloud Messaging (data-only, high-priority, contentless `"New message"` notification even in foreground)
  - Supabase Storage (private bucket `chatmate-media`, short-lived signed URLs, Firebase third-party auth)
  - Supabase Edge Function (`send-push`) verifying the sender's Firebase ID token and sending FCM HTTP v1 pushes
- **Privacy:** `FLAG_SECURE` (blocks screenshots and recent-apps preview), Android backup disabled, biometric lock with device PIN fallback (without re-locking during the app's own camera/picker/permission dialogs), Instagram button opens `https://www.instagram.com` in a Chrome Custom Tab (no WebView).

---

## Step-by-Step Manual Setup (Firebase + Supabase)

### 1. Create the Firebase Project
1. Go to [Firebase Console](https://console.firebase.google.com/) and create a new project (e.g., `chatmate-private`).
2. Add an **Android app** with package name **`com.veylco.chatmate`**.
3. Download **`google-services.json`** and place it locally at:
   ```text
   app/google-services.json
   ```
   *(Already gitignored — never push this file to GitHub.)*
4. Enable **Authentication → Sign-in method → Email/Password**.
5. Manually create **exactly two user accounts** under **Authentication → Users** (there is no sign-up screen in the app).
6. Copy both users' **UIDs** (`ALLOWED_UID_A` and `ALLOWED_UID_B`).
7. Set the Firebase Auth custom claim `"role": "authenticated"` on both users (required by Supabase third-party auth). You can do this once using Firebase Admin SDK locally (do **not** commit the script or service account JSON):
   ```js
   const admin = require("firebase-admin");
   admin.initializeApp({ credential: admin.credential.cert(require("./service-account.json")) });
   for (const uid of ["YOUR_FIRST_USER_FIREBASE_UID", "YOUR_SECOND_USER_FIREBASE_UID"]) {
     admin.auth().setCustomUserClaims(uid, { role: "authenticated" });
   }
   ```
8. Enable **Cloud Firestore** in **production mode**.
9. Replace the two placeholder UIDs in `firebase/firestore.rules` locally (don't commit real UIDs), then deploy rules and indexes:
   ```powershell
   firebase deploy --only firestore:rules,firestore:indexes
   ```
10. Generate a **Firebase Service Account JSON** (Project Settings → Service accounts → Generate new private key) for the Supabase Edge Function secret only. **Never** put this file in the Android app or Git.

### 2. Create the Supabase Project
1. Go to [Supabase Dashboard](https://supabase.com/dashboard) and create a free-tier project.
2. Under **Authentication → Sign In / Providers → Third-Party Auth**, add **Firebase Auth** and enter your **Firebase Project ID**.
3. Open **SQL Editor**, paste [`supabase/schema_and_policies.sql`](supabase/schema_and_policies.sql), replace `YOUR_FIRST_USER_FIREBASE_UID` and `YOUR_SECOND_USER_FIREBASE_UID` with your two real UIDs, and run it.
   - This creates the private `chatmate-media` bucket (25 MB limit, `application/octet-stream` only) and enforces strict two-UID policies.
4. Copy these values from **Project Settings → API**:
   - **Project URL** (`https://<ref>.supabase.co`)
   - **Anon / Publishable Key**

### 3. Deploy the Supabase Edge Function (`send-push`)
1. Install the Supabase CLI and log in (`supabase login`).
2. Link your project:
   ```powershell
   supabase link --project-ref YOUR_PROJECT_REF
   ```
3. Set the required secrets (never commit these):
   ```powershell
   supabase secrets set FIREBASE_PROJECT_ID=YOUR_FIREBASE_PROJECT_ID
   supabase secrets set ALLOWED_UID_A=YOUR_FIRST_USER_FIREBASE_UID
   supabase secrets set ALLOWED_UID_B=YOUR_SECOND_USER_FIREBASE_UID
   supabase secrets set FIREBASE_SERVICE_ACCOUNT_JSON="$(Get-Content -Raw path\to\service-account.json)"
   ```
4. Deploy the function (Firebase JWT verification happens inside the function code):
   ```powershell
   supabase functions deploy send-push --no-verify-jwt
   ```

### 4. Configure `local.properties` (Local Only — Gitignored)
Copy [`local.properties.example`](local.properties.example) to `local.properties` and fill in your real values:
- `sdk.dir`
- `SUPABASE_URL`
- `SUPABASE_ANON_KEY`
- `SUPABASE_MEDIA_BUCKET=chatmate-media`
- `SUPABASE_PUSH_FUNCTION_URL=https://YOUR_PROJECT_REF.supabase.co/functions/v1/send-push`
- `ALLOWED_UID_A`
- `ALLOWED_UID_B`

*(If you also want to verify placeholders for `google-services.json`, see [`app/google-services.json.example`](app/google-services.json.example).)*

---

## Building a Signed Release APK
1. Generate a release keystore **outside** the repository folder:
   ```powershell
   keytool -genkey -v -keystore C:\secure\chatmate-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias chatmate
   ```
2. Back up the keystore and passwords somewhere safe (losing it prevents installing updates).
3. Add these lines to your gitignored `local.properties`:
   ```properties
   KEYSTORE_FILE=C\:\\secure\\chatmate-release.jks
   KEYSTORE_PASSWORD=YOUR_KEYSTORE_PASSWORD
   KEY_ALIAS=chatmate
   KEY_PASSWORD=YOUR_KEY_PASSWORD
   ```
4. Build the release APK:
   ```powershell
   gradle assembleRelease
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`

---

## Two-Phone Acceptance Test Checklist
- [ ] **Third account blocked:** A third Firebase user cannot log in or read/write Firestore/Storage/Edge Function.
- [ ] **Encrypted relay deleted:** Send a text and a photo; confirm Firestore `relay/{id}` is unreadable ciphertext while in transit and disappears (along with the Supabase object) right after the receiver saves it locally.
- [ ] **Contentless notification:** Send messages with the receiver locked, in background, and with the chat screen open. Every notification shows only `"ChatMate"` and `"New message"` with zero sender name or text. Tapping it opens the lock screen.
- [ ] **Biometric lock behavior:** Leaving the app and returning prompts fingerprint/PIN and wipes decrypted cache. Opening ChatMate's own camera, gallery picker, file picker, or permission dialog does **not** re-lock.
- [ ] **Screenshot protection:** Screenshots and the recent-apps preview are blocked (`FLAG_SECURE`).
- [ ] **Offline send & 7-day expiry:** Turn off receiver's internet, send text + photo; sender shows pending, receiver gets it once back online. Undelivered items older than 7 days show as failed with Retry.
- [ ] **Delete for both:** Long-press a sent message → Delete for both; confirm it disappears on both phones along with its local encrypted media file.
- [ ] **Paging & performance:** After unlock, only the latest 30 messages load; scrolling up loads older pages of 30 with a small spinner at the top.
- [ ] **Instagram button:** Opens `https://www.instagram.com` in a Chrome Custom Tab (no WebView, no credential capture).
- [ ] **Safety code:** Open menu → Safety code on both phones and verify all 12 groups of 5 digits match.

## Later: Windows Desktop
See the bottom section of [`02-antigravity-prompt.md`](02-antigravity-prompt.md) for the Compose Multiplatform / Windows Hello / DPAPI roadmap.
