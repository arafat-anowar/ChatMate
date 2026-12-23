# ChatMate: Requirements

Version 0.1 (planning, not yet built). Author: Arafat. Date: 23 December 2026.

## Overview
A private chat app for two people, built with Antigravity. Android first, Windows later.

| Item | Value |
| --- | --- |
| App name | ChatMate |
| Package | com.veylco.chatmate |
| Version | 0.1 (versionCode 1) |
| Tech | Kotlin, Jetpack Compose, Material 3, MVVM, minSdk 26 |
| Cost | Free tiers only |

## Features
### Chat
- Email/password login; no sign-up; only two allowed user IDs
- Real-time text chat with timestamps and pending / delivered / seen status
- Online / last seen and typing indicator
- Delete my own message for both users
- Offline send: message stays pending, then delivers when possible
- Loads only the latest 30 messages after unlock; older ones load when scrolling up

### Media
- Photo, video, file and voice messages with upload progress (max 25 MB each)
- Image viewer, video player, voice player

### Privacy and security
- Fingerprint on app open and on return from background (device PIN fallback);
  no re-lock while the app's own camera or picker is open
- Notification shows only "New message" (no name, no text), on lock screen too;
  it appears even while the chat is open
- Screenshots and recent-apps preview blocked
- End-to-end encryption (Google Tink); keys stay on each phone; safety code to verify
- Android backup of app data disabled
- No server keys or service account files in the app or Git

### Other
- "Instagram" button opening instagram.com in a Chrome Custom Tab (no WebView, no credentials collected)
- Dark, clean Instagram-style layout with original branding

## Storage and delivery
- Permanent copies only on the two phones: Room + SQLCipher for messages,
  encrypted files in app-private storage (not cache) for media
- Cloud is only a temporary encrypted relay; items are deleted after the receiver saves them
- Undelivered items expire after 7 days and show as failed
- Uninstalling the app loses the chat history

## Backend
- Firebase Authentication, Firestore (message relay), Cloud Messaging (data-only push)
- Supabase Storage (private media relay) and an Edge Function to send push and verify the sender
- Firestore rules and storage policies allow only the two users

## Build order
1. Setup and login
2. Encrypted text chat with local storage
3. Fingerprint lock and screenshot blocking
4. Notification
5. Media and voice
6. Two-phone testing and signed APK
7. Later: Windows version (Compose Multiplatform, Windows Hello, DPAPI, tray notification)

## Acceptance checks
- A third account cannot read or write any data
- Cloud data is unreadable and disappears after delivery
- No message text appears in any notification
- Fingerprint is requested after the app was in the background
- A message sent while the other phone is offline arrives later
- After unlock, only the latest 30 messages load; scrolling up loads more

## Needed before starting
- Android Studio or Antigravity with the Android SDK
- A Firebase project and a Supabase project
- Two email accounts and two Android phones
- A safe place to keep the APK signing key
