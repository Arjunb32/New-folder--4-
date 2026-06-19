import { nanoid } from 'nanoid';
import { z } from 'zod';
import { db, FieldValue } from '../firebase/admin.mjs';
import { asyncHandler, HttpError, sendCreated } from '../http.mjs';
import { createPaymentLink } from '../payment/razorpay.mjs';

const createSessionSchema = z.object({
  eventId: z.string().min(1),
  packageId: z.string().min(1),
  slideshowConsent: z.boolean()
});

const syncSessionSchema = z.object({
  sessionId: z.string().min(1),
  eventId: z.string().min(1),
  packageId: z.string().min(1),
  amount: z.number().int().nonnegative(),
  paymentMode: z.enum(['cash', 'offline_upi', 'free_vip']),
  photoCount: z.number().int().positive(),
  delaySeconds: z.number().int().nonnegative(),
  countdownSeconds: z.number().int().nonnegative(),
  token: z.string().min(1),
  galleryToken: z.string().min(16),
  galleryPin: z.string().min(4).max(8),
  slideshowAllowed: z.boolean(),
  deviceId: z.string().optional(),
  operatorId: z.string().nullable().optional()
});

const uploadCompleteSchema = z.object({
  eventId: z.string().min(1),
  token: z.string().min(1).optional(),
  galleryToken: z.string().min(16).optional(),
  galleryPin: z.string().min(4).max(8).optional(),
  paymentMode: z.string().optional(),
  slideshowAllowed: z.boolean().optional(),
  packageId: z.string().optional(),
  amount: z.number().int().nonnegative().optional(),
  photoCount: z.number().int().positive().optional(),
  photos: z.array(z.object({
    photoId: z.string().min(1),
    index: z.number().int().positive(),
    originalUrl: z.string().url(),
    previewUrl: z.string().url(),
    localFileName: z.string().min(1),
    width: z.number().int().nonnegative(),
    height: z.number().int().nonnegative(),
    sizeBytes: z.number().int().nonnegative(),
    filter: z.string().default('normal'),
    approvedForSlideshow: z.boolean(),
    replacedByRetake: z.boolean().default(false)
  })).min(1)
});

export const createSession = asyncHandler(async (req, res) => {
  const input = createSessionSchema.parse(req.body);
  const eventRef = db.collection('events').doc(input.eventId);
  const packageRef = eventRef.collection('packages').doc(input.packageId);
  const packageSnap = await packageRef.get();

  if (!packageSnap.exists) throw new HttpError(400, 'Invalid packageId.');
  const packageData = { packageId: packageSnap.id, ...packageSnap.data() };
  if (packageData.active !== true) throw new HttpError(400, 'Package is inactive.');

  const sessionId = `S-${nanoid(12)}`;
  const galleryToken = nanoid(32);
  const galleryPin = randomPin();
  const sessionRef = eventRef.collection('sessions').doc(sessionId);

  await sessionRef.set({
    sessionId,
    eventId: input.eventId,
    token: null,
    packageId: input.packageId,
    amount: packageData.amount,
    currency: packageData.currency,
    paymentMode: 'upi',
    paymentStatus: 'waiting_for_payment',
    sessionStatus: 'waiting_for_payment',
    photoCount: packageData.photoCount,
    delaySeconds: packageData.delaySeconds,
    countdownSeconds: packageData.countdownSeconds,
    retakesUsed: 0,
    freeRetakeUsed: false,
    operatorOverrideRetake: false,
    uploadStatus: 'pending_upload',
    printStatus: 'uploading',
    slideshowAllowed: input.slideshowConsent,
    galleryToken,
    galleryPin,
    deviceId: null,
    operatorId: null,
    syncStatus: 'synced',
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp()
  });

  const payment = await createPaymentLink({
    eventId: input.eventId,
    sessionId,
    packageData
  });

  await sessionRef.update({
    gateway: payment.gateway,
    gatewayPaymentLinkId: payment.gatewayPaymentLinkId,
    paymentUrl: payment.paymentUrl,
    updatedAt: FieldValue.serverTimestamp()
  });

  sendCreated(res, {
    sessionId,
    paymentUrl: payment.paymentUrl,
    qrCodeData: payment.qrCodeData,
    amount: packageData.amount
  });
});

