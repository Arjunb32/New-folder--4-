import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import {
  postJson,
  readSession,
  seedEvent,
  startTestServer,
  uniqueEventId
} from './helpers.mjs';

let server;

before(async () => {
  server = await startTestServer();
});

after(async () => {
  await server.close();
});

test('create session with valid package returns sessionId and paymentUrl', async () => {
  const eventId = uniqueEventId('sessions-create');
  await seedEvent(eventId);

  const { response, body } = await postJson(server.baseUrl, '/sessions/create', {
    eventId,
    packageId: 'P2',
    slideshowConsent: true
  });

  assert.equal(response.status, 201);
  assert.match(body.sessionId, /^S-/);
  assert.match(body.paymentUrl, /^https:\/\/example\.invalid\/mock-payment\/S-/);
  assert.equal(body.amount, 10);
});

test('create session with invalid packageId returns 400', async () => {
  const eventId = uniqueEventId('sessions-invalid-package');
  await seedEvent(eventId);

  const { response, body } = await postJson(server.baseUrl, '/sessions/create', {
    eventId,
    packageId: 'NOPE',
    slideshowConsent: true
  });

  assert.equal(response.status, 400);
  assert.match(body.error.message, /Invalid packageId/);
});

test('manual session sync creates Firestore document with paymentMode cash', async () => {
  const eventId = uniqueEventId('sessions-sync');
  await seedEvent(eventId);
  const sessionId = 'LOCAL-20260619-0001';

  const { response, body } = await postJson(server.baseUrl, '/sessions/sync', {
    sessionId,
    eventId,
    packageId: 'P2',
    amount: 10,
    paymentMode: 'cash',
    photoCount: 3,
    delaySeconds: 5,
    countdownSeconds: 3,
    token: 'B-01',
    galleryToken: 'gallerytokentestmanualcash0001',
    galleryPin: '4821',
    slideshowAllowed: true,
    deviceId: 'booth-phone-01',
    operatorId: 'OP001'
  });

  assert.equal(response.status, 200);
  assert.equal(body.syncStatus, 'synced');

  const session = (await readSession(eventId, sessionId)).data();
  assert.equal(session.paymentMode, 'cash');
  assert.equal(session.paymentStatus, 'paid');
  assert.equal(session.syncStatus, 'synced');
});

