import 'dotenv/config';
import admin from 'firebase-admin';

const {
  FIREBASE_PROJECT_ID,
  FIREBASE_CLIENT_EMAIL,
  FIREBASE_PRIVATE_KEY,
  FIREBASE_STORAGE_BUCKET,
  EVENT_ID = 'fest2026'
} = process.env;

if (!FIREBASE_PROJECT_ID || !FIREBASE_CLIENT_EMAIL || !FIREBASE_PRIVATE_KEY) {
  throw new Error('Set FIREBASE_PROJECT_ID, FIREBASE_CLIENT_EMAIL, and FIREBASE_PRIVATE_KEY before seeding.');
}

admin.initializeApp({
  credential: admin.credential.cert({
    projectId: FIREBASE_PROJECT_ID,
    clientEmail: FIREBASE_CLIENT_EMAIL,
    privateKey: FIREBASE_PRIVATE_KEY.replace(/\\n/g, '\n')
  }),
  storageBucket: FIREBASE_STORAGE_BUCKET
});

const db = admin.firestore();
const now = admin.firestore.FieldValue.serverTimestamp();

const eventRef = db.collection('events').doc(EVENT_ID);

const packages = {
  P1: {
    name: '1 Photo Pack',
    amount: 10,
    currency: 'INR',
    photoCount: 1,
    delaySeconds: 5,
    countdownSeconds: 3,
    freeRetakes: 1,
    outputType: 'collage',
    active: true,
    displayOrder: 1
  },
  P2: {
    name: '3 Photo Pack',
    amount: 10,
    currency: 'INR',
    photoCount: 3,
    delaySeconds: 5,
    countdownSeconds: 3,
    freeRetakes: 1,
    outputType: 'collage',
    active: true,
    displayOrder: 2
  }
};

await db.runTransaction(async transaction => {
  transaction.set(
    eventRef,
    {
      name: 'Tech Fest 2026',
      active: true,
      boothCode: 'B',
      currentQueueNumber: 0,
      timezone: 'Asia/Kolkata',
      galleryExpiryDays: 7,
      slideshowEnabled: true,
      manualModeEnabled: true,
      createdAt: now,
      updatedAt: now
    },
    { merge: true }
  );

  for (const [packageId, value] of Object.entries(packages)) {
    transaction.set(eventRef.collection('packages').doc(packageId), value, { merge: true });
  }
});

console.log(`Seeded event ${EVENT_ID} and ${Object.keys(packages).length} V1 packages.`);

