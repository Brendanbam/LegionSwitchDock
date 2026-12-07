package com.legion.switchdock.billing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TrialStatusBanner(
    state: AccessState,
    onUnlockClick: () -> Unit,
    onRestoreClick: () -> Unit
) {
    if (state.isUnlocked) return

    val timeLabel = when {
        state.remainingHoursRoundedUp <= 24 -> "${state.remainingHoursRoundedUp}h left in 3-day free trial"
        state.remainingDaysRoundedUp == 1 -> "1 day left in 3-day free trial"
        else -> "${state.remainingDaysRoundedUp} days left in 3-day free trial"
    }

    Surface(
        color = Color(0xFF121722),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = timeLabel,
                        color = Color(0xFF00E5FF),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "One-time purchase unlocks Tablet Dock forever — no subscription.",
                        color = Color(0xFF9BA8BE),
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = onUnlockClick,
                    enabled = !state.isLoading,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF))
                ) {
                    Text(
                        text = "Unlock ${state.formattedPrice}",
                        color = Color(0xFF06090F),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
            if (!state.statusMessage.isNullOrBlank()) {
                Text(
                    text = state.statusMessage,
                    color = Color(0xFFD6DEEB),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun UnlockPaywallScreen(
    state: AccessState,
    onUnlockClick: () -> Unit,
    onRestoreClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E14))
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xFF121722),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color(0xFF222B3B)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    color = Color(0xFF00E5FF).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tv,
                        contentDescription = null,
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier
                            .padding(14.dp)
                            .size(32.dp)
                    )
                }

                Text(
                    text = "Your 3-Day Free Trial Has Ended",
                    color = Color(0xFFF3F5F8),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = "Unlock the entire Tablet Dock: TV & Game Hub app with a single one-time purchase. No subscriptions or ads.",
                    color = Color(0xFF9BA8BE),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )

                Surface(
                    color = Color(0xFF0D111A),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF1F2736)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UnlockFeatureRow("10-foot controller-driven TV & Game Hub")
                        UnlockFeatureRow("Automatic USB-C / HDMI dock detection & tablet blackout")
                        UnlockFeatureRow("Dedicated TV and XR Glasses profiles & themes")
                        UnlockFeatureRow("Bluetooth controller hub, Quick Menu & custom banners")
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onUnlockClick,
                    enabled = !state.isLoading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = null,
                        tint = Color(0xFF06090F),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = if (state.isLoading) "Opening Google Play…" else "Unlock Full App — ${state.formattedPrice}",
                        color = Color(0xFF06090F),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onRestoreClick,
                    enabled = !state.isLoading,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF263042)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text(
                        text = "Restore Purchase",
                        color = Color(0xFFD6DEEB),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (!state.statusMessage.isNullOrBlank()) {
                    Text(
                        text = state.statusMessage,
                        color = Color(0xFF00E5FF),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun UnlockFeatureRow(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = Color(0xFF00E5FF),
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            color = Color(0xFFE3E8F1),
            fontSize = 13.sp
        )
    }
}
