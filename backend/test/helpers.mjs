import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { once } from 'node:events';

process.env.NODE_ENV = 'test';
process.env.FIREBASE_PROJECT_ID ||= 'demo-fest-photo-booth';
process.env.GCLOUD_PROJECT ||= process.env.FIREBASE_PROJECT_ID;
process.env.FIRESTORE_EMULATOR_HOST ||= '127.0.0.1:8080';
process.env.RAZORPAY_WEBHOOK_SECRET ||= 'test_webhook_secret';
process.env.MOCK_RAZORPAY_SIGNATURE = 'true';
delete process.env.RAZORPAY_KEY_ID;
delete process.env.RAZORPAY_KEY_SECRET;

export async function startTestServer() {
  const { createApp } = await import('../src/app.mjs');
  const app = createApp();
  const server = app.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const address = server.address();

  return {
    baseUrl: `http://127.0.0.1:${address.port}`,
    close: () => new Promise((resolve, reject) => {
      server.close(error => (error ? reject(error) : resolve()));
    })
  };
}

export async function firestore() {
  const { db, FieldValue } = await import('../src/firebase/admin.mjs');
  return { db, FieldValue };
}

export function uniqueEventId(prefix = 'test') {
  return `${prefix}-${crypto.randomUUID()}`;
}

export async function seedEvent(eventId, overrides = {}) {
  const { db, FieldValue } = await firestore();
  const eventRef = db.collection('events').doc(eventId);

  await eventRef.set({
    name: 'Test Fest',
    active: true,
    boothCode: 'B',
    currentQueueNumber: 0,
    timezone: 'Asia/Kolkata',
    galleryExpiryDays: 7,
    slideshowEnabled: true,
    manualModeEnabled: true,
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
    ...overrides
  });

  await eventRef.collection('packages').doc('P1').set(testPackage('P1', {
    name: '1 Photo Pack',
    photoCount: 1,
    displayOrder: 1
  }));
  await eventRef.collection('packages').doc('P2').set(testPackage('P2', {
    name: '3 Photo Pack',
    photoCount: 3,
    displayOrder: 2
  }));

  return eventRef;
}

export function testPackage(packageId, overrides = {}) {
  return {
    packageId,
    name: '3 Photo Pack',
    amount: 10,
    currency: 'INR',
    photoCount: 3,
    delaySeconds: 5,
    countdownSeconds: 3,
    freeRetakes: 1,
    outputType: 'collage',
    active: true,
    displayOrder: 1,
    ...overrides
  };
}

export async function seedSession({
  eventId,
  sessionId = `S-${crypto.randomUUID()}`,
  amount = 10,
  currency = 'INR',
  packageId = 'P2',
  paymentStatus = 'waiting_for_payment',
  sessionStatus = 'waiting_for_payment'
}) {
  const { db, FieldValue } = await firestore();
  const ref = db.collection('events').doc(eventId).collection('sessions').doc(sessionId);

  await ref.set({
    sessionId,
    eventId,
    token: null,
    packageId,
    amount,
    currency,
    paymentMode: 'upi',
    paymentStatus,
    sessionStatus,
    photoCount: 3,
    delaySeconds: 5,
    countdownSeconds: 3,
    retakesUsed: 0,
    freeRetakeUsed: false,
    operatorOverrideRetake: false,
    uploadStatus: 'pending_upload',
    printStatus: 'uploading',
    slideshowAllowed: true,
    galleryToken: crypto.randomUUID().replaceAll('-', ''),
    galleryPin: '4821',
    deviceId: null,
    operatorId: null,
    syncStatus: 'synced',
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp()
  });

  return { sessionId, ref };
}

export async function postJson(baseUrl, path, body, headers = {}) {
  const response = await fetch(`${baseUrl}${path}`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      ...headers
    },
    body: JSON.stringify(body)
  });

  return responseWithBody(response);
}

export async function postWebhook(baseUrl, payload, { signature, eventId } = {}) {
  const rawBody = JSON.stringify(payload);
  const response = await fetch(`${baseUrl}/payment/webhook`, {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      'x-razorpay-signature': signature ?? signWebhookBody(rawBody),
      'x-razorpay-event-id': eventId ?? payload.id
    },
    body: rawBody
  });

  return responseWithBody(response);
}

export function signWebhookBody(rawBody) {
  if (process.env.MOCK_RAZORPAY_SIGNATURE === 'true') return 'valid-test-signature';
  return crypto
    .createHmac('sha256', process.env.RAZORPAY_WEBHOOK_SECRET)
    .update(rawBody)
    .digest('hex');
}

export function paymentWebhookPayload({
  eventId,
  sessionId,
  gatewayEventId = `evt_${crypto.randomUUID()}`,
  paymentId = `pay_${crypto.randomUUID()}`,
  amountPaise = 1000,
  currency = 'INR',
  status = 'captured',
  event = 'payment_link.paid'
}) {
  return {
    id: gatewayEventId,
    event,
    payload: {
      payment: {
        entity: {
          id: paymentId,
          amount: amountPaise,
          currency,
          status,
          notes: {
            eventId,
            sessionId
          }
        }
      },
      payment_link: {
        entity: {
          id: `plink_${crypto.randomUUID()}`,
          reference_id: sessionId,
          amount_paid: amountPaise,
          currency,
          status: status === 'captured' ? 'paid' : status,
          notes: {
            eventId,
            sessionId
          }
        }
      }
    }
  };
}

export async function readSession(eventId, sessionId) {
  const { db } = await firestore();
  const snapshot = await db.collection('events').doc(eventId).collection('sessions').doc(sessionId).get();
  assert.equal(snapshot.exists, true, `Expected session ${sessionId} to exist`);
  return snapshot;
}

async function responseWithBody(response) {
  const text = await response.text();
  const body = text ? JSON.parse(text) : null;
  return { response, body };
}
