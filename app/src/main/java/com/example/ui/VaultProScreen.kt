package com.example.ui

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.billing.BillingOffer
import com.example.billing.BillingUiStatus
import com.example.data.model.PlanTier
import com.example.data.model.UserProfileDoc
import com.example.data.model.VerifiedEntitlementState
import com.example.ui.theme.AntiqueGold

@Composable
fun VaultProScreen(
    userEmail: String?,
    profile: UserProfileDoc?,
    entitlement: VerifiedEntitlementState,
    billingStatus: BillingUiStatus,
    billingMessage: String?,
    isOnline: Boolean,
    pendingSyncCount: Int,
    onLaunchPurchase: (Activity, BillingOffer) -> Unit,
    onRefreshPurchases: () -> Unit,
    onToggleAutoScrub: (Boolean) -> Unit,
    onRotatePassphrase: (String, (Boolean, String) -> Unit) -> Unit,
    onLockVaultNow: () -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val currentTier = entitlement.tier
    val autoScrub = profile?.autoScrubRawText ?: false

    var showRotateDialog by remember { mutableStateOf(false) }
    var rotateFeedback by remember { mutableStateOf<String?>(null) }

    val offers = when (billingStatus) {
        is BillingUiStatus.Ready -> billingStatus.offers
        is BillingUiStatus.StoreUnavailable -> billingStatus.fallbackCatalog
        BillingUiStatus.Connecting -> emptyList()
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Vault & Subscription Tiers",
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(
                    text = userEmail ?: "Signed in with Google",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Pro & Plus Subscription Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                border = BorderStroke(1.5.dp, AntiqueGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Star,
                                contentDescription = "Subscription tier",
                                tint = AntiqueGold
                            )
                            Text(
                                text = if (currentTier.isPro) "${currentTier.displayName} Active" else "Upgrade HavenTone",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(50.dp)
                        ) {
                            Text(
                                text = if (entitlement.isOfflineCached) "${entitlement.status.label} (Cached)"
                                else entitlement.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Text(
                        text = "• Free Sanctuary: 3 daily checks, 2 threads, 30D pulse, encrypted vault\n" +
                            "• HavenTone Pro ($8.99/mo or $69.99/yr): Unlimited checks, screenshots, .txt import, 90D deep-dive, AI coach evaluations\n" +
                            "• HavenTone Plus ($14.99/mo or $119.99/yr): 365D longitudinal deep-dive & exportable decrypted reflection reports",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )

                    if (billingStatus is BillingUiStatus.StoreUnavailable) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = billingStatus.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (!billingMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = billingMessage,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (!currentTier.isPlus) {
                        offers.chunked(2).forEach { rowOffers ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowOffers.forEach { offer ->
                                    val alreadyOwned = currentTier == offer.tier
                                    Card(
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(
                                            width = if (offer.tier.isPlus) 1.5.dp else 1.dp,
                                            color = if (offer.tier.isPlus) AntiqueGold else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (offer.badge.isNotBlank()) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(50.dp)
                                                ) {
                                                    Text(
                                                        text = offer.badge,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = offer.title,
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = offer.formattedPrice,
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = offer.billingPeriodLabel,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Button(
                                                onClick = {
                                                    (context as? Activity)?.let { act ->
                                                        onLaunchPurchase(act, offer)
                                                    }
                                                },
                                                enabled = !alreadyOwned,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("subscribe_${offer.tier.name}")
                                            ) {
                                                Text(if (alreadyOwned) "Active" else "Subscribe")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRefreshPurchases,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("refresh_purchases_button")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Restore / Verify Play Purchases")
                    }
                }
            }
        }

        // E2EE Encryption & Offline Sync Controls
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = "Encryption status",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Local & Cross-Platform Encryption",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    Text(
                        text = "AES-256-GCM payload encryption is active. Local Keystore protects offline vault access, while PBKDF2-HMAC-SHA256 wraps your key for zero-knowledge Firestore sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Scrub Raw Message Text",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Store only scores, pattern quotes & coaching insights after analysis.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoScrub,
                            onCheckedChange = onToggleAutoScrub,
                            modifier = Modifier.testTag("auto_scrub_switch")
                        )
                    }

                    if (!rotateFeedback.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = rotateFeedback!!,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showRotateDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("rotate_passphrase_button")
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Change Passphrase", style = MaterialTheme.typography.labelMedium)
                        }

                        OutlinedButton(
                            onClick = onLockVaultNow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("lock_vault_button")
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Lock Vault", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Button(
                        onClick = onSyncNow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sync_now_button")
                    ) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = null)
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            if (isOnline) "Sync Encrypted Vault ($pendingSyncCount queued)"
                            else "Offline Vault Ready ($pendingSyncCount queued)"
                        )
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onSignOut,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 700.dp)
                    .height(50.dp)
                    .testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text("Sign Out & Clear Local Session Key")
            }
        }
    }

    if (showRotateDialog) {
        var nextPassphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRotateDialog = false },
            title = { Text("Rotate Recovery Passphrase") },
            text = {
                OutlinedTextField(
                    value = nextPassphrase,
                    onValueChange = { nextPassphrase = it },
                    label = { Text("New Passphrase (min 6 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRotatePassphrase(nextPassphrase) { _, msg ->
                            rotateFeedback = msg
                            showRotateDialog = false
                        }
                    },
                    enabled = nextPassphrase.length >= 6
                ) {
                    Text("Update")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRotateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