export const syncSession = asyncHandler(async (req, res) => {
  const input = syncSessionSchema.parse(req.body);
  const eventRef = db.collection('events').doc(input.eventId);
  const sessionRef = eventRef.collection('sessions').doc(input.sessionId);

  await sessionRef.set({
    sessionId: input.sessionId,
    eventId: input.eventId,
    token: input.token,
    packageId: input.packageId,
    amount: input.amount,
    currency: 'INR',
    paymentMode: input.paymentMode,
    paymentStatus: 'paid',
    sessionStatus: 'paid',
    photoCount: input.photoCount,
    delaySeconds: input.delaySeconds,
    countdownSeconds: input.countdownSeconds,
    retakesUsed: 0,
    freeRetakeUsed: false,
    operatorOverrideRetake: false,
    uploadStatus: 'pending_upload',
    printStatus: 'uploading',
    slideshowAllowed: input.slideshowAllowed,
    galleryToken: input.galleryToken,
    galleryPin: input.galleryPin,
    deviceId: input.deviceId || null,
    operatorId: input.operatorId || null,
    syncStatus: 'synced',
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp()
  }, { merge: true });

  await eventRef.collection('operatorLogs').add({
    operatorId: input.operatorId || null,
    action: 'manual_cash_session_created',
    sessionId: input.sessionId,
    details: {
      amount: input.amount,
      packageId: input.packageId,
      paymentMode: input.paymentMode
    },
    createdAt: FieldValue.serverTimestamp()
  });

  res.json({ sessionId: input.sessionId, syncStatus: 'synced' });
});

export const uploadComplete = asyncHandler(async (req, res) => {
  const input = uploadCompleteSchema.parse(req.body);
  const { sessionId } = req.params;
  const eventRef = db.collection('events').doc(input.eventId);
  const sessionRef = eventRef.collection('sessions').doc(sessionId);
  const sessionSnap = await sessionRef.get();
  const session = sessionSnap.data() || {};
  const token = session.token || input.token;

  const batch = db.batch();

  if (!sessionSnap.exists) {
    batch.set(sessionRef, {
      sessionId,
      eventId: input.eventId,
      token: token || null,
      packageId: input.packageId || '',
      amount: input.amount || 0,
      currency: 'INR',
      paymentMode: input.paymentMode || 'cash',
      paymentStatus: 'paid',
      sessionStatus: 'processing',
      photoCount: input.photoCount || input.photos.length,
      delaySeconds: 0,
      countdownSeconds: 0,
      retakesUsed: 0,
      freeRetakeUsed: false,
      operatorOverrideRetake: false,
      uploadStatus: 'uploading',
      printStatus: 'uploading',
      slideshowAllowed: input.slideshowAllowed === true,
      galleryToken: input.galleryToken || nanoid(32),
      galleryPin: input.galleryPin || randomPin(),
      deviceId: null,
      operatorId: null,
      syncStatus: 'synced',
      createdAt: FieldValue.serverTimestamp()
    }, { merge: true });
  }

  input.photos.forEach(photo => {
    const photoRef = sessionRef.collection('photos').doc(photo.photoId);
    batch.set(photoRef, {
      ...photo,
      uploadedAt: FieldValue.serverTimestamp()
    }, { merge: true });
  });

  batch.set(sessionRef, {
    uploadStatus: 'uploaded',
    sessionStatus: 'ready_for_download',
    printStatus: 'ready_to_print',
    updatedAt: FieldValue.serverTimestamp()
  }, { merge: true });

  if (token) {
    batch.set(eventRef.collection('printQueue').doc(token), {
      token,
      sessionId,
      status: 'ready_to_print',
      packageId: session.packageId || input.packageId || '',
      paymentMode: session.paymentMode || input.paymentMode || 'cash',
      createdAt: FieldValue.serverTimestamp(),
      printingAt: null,
      printedAt: null,
      collectedAt: null,
      operatorId: null,
      reprintCount: 0
    }, { merge: true });
  }

  await batch.commit();
  res.json({ sessionId, uploadStatus: 'uploaded', printStatus: 'ready_to_print' });
});

function randomPin() {
  return String(Math.floor(1000 + Math.random() * 9000));
}
