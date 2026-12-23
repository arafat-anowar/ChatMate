# Antigravity prompt (paste everything in the block)

```text
Build a complete private 1-to-1 Android chat app for two people.
Build all features in one go without stopping for approval.

PROJECT
- Name: ChatMate, package: com.veylco.chatmate
- versionName "0.1", versionCode 1
- Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines/Flow
- minSdk 26, latest stable targetSdk and libraries

BACKEND (free tiers only)
- Firebase Auth (email/password), Firestore, FCM
- Supabase Storage (private bucket, short-lived signed URLs) with
  Firebase Auth as Supabase third-party auth
  (set up the required "role: authenticated" claim)
- Supabase Edge Function that verifies the sender's Firebase ID
  token and sends FCM HTTP v1 push
- Exactly two allowed user IDs, enforced in Firestore rules,
  storage policies and the Edge Function. No sign-up screen.

STORAGE (final design)
- End-to-end encrypt all messages and media on the device with
  Google Tink. Private keys stay on each phone (Android Keystore).
  Show a safety code so both users can verify each other's key.
- Firestore (messages) and Supabase Storage (media) are only a
  temporary encrypted relay. After the receiver has saved the item
  locally, acknowledge it and delete it from the cloud. Delete
  undelivered items after 7 days and show them as failed.
- Store messages in Room encrypted with SQLCipher.
- Store media encrypted in app-private filesDir (not cacheDir).
  Decrypted copies are temporary cache only, cleared when the app locks.

UI (dark, clean Instagram-style DM layout, own branding)
- Background #000000, surfaces #121212, received bubble #262626,
  sent bubble and accent #4B48D6, text #F5F5F5, hint #A8A8A8
- Login: app name, email, password, Log in button, error messages
- Chat: avatar header with partner name and online/last seen;
  rounded bubbles, date separators, timestamps, sent/seen status,
  typing indicator; image preview, full-screen viewer, video player,
  voice bubble with play button and duration
- Input pill: camera, message field, mic, gallery, attach;
  mic becomes Send when typing
- Fingerprint lock screen
- Loading, empty, offline and retry states
- An "Instagram" button in the chat header that opens
  https://www.instagram.com in a Chrome Custom Tab. No WebView,
  and never collect Instagram credentials.

FEATURES
- Text, photo, video, file and voice messages with upload progress
- Compress images; limit each upload to 25 MB
- Delete my own message for both users, including stored files
- Offline send: keep pending, deliver when connected
- BiometricPrompt on app open and on return from background, with
  device PIN fallback; do not re-lock while the app's own camera,
  picker or permission dialog is open
- FCM data-only, high-priority push with no message content;
  notification shows only "New message" (also on lock screen) with
  no sender name or text. Show it every time a message arrives,
  including while the chat screen is open and the app is in the
  foreground. Tapping it opens the lock screen.
- Request notification, camera and microphone permissions properly
- FLAG_SECURE; disable Android backup of app data

CHAT LOADING
- After fingerprint unlock, load only the latest 30 messages from
  the encrypted Room database. Do not decrypt older ones.
- When the user scrolls to the top, load the next 30 older messages
  (Paging 3 with Room, newest at the bottom, keep scroll position)
  with a small loading indicator at the top.
- Decrypt messages only as they are loaded, and decrypt media
  thumbnails and files only when in view or opened.
- When the app locks, clear decrypted messages and media from
  memory and cache.
- Add database indexes so loading stays fast with thousands of messages.

SECURITY
- No server keys or service account files in the app or Git
- Never put message text in logs, crash reports or push payloads

DELIVERABLES
- Working code that builds without errors
- Firestore rules, storage policies, Edge Function code
- README with every manual step for Firebase and Supabase
  (project creation, google-services.json, secrets, two user
  accounts, user IDs, function deploy)
- Signed APK build steps
- A test checklist for two phones
- Use clear placeholders for values only I can provide
```

## Later (separate prompt, only after Android works)
```text
Add a Windows desktop version without breaking Android. Migrate to
Kotlin Multiplatform + Compose Multiplatform, sharing UI, models
and chat logic. For Windows use Windows Hello (PIN fallback), DPAPI
for keys, a system tray with a contentless "New message"
notification, and screen-capture protection. Support multiple
devices per user: separate keys per device, and delete relayed data
only after all devices have received it. First check library support
on desktop (Firebase, Tink, SQLCipher, media recording) and tell me
the plan before coding.
```
