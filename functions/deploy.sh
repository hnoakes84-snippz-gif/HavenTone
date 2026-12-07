#!/usr/bin/env bash
set -euo pipefail

PROJECT_ID="gen-lang-client-0018124346"
TOPIC_NAME="play-billing-rtdn"
PLAY_RTDN_SA="google-play-developer-notifications@system.gserviceaccount.com"

echo "1) Enabling required Google Cloud APIs on ${PROJECT_ID}..."
gcloud services enable \
  androidpublisher.googleapis.com \
  cloudfunctions.googleapis.com \
  cloudbuild.googleapis.com \
  pubsub.googleapis.com \
  --project="${PROJECT_ID}"

echo "2) Creating RTDN Pub/Sub topic (${TOPIC_NAME}) if missing..."
gcloud pubsub topics describe "${TOPIC_NAME}" --project="${PROJECT_ID}" >/dev/null 2>&1 \
  || gcloud pubsub topics create "${TOPIC_NAME}" --project="${PROJECT_ID}"

echo "3) Granting Google Play RTDN publisher permission on ${TOPIC_NAME}..."
gcloud pubsub topics add-iam-policy-binding "${TOPIC_NAME}" \
  --project="${PROJECT_ID}" \
  --member="serviceAccount:${PLAY_RTDN_SA}" \
  --role="roles/pubsub.publisher"

echo "4) Installing Node dependencies and running tests..."
npm --prefix functions install
npm --prefix functions test

echo "5) Deploying verifyPlaySubscription and handlePlayRtdn..."
firebase deploy --only functions --project "${PROJECT_ID}"

echo "Done! Next: open Google Play Console and link:"
echo " - Topic: projects/${PROJECT_ID}/topics/${TOPIC_NAME}"
echo " - Service Account (Compute default): 788674256631-compute@developer.gserviceaccount.com"
echo "   (Grant: View financial data + Manage orders and subscriptions)"
