import 'dotenv/config';

export const config = {
  port: Number(process.env.PORT || 3000),
  firebase: {
    projectId: process.env.FIREBASE_PROJECT_ID,
    clientEmail: process.env.FIREBASE_CLIENT_EMAIL,
    privateKey: process.env.FIREBASE_PRIVATE_KEY,
    storageBucket: process.env.FIREBASE_STORAGE_BUCKET
  },
  razorpay: {
    keyId: process.env.RAZORPAY_KEY_ID,
    keySecret: process.env.RAZORPAY_KEY_SECRET,
    webhookSecret: process.env.RAZORPAY_WEBHOOK_SECRET
  },
  app: {
    nodeEnv: process.env.NODE_ENV || 'development',
    adminAuthDisabled: process.env.DISABLE_ADMIN_AUTH === 'true'
  }
};

