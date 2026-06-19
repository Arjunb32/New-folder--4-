import crypto from 'node:crypto';
import QRCode from 'qrcode';
import { config } from '../config.mjs';
import { HttpError } from '../http.mjs';

const RAZORPAY_PAYMENT_LINKS_URL = 'https://api.razorpay.com/v1/payment_links';

export async function createPaymentLink({ eventId, sessionId, packageData, expiresInSeconds = 180 }) {
  const amountPaise = packageData.amount * 100;
  const currency = packageData.currency || 'INR';
  const expireBy = Math.floor(Date.now() / 1000) + expiresInSeconds;

  if (!config.razorpay.keyId || !config.razorpay.keySecret) {
    if (config.app.nodeEnv === 'production') {
      throw new HttpError(500, 'Razorpay credentials are not configured.');
    }

    const paymentUrl = `https://example.invalid/mock-payment/${sessionId}`;
    return {
      gateway: 'mock',
      gatewayPaymentLinkId: `mock_${sessionId}`,
      paymentUrl,
      qrCodeData: await QRCode.toDataURL(paymentUrl)
    };
  }

  const response = await fetch(RAZORPAY_PAYMENT_LINKS_URL, {
    method: 'POST',
    headers: {
      Authorization: `Basic ${Buffer.from(`${config.razorpay.keyId}:${config.razorpay.keySecret}`).toString('base64')}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      amount: amountPaise,
      currency,
      accept_partial: false,
      reference_id: sessionId,
      description: `${packageData.name} - ${eventId}`,
      expire_by: expireBy,
      reminder_enable: false,
      notes: {
        eventId,
        sessionId,
        packageId: packageData.packageId
      }
    })
  });

  const body = await response.json().catch(() => ({}));
  if (!response.ok) {
    throw new HttpError(502, 'Razorpay payment link creation failed.', body);
  }

  const paymentUrl = body.short_url || body.payment_link || body.url;
  if (!paymentUrl) throw new HttpError(502, 'Razorpay response did not include a payment URL.', body);

  return {
    gateway: 'razorpay',
    gatewayPaymentLinkId: body.id,
    paymentUrl,
    qrCodeData: await QRCode.toDataURL(paymentUrl)
  };
}

export function verifyRazorpayWebhookSignature(rawBody, signature) {
  if (config.app.nodeEnv === 'test' && process.env.MOCK_RAZORPAY_SIGNATURE === 'true') {
    return signature === 'valid-test-signature';
  }

  if (!config.razorpay.webhookSecret) {
    throw new HttpError(500, 'Razorpay webhook secret is not configured.');
  }
  if (!signature) return false;

  const expected = crypto
    .createHmac('sha256', config.razorpay.webhookSecret)
    .update(rawBody)
    .digest('hex');

  const received = Buffer.from(signature, 'hex');
  const calculated = Buffer.from(expected, 'hex');
  return received.length === calculated.length && crypto.timingSafeEqual(received, calculated);
}

export function extractRazorpayPaymentEvent(payload, headers) {
  const payment = payload?.payload?.payment?.entity;
  const paymentLink = payload?.payload?.payment_link?.entity;
  const notes = payment?.notes || paymentLink?.notes || {};

  const gatewayEventId = headers['x-razorpay-event-id'] || payload?.id || payment?.id || paymentLink?.id;
  const paymentId = payment?.id || paymentLink?.id || gatewayEventId;
  const sessionId = notes.sessionId || paymentLink?.reference_id || payment?.reference_id;
  const eventId = notes.eventId;
  const amountPaise = payment?.amount ?? paymentLink?.amount_paid ?? paymentLink?.amount;
  const currency = payment?.currency || paymentLink?.currency || 'INR';
  const status = payment?.status || paymentLink?.status || payload?.event;
  const success = status === 'captured' || status === 'paid' || payload?.event === 'payment_link.paid';

  return {
    gatewayEventId,
    paymentId,
    sessionId,
    eventId,
    amountPaise,
    amount: typeof amountPaise === 'number' ? amountPaise / 100 : undefined,
    currency,
    status,
    success
  };
}
