import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import {
  paymentWebhookPayload,
  postWebhook,
  readSession,
  seedEvent,
  seedSession,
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

test('valid webhook with correct amount marks session paid', async () => {
  const eventId = uniqueEventId('webhook-paid');
  await seedEvent(eventId);
  const { sessionId } = await seedSession({ eventId, amount: 10 });

  const payload = paymentWebhookPayload({ eventId, sessionId, amountPaise: 1000 });
  const { response, body } = await postWebhook(server.baseUrl, payload);

  assert.equal(response.status, 200);
  assert.equal(body.status, 'paid');

  const session = (await readSession(eventId, sessionId)).data();
  assert.equal(session.paymentStatus, 'paid');
  assert.equal(session.sessionStatus, 'paid');
});

test('valid webhook with wrong amount marks session amount_mismatch', async () => {
  const eventId = uniqueEventId('webhook-mismatch');
  await seedEvent(eventId);
  const { sessionId } = await seedSession({ eventId, amount: 10 });

  const payload = paymentWebhookPayload({ eventId, sessionId, amountPaise: 500 });
  const { response, body } = await postWebhook(server.baseUrl, payload);

  assert.equal(response.status, 200);
  assert.equal(body.status, 'amount_mismatch');

  const session = (await readSession(eventId, sessionId)).data();
  assert.equal(session.paymentStatus, 'amount_mismatch');
  assert.equal(session.sessionStatus, 'payment_issue');
});

test('invalid signature is rejected with 400', async () => {
  const eventId = uniqueEventId('webhook-invalid-signature');
  await seedEvent(eventId);
  const { sessionId } = await seedSession({ eventId, amount: 10 });

  const payload = paymentWebhookPayload({ eventId, sessionId, amountPaise: 1000 });
  const { response, body } = await postWebhook(server.baseUrl, payload, {
    signature: 'deadbeef'
  });

  assert.equal(response.status, 400);
  assert.match(body.error.message, /Invalid webhook signature/);

  const session = (await readSession(eventId, sessionId)).data();
  assert.equal(session.paymentStatus, 'waiting_for_payment');
  assert.equal(session.sessionStatus, 'waiting_for_payment');
});

test('duplicate gatewayEventId returns duplicate true and does not update Firestore again', async () => {
  const eventId = uniqueEventId('webhook-duplicate');
  await seedEvent(eventId);
  const { sessionId } = await seedSession({ eventId, amount: 10 });
  const gatewayEventId = 'evt_duplicate_once';

  const payload = paymentWebhookPayload({ eventId, sessionId, gatewayEventId, amountPaise: 1000 });
  const first = await postWebhook(server.baseUrl, payload, { eventId: gatewayEventId });
  assert.equal(first.response.status, 200);
  assert.equal(first.body.status, 'paid');

  const firstSessionSnapshot = await readSession(eventId, sessionId);
  const second = await postWebhook(server.baseUrl, payload, { eventId: gatewayEventId });
  assert.equal(second.response.status, 200);
  assert.deepEqual(second.body, { duplicate: true });

  const secondSessionSnapshot = await readSession(eventId, sessionId);
  assert.equal(secondSessionSnapshot.updateTime.isEqual(firstSessionSnapshot.updateTime), true);

  const { db } = await import('../src/firebase/admin.mjs');
  const logs = await db.collection('events').doc(eventId).collection('paymentLogs').get();
  assert.equal(logs.size, 1);
});

test('failed payment webhook marks session payment_failed', async () => {
  const eventId = uniqueEventId('webhook-failed');
  await seedEvent(eventId);
  const { sessionId } = await seedSession({ eventId, amount: 10 });

  const payload = paymentWebhookPayload({
    eventId,
    sessionId,
    amountPaise: 1000,
    status: 'failed',
    event: 'payment.failed'
  });
  const { response, body } = await postWebhook(server.baseUrl, payload);

  assert.equal(response.status, 200);
  assert.equal(body.status, 'failed');

  const session = (await readSession(eventId, sessionId)).data();
  assert.equal(session.paymentStatus, 'payment_failed');
  assert.equal(session.sessionStatus, 'payment_failed');
});

