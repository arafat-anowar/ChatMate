export const appConfig = {
  firebase: {
    apiKey: import.meta.env.VITE_FIREBASE_API_KEY ?? '',
    authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN ?? '',
    projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID ?? '',
    appId: import.meta.env.VITE_FIREBASE_APP_ID ?? '',
    messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID ?? '',
  },
  supabaseUrl: (import.meta.env.VITE_SUPABASE_URL ?? '').replace(/\/$/, ''),
  supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY ?? '',
  supabaseMediaBucket: import.meta.env.VITE_SUPABASE_MEDIA_BUCKET || 'chatmate-media',
  supabasePushFunctionUrl: import.meta.env.VITE_SUPABASE_PUSH_FUNCTION_URL ?? '',
  r2WorkerUrl: (import.meta.env.VITE_R2_WORKER_URL ?? '').replace(/\/$/, ''),
  allowedUidA: import.meta.env.VITE_ALLOWED_UID_A ?? '',
  allowedUidB: import.meta.env.VITE_ALLOWED_UID_B ?? '',
  userNameA: import.meta.env.VITE_USER_NAME_A || 'Partner A',
  userNameB: import.meta.env.VITE_USER_NAME_B || 'Partner B',
  maxMediaBytes: 25 * 1024 * 1024,
  pageSize: 30,
};

export function isFirebaseConfigured(): boolean {
  return Boolean(
    appConfig.firebase.apiKey &&
      appConfig.firebase.projectId &&
      appConfig.firebase.appId
  );
}

export function isUidAllowlistConfigured(): boolean {
  return Boolean(
    appConfig.allowedUidA &&
      appConfig.allowedUidB &&
      appConfig.allowedUidA !== appConfig.allowedUidB
  );
}

export function isAllowedUser(uid?: string | null): boolean {
  if (!uid) return false;
  if (!isUidAllowlistConfigured()) return false;
  return uid === appConfig.allowedUidA || uid === appConfig.allowedUidB;
}

export function partnerUidFor(myUid: string): string | null {
  if (myUid === appConfig.allowedUidA) return appConfig.allowedUidB || null;
  if (myUid === appConfig.allowedUidB) return appConfig.allowedUidA || null;
  return null;
}

export function partnerNameFor(myUid: string): string {
  if (myUid === appConfig.allowedUidA) return appConfig.userNameB;
  if (myUid === appConfig.allowedUidB) return appConfig.userNameA;
  return 'Partner';
}

export function myFallbackNameFor(myUid: string): string {
  if (myUid === appConfig.allowedUidA) return appConfig.userNameA;
  if (myUid === appConfig.allowedUidB) return appConfig.userNameB;
  return '';
}
