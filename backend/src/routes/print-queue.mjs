import { z } from 'zod';
import { db, FieldValue } from '../firebase/admin.mjs';
import { asyncHandler } from '../http.mjs';

const allowedPrintStatuses = new Set([
  'uploading',
  'ready_to_print',
  'printing',
  'printed',
  'collected',
  'skipped',
  'reprint_requested',
  'failed'
]);

const statusSchema = z.object({
  eventId: z.string().min(1),
  status: z.string().refine(value => allowedPrintStatuses.has(value), 'Invalid print queue status.'),
  operatorId: z.string().nullable().optional()
});

export const updatePrintStatus = asyncHandler(async (req, res) => {
  const input = statusSchema.parse(req.body);
  const { token } = req.params;
  const eventRef = db.collection('events').doc(input.eventId);
  const queueRef = eventRef.collection('printQueue').doc(token);
  const now = FieldValue.serverTimestamp();

  const update = {
    status: input.status,
    operatorId: input.operatorId || null
  };

  if (input.status === 'printing') update.printingAt = now;
  if (input.status === 'printed') update.printedAt = now;
  if (input.status === 'collected') update.collectedAt = now;
  if (input.status === 'reprint_requested') update.reprintCount = FieldValue.increment(1);

  await queueRef.set(update, { merge: true });

  const queueSnap = await queueRef.get();
  const sessionId = queueSnap.data()?.sessionId;
  if (sessionId) {
    await eventRef.collection('sessions').doc(sessionId).set({
      printStatus: input.status,
      updatedAt: now
    }, { merge: true });
  }

  await eventRef.collection('operatorLogs').add({
    operatorId: input.operatorId || null,
    action: 'print_status_updated',
    sessionId: sessionId || null,
    details: { token, status: input.status },
    createdAt: now
  });

  res.json({ token, status: input.status });
});

