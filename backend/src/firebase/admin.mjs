import admin from 'firebase-admin';
import { config } from '../config.mjs';

export function firebaseAdmin() {
  if (admin.apps.length > 0) return admin;

  if (process.env.FIRESTORE_EMULATOR_HOST) {
    admin.initializeApp({
      projectId: config.firebase.projectId || 'demo-fest-photo-booth',
      storageBucket: config.firebase.storageBucket
    });
    return admin;
  }

  if (config.firebase.projectId && config.firebase.clientEmail && config.firebase.privateKey) {
    admin.initializeApp({
      credential: admin.credential.cert({
        projectId: config.firebase.projectId,
        clientEmail: config.firebase.clientEmail,
        privateKey: config.firebase.privateKey.replace(/\\n/g, '\n')
      }),
      storageBucket: config.firebase.storageBucket
    });
    return admin;
  }

  admin.initializeApp({
    credential: admin.credential.applicationDefault(),
    projectId: config.firebase.projectId,
    storageBucket: config.firebase.storageBucket
  });
  return admin;
}

export const FieldValue = firebaseAdmin().firestore.FieldValue;
export const db = firebaseAdmin().firestore();
