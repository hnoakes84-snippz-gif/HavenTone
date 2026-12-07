# HavenTone Subscription Verification & RTDN Backend

Server-side Google Play purchase verification and lifecycle management for HavenTone (`com.aistudio.haventone.vqmrkx`) in Firebase project `gen-lang-client-0018124346`.

## Functions
- **`verifyPlaySubscription`** (`us-central1` HTTPS): Validates Firebase Auth ID tokens and Firebase App Check tokens, verifies Google Play `purchaseToken` via Google Play Developer API (`purchases.subscriptionsv2.get`), enforces single-account binding (`obfuscatedExternalAccountId` + `/purchase_tokens/{tokenHash}`), acknowledges the subscription, and updates `/users/{uid}/entitlements/current` via Admin SDK.
- **`handlePlayRtdn`** (`us-central1` Cloud Pub/Sub topic `play-billing-rtdn`): Handles `SUBSCRIPTION_RENEWED`, `SUBSCRIPTION_IN_GRACE_PERIOD`, `SUBSCRIPTION_ON_HOLD`, `SUBSCRIPTION_CANCELED`, `SUBSCRIPTION_EXPIRED`, and `SUBSCRIPTION_REVOKED` events asynchronously.

## Deployment Setup

### 1. Run the Cloud Setup & Deploy Script (requires `gcloud` + `firebase` CLI login)
Run from the repository root:
```bash
bash functions/deploy.sh
```
This script enables the Android Publisher, Cloud Functions, Cloud Build, and Pub/Sub APIs, creates `projects/gen-lang-client-0018124346/topics/play-billing-rtdn`, grants `google-play-developer-notifications@system.gserviceaccount.com` the `roles/pubsub.publisher` role, runs `npm test`, and deploys both functions via `firebase deploy --only functions`.

### 2. Google Play Console Configuration
1. **Service Account Access**: In **Google Play Console -> Users and permissions**, invite your Cloud Run / Compute service account (`788674256631-compute@developer.gserviceaccount.com`) and grant **View financial data** and **Manage orders and subscriptions** permissions for `com.aistudio.haventone.vqmrkx`.
2. **Subscription SKUs**: Ensure these four subscription product IDs exist and are active in **Monetize -> Subscriptions**:
   - `haventone_pro_monthly`
   - `haventone_pro_annual`
   - `haventone_plus_monthly`
   - `haventone_plus_annual`
3. **Real-Time Developer Notifications (RTDN)**: Under **Monetize -> Monetization setup**, enter topic name:
   `projects/gen-lang-client-0018124346/topics/play-billing-rtdn`
   and send a test notification to verify delivery.
