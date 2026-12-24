import { initializeApp, getApps, FirebaseApp } from 'firebase/app';
import { getAuth, Auth } from 'firebase/auth';
import { getFirestore, Firestore } from 'firebase/firestore';
import { appConfig, isFirebaseConfigured } from '../config';

let app: FirebaseApp | null = null;
let auth: Auth | null = null;
let db: Firestore | null = null;

if (isFirebaseConfigured()) {
  app = getApps().length ? getApps()[0] : initializeApp(appConfig.firebase);
  auth = getAuth(app);
  db = getFirestore(app);
}

export { app, auth, db };
