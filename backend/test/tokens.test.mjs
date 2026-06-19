import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import {
  postJson,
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

test('generate token returns B-01 format', async () => {
  const eventId = uniqueEventId('tokens-single');
  await seedEvent(eventId);

  const { response, body } = await generateToken(eventId, 'S001');

  assert.equal(response.status, 200);
  assert.equal(body.token, 'B-01');
});

test('generate two tokens sequentially returns B-01 and B-02', async () => {
  const eventId = uniqueEventId('tokens-sequential');
  await seedEvent(eventId);

  const first = await generateToken(eventId, 'S001');
  const second = await generateToken(eventId, 'S002');

  assert.equal(first.response.status, 200);
  assert.equal(second.response.status, 200);
  assert.equal(first.body.token, 'B-01');
  assert.equal(second.body.token, 'B-02');
});

test('concurrent token generation has no duplicates', async () => {
  const eventId = uniqueEventId('tokens-concurrent');
  await seedEvent(eventId);

  const results = await Promise.all(
    Array.from({ length: 10 }, (_, index) => generateToken(eventId, `S${String(index + 1).padStart(3, '0')}`))
  );

  results.forEach(({ response }) => assert.equal(response.status, 200));

  const tokens = results.map(({ body }) => body.token);
  const uniqueTokens = new Set(tokens);
  assert.equal(uniqueTokens.size, tokens.length);
  assert.deepEqual(
    tokens.sort(compareTokenNumbers),
    ['B-01', 'B-02', 'B-03', 'B-04', 'B-05', 'B-06', 'B-07', 'B-08', 'B-09', 'B-10']
  );
});

function generateToken(eventId, sessionId) {
  return postJson(server.baseUrl, '/tokens/generate', {
    eventId,
    sessionId,
    packageId: 'P2',
    paymentMode: 'upi'
  });
}

function compareTokenNumbers(left, right) {
  return Number(left.split('-')[1]) - Number(right.split('-')[1]);
}

