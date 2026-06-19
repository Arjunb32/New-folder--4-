import { readFileSync } from 'node:fs';

const requiredFirestoreFields = [
  'paymentStatus',
  'sessionStatus',
  'uploadStatus',
  'printStatus',
  'galleryToken',
  'operatorLogs',
  'paymentLogs'
];

const firestoreRules = readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8');
const storageRules = readFileSync(new URL('../storage.rules', import.meta.url), 'utf8');

for (const field of requiredFirestoreFields) {
  if (!firestoreRules.includes(field)) {
    throw new Error(`firestore.rules is missing expected term: ${field}`);
  }
}

for (const path of ['originals', 'previews', 'metadata', 'slideshow']) {
  if (!storageRules.includes(path)) {
    throw new Error(`storage.rules is missing expected path segment: ${path}`);
  }
}

console.log('Firebase rule files contain the required V1 access-control terms.');

