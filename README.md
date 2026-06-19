# Fest Photo Booth System

Production-oriented V1 scaffold for the college fest photo booth described in `v1.md`.

Current implementation starts in the required build order:

1. Firebase rules, indexes, emulator config, and seed data.
2. Android booth app scaffold with CameraX/Firebase/local storage foundations.
3. Backend Express API for session creation, Razorpay payment links/webhooks, manual sync, upload-complete, token generation, and print queue status updates.

## Firebase Setup

Copy `.firebaserc.example` to `.firebaserc`, set the Firebase project ID, then copy `.env.example` to `.env` and fill in the Admin SDK values.

```powershell
npm install
npm run firebase:rules:check
npm run firebase:seed
```

The seed script creates:

- `/events/fest2026`
- `/events/fest2026/packages/P1`
- `/events/fest2026/packages/P2`

## Android Setup

Open `android-booth` in Android Studio after installing a JDK and Android SDK. Add `google-services.json` to `android-booth/app/`.

Required Gradle properties or environment-backed build config values:

- `BACKEND_BASE_URL`
- `EVENT_ID`
- `BOOTH_CODE`

`OPERATOR_PIN_SHA256` defaults to the SHA-256 hash of `1234` for local development. Replace it before an event.

## Backend Setup

The backend uses Firebase Admin SDK for Firestore writes and Razorpay Payment Links for online payments.

```powershell
npm run backend:check
npm run backend:dev
```

`POST /payment/webhook` verifies `X-Razorpay-Signature` against the raw request body. In development, `/sessions/create` returns a mock payment URL if Razorpay keys are not configured; production fails closed when credentials are missing.

Admin print queue updates require Firebase ID tokens with an `admin: true` custom claim unless `DISABLE_ADMIN_AUTH=true` is set outside production.

## Backend Tests

The backend integration tests use Node's built-in test runner and the Firestore emulator.

```powershell
firebase emulators:start --only firestore
npm run backend:test
```

The tests set `FIRESTORE_EMULATOR_HOST=127.0.0.1:8080` by default and mock Razorpay signature verification under `NODE_ENV=test`.
