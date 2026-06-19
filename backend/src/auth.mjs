import { config } from './config.mjs';
import { firebaseAdmin } from './firebase/admin.mjs';
import { HttpError } from './http.mjs';

export async function requireAdmin(req, _res, next) {
  try {
    if (config.app.nodeEnv !== 'production' && config.app.adminAuthDisabled) {
      next();
      return;
    }

    const header = req.get('authorization') || '';
    const match = header.match(/^Bearer\s+(.+)$/i);
    if (!match) throw new HttpError(401, 'Missing Firebase ID token.');

    const decoded = await firebaseAdmin().auth().verifyIdToken(match[1]);
    if (decoded.admin !== true) throw new HttpError(403, 'Admin access required.');

    req.adminUser = decoded;
    next();
  } catch (error) {
    next(error);
  }
}

