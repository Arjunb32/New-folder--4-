import cors from 'cors';
import express from 'express';
import helmet from 'helmet';
import { requireAdmin } from './auth.mjs';
import { HttpError } from './http.mjs';
import { paymentWebhook } from './routes/payment.mjs';
import { updatePrintStatus } from './routes/print-queue.mjs';
import { createSession, syncSession, uploadComplete } from './routes/sessions.mjs';
import { generateToken } from './routes/tokens.mjs';

export function createApp() {
  const app = express();

  app.use(helmet());
  app.use(cors());

  app.get('/health', (_req, res) => {
    res.json({ ok: true });
  });

  app.post('/payment/webhook', express.raw({ type: 'application/json' }), paymentWebhook);

  app.use(express.json({ limit: '2mb' }));

  app.post('/sessions/create', createSession);
  app.post('/sessions/sync', syncSession);
  app.post('/sessions/:sessionId/upload-complete', uploadComplete);
  app.post('/tokens/generate', generateToken);
  app.post('/print-queue/:token/status', requireAdmin, updatePrintStatus);

  app.use((_req, _res, next) => {
    next(new HttpError(404, 'Route not found.'));
  });

  app.use((error, _req, res, _next) => {
    const status = error.status || (error.name === 'ZodError' ? 400 : 500);
    res.status(status).json({
      error: {
        message: error.message || 'Internal server error.',
        details: error.details || error.issues
      }
    });
  });

  return app;
}

