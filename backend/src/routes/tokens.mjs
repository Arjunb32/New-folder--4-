import { z } from 'zod';
import { db, FieldValue } from '../firebase/admin.mjs';
import { asyncHandler, HttpError } from '../http.mjs';

const tokenSchema = z.object({
  eventId: z.string().min(1),
  sessionId: z.string().min(1),
  packageId: z.string().min(1),
  paymentMode: z.string().min(1)
});

export const generateToken = asyncHandler(async (req, res) => {
  const input = tokenSchema.parse(req.body);
  const eventRef = db.collection('events').doc(input.eventId);

  const result = await db.runTransaction(async transaction => {
    const eventSnap = await transaction.get(eventRef);
    if (!eventSnap.exists) throw new HttpError(404, 'Event not found.');

    const event = eventSnap.data();
    const nextNumber = (event.currentQueueNumber || 0) + 1;
    const token = `${event.boothCode}-${String(nextNumber).padStart(2, '0')}`;
    const now = FieldValue.serverTimestamp();

    transaction.update(eventRef, {
      currentQueueNumber: nextNumber,
      updatedAt: now
    });
    transaction.set(eventRef.collection('printQueue').doc(token), {
      token,
      sessionId: input.sessionId,
      status: 'uploading',
      packageId: input.packageId,
      paymentMode: input.paymentMode,
      createdAt: now,
      printingAt: null,
      printedAt: null,
      collectedAt: null,
      operatorId: null,
      reprintCount: 0
    });
    transaction.set(eventRef.collection('sessions').doc(input.sessionId), {
      token,
      updatedAt: now
    }, { merge: true });

    return { token };
  });

  res.json(result);
});

