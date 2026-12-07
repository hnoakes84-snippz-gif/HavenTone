package com.example.billing

import android.content.Context
import android.util.Log
import com.example.data.model.EntitlementStatus
import com.example.data.model.PlanTier
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.appCheck
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class PendingPurchaseVerification(
    val productId: String,
    val purchaseToken: String,
    val orderId: String?,
    val obfuscatedAccountId: String,
    val alreadyAcknowledgedOnClient: Boolean
)

data class ServerVerificationResult(
    val tier: PlanTier,
    val status: EntitlementStatus,
    val expiresAtMillis: Long,
    val message: String
)

class EntitlementVerificationClient(
    private val appContext: Context
) {
    suspend fun verifyPlayPurchase(
        submission: PendingPurchaseVerification
    ): Result<ServerVerificationResult> = withContext(Dispatchers.IO) {
        try {
            val user = Firebase.auth.currentUser
                ?: return@withContext Result.failure(IllegalStateException("Google Sign-In required before verifying purchase."))
            val idToken = user.getIdToken(false).await().token
                ?: return@withContext Result.failure(IllegalStateException("Unable to retrieve Firebase ID token."))

            val appCheckToken = try {
                Firebase.appCheck.getAppCheckToken(false).await().token
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "App Check token unavailable during purchase verification: ${e.message}")
                null
            }

            val projectId = FirebaseApp.getInstance().options.projectId.orEmpty()
            if (projectId.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Firebase project ID is missing."))
            }

            val endpoint = "https://us-central1-$projectId.cloudfunctions.net/verifyPlaySubscription"
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Authorization", "Bearer $idToken")
                if (!appCheckToken.isNullOrBlank()) {
                    setRequestProperty("X-Firebase-AppCheck", appCheckToken)
                }
            }

            val bodyJson = JSONObject().apply {
                put("productId", submission.productId)
                put("purchaseToken", submission.purchaseToken)
                put("packageName", appContext.packageName)
                put("obfuscatedAccountId", submission.obfuscatedAccountId)
                if (!submission.orderId.isNullOrBlank()) {
                    put("orderId", submission.orderId)
                }
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(bodyJson.toString())
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val rawResponse = stream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()

            if (statusCode !in 200..299) {
                val errMsg = when (statusCode) {
                    404 -> "Server verification endpoint (verifyPlaySubscription) is not deployed yet. Deploy /functions to activate purchases."
                    401, 403 -> "Verification rejected: invalid auth or App Check token ($statusCode)."
                    else -> "Server verification failed ($statusCode): ${rawResponse.take(180)}"
                }
                return@withContext Result.failure(IllegalStateException(errMsg))
            }

            val parsed = JSONObject(rawResponse)
            val tier = PlanTier.fromRaw(parsed.optString("planTier"))
            val status = EntitlementStatus.fromRaw(parsed.optString("status"))
            val expiresAtMillis = parsed.optLong("expiresAtMillis", 0L)
            Result.success(
                ServerVerificationResult(
                    tier = tier,
                    status = status,
                    expiresAtMillis = expiresAtMillis,
                    message = "${tier.displayName} verified (${status.label})."
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Server verification request failed: ${e.message}")
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "EntitlementVerifyClient"

        fun obfuscatedAccountIdForUser(firebaseUid: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("haventone:$firebaseUid".toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }.take(64)
        }
    }
}
