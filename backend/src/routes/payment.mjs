import { db, FieldValue } from '../firebase/admin.mjs';
import { asyncHandler, HttpError } from '../http.mjs';
import { extractRazorpayPaymentEvent, verifyRazorpayWebhookSignature } from '../payment/razorpay.mjs';

export const paymentWebhook = asyncHandler(async (req, res) => {
  const rawBody = Buffer.isBuffer(req.body) ? req.body : Buffer.from(req.body || '');
  const signature = req.get('x-razorpay-signature');

  if (!verifyRazorpayWebhookSignature(rawBody, signature)) {
    throw new HttpError(400, 'Invalid webhook signature.');
  }

  const payload = JSON.parse(rawBody.toString('utf8'));
  const payment = extractRazorpayPaymentEvent(payload, req.headers);
  if (!payment.gatewayEventId || !payment.paymentId || !payment.sessionId) {
    throw new HttpError(400, 'Webhook payload is missing required payment/session identifiers.');
  }

  const { eventId, sessionRef } = await resolveSession(payment.eventId, payment.sessionId);
  const logRef = db.collection('events').doc(eventId).collection('paymentLogs').doc(payment.gatewayEventId);

  const result = await db.runTransaction(async transaction => {
    const logSnap = await transaction.get(logRef);
    if (logSnap.exists) return { duplicate: true };

    const sessionSnap = await transaction.get(sessionRef);
    if (!sessionSnap.exists) throw new HttpError(404, 'Session not found for payment webhook.');

    const session = sessionSnap.data();
    const expectedAmountPaise = session.amount * 100;
    const amountMatches = payment.amountPaise === expectedAmountPaise;
    const currencyMatches = payment.currency === session.currency;

    const baseLog = {
      paymentId: payment.paymentId,
      sessionId: payment.sessionId,
      gateway: 'razorpay',
      amount: payment.amount,
      currency: payment.currency,
      gatewayEventId: payment.gatewayEventId,
      signatureVerified: true,
      createdAt: FieldValue.serverTimestamp()
    };

    if (!payment.success) {
      transaction.set(logRef, { ...baseLog, status: 'failed' });
      transaction.update(sessionRef, {
        paymentStatus: 'payment_failed',
        sessionStatus: 'payment_failed',
        updatedAt: FieldValue.serverTimestamp()
      });
      return { duplicate: false, status: 'failed' };
    }

    if (!amountMatches || !currencyMatches) {
      transaction.set(logRef, { ...baseLog, status: 'amount_mismatch' });
      transaction.update(sessionRef, {
        paymentStatus: 'amount_mismatch',
        sessionStatus: 'payment_issue',
        updatedAt: FieldValue.serverTimestamp()
      });
      return { duplicate: false, status: 'amount_mismatch' };
    }

    transaction.set(logRef, { ...baseLog, status: 'success' });
    transaction.update(sessionRef, {
      paymentStatus: 'paid',
      sessionStatus: 'paid',
      updatedAt: FieldValue.serverTimestamp()
    });
    return { duplicate: false, status: 'paid' };
  });

  res.json(result);
});

async function resolveSession(eventId, sessionId) {
  if (eventId) {
    const sessionRef = db.collection('events').doc(eventId).collection('sessions').doc(sessionId);
    return { eventId, sessionRef };
  }

  const snapshot = await db.collectionGroup('sessions')
    .where('sessionId', '==', sessionId)
    .limit(1)
    .get();

  if (snapshot.empty) throw new HttpError(404, 'Session not found.');
  const doc = snapshot.docs[0];
  return {
    eventId: doc.ref.parent.parent.id,
    sessionRef: doc.ref
  };
}

