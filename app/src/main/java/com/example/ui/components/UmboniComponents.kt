package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.connectivity.QrCodeGenerator
import com.example.data.model.AdvanceStatus
import com.example.data.model.DailyActivityType
import com.example.data.model.RolePreference
import com.example.data.security.LocalLockType
import com.example.ui.theme.StatusAcceptedGreen
import com.example.ui.theme.StatusDeclinedRed
import com.example.ui.theme.StatusInitiatedBlue
import com.example.ui.theme.StatusNoAdvanceGrey
import com.example.ui.theme.StatusNotInterestedPurple
import com.example.ui.theme.StatusPendingYellow
import com.example.ui.theme.StatusWithdrawnOrange

fun advanceStatusColor(status: AdvanceStatus): Color = when (status) {
    AdvanceStatus.ACCEPTED -> StatusAcceptedGreen
    AdvanceStatus.DECLINED -> StatusDeclinedRed
    AdvanceStatus.PENDING -> StatusPendingYellow
    AdvanceStatus.ADVANCED -> StatusInitiatedBlue
    AdvanceStatus.WITHDRAWN -> StatusWithdrawnOrange
}

fun dailyActivityColor(type: DailyActivityType): Color = when (type) {
    DailyActivityType.ACCEPTED -> StatusAcceptedGreen
    DailyActivityType.DECLINED -> StatusDeclinedRed
    DailyActivityType.PENDING -> StatusPendingYellow
    DailyActivityType.ADVANCED -> StatusInitiatedBlue
    DailyActivityType.RECEIVED -> StatusInitiatedBlue
    DailyActivityType.NOT_INTERESTED -> StatusNotInterestedPurple
    DailyActivityType.NO_ADVANCE -> StatusNoAdvanceGrey
}

fun avatarIconForIndex(index: Int): ImageVector = when (index.mod(6)) {
    0 -> UmboniIcons.RoundedPark
    1 -> UmboniIcons.RoundedFilterVintage
    2 -> UmboniIcons.RoundedWbSunny
    3 -> UmboniIcons.RoundedSelfImprovement
    4 -> UmboniIcons.RoundedAutoAwesome
    else -> Icons.Rounded.FavoriteBorder
}

@Composable
fun AvatarGlyph(
    index: Int,
    size: Dp = 44.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = avatarIconForIndex(index),
            contentDescription = "Profile emblem",
            tint = tint,
            modifier = Modifier.size(size * 0.54f)
        )
    }
}

@Composable
fun StatusBadge(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
    }
}

@Composable
fun RoleBadge(role: RolePreference) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = "${role.label} view",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SyncStatusPill(
    isOnline: Boolean,
    pendingCount: Int,
    isSyncing: Boolean
) {
    val (icon, text, color) = when {
        isSyncing -> Triple(UmboniIcons.OutlinedSync, "Syncing…", MaterialTheme.colorScheme.primary)
        !isOnline && pendingCount > 0 -> Triple(UmboniIcons.OutlinedCloudOff, "$pendingCount queued", StatusWithdrawnOrange)
        !isOnline -> Triple(UmboniIcons.OutlinedCloudOff, "Offline", StatusNoAdvanceGrey)
        pendingCount > 0 -> Triple(UmboniIcons.OutlinedSync, "$pendingCount pending", StatusPendingYellow)
        else -> Triple(UmboniIcons.OutlinedCloudDone, "Synced", StatusAcceptedGreen)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = text,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
    }
}

@Composable
fun ConsentBanner(modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = UmboniIcons.OutlinedVerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.consent_reminder),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun QrCodeCanvas(
    payload: String,
    modifier: Modifier = Modifier,
    sizeDp: Dp = 200.dp
) {
    val matrix = remember(payload) { QrCodeGenerator.encode(payload) }
    val darkColor = Color(0xFF13241C)
    val bgColor = Color.White

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        shadowElevation = 2.dp,
        modifier = modifier
            .size(sizeDp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            val count = matrix.size
            val cell = minOf(size.width, size.height) / count.toFloat()
            val offsetX = (size.width - cell * count) / 2f
            val offsetY = (size.height - cell * count) / 2f
            for (r in 0 until count) {
                for (c in 0 until count) {
                    if (matrix[r][c]) {
                        drawRect(
                            color = darkColor,
                            topLeft = Offset(offsetX + c * cell, offsetY + r * cell),
                            size = Size(cell + 0.5f, cell + 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyHintCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = UmboniIcons.OutlinedSpa,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun PinLockOverlay(
    biometricEnabled: Boolean,
    lockType: LocalLockType = LocalLockType.PIN,
    onVerifyPin: (String) -> Boolean,
    onRequestBiometric: (android.content.Context, (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val isPassword = lockType == LocalLockType.PASSWORD
    var secret by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = "App locked",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
            Text("UMBONI Locked", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (isPassword) "Enter your local password to unlock your records. No email required."
                else "Enter your local PIN to unlock your records. No email required.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            OutlinedTextField(
                value = secret,
                onValueChange = { value ->
                    val accepted = if (isPassword) {
                        value.length <= 64
                    } else {
                        value.length <= 8 && value.all { it.isDigit() }
                    }
                    if (accepted) {
                        secret = value
                        error = null
                    }
                },
                label = { Text(if (isPassword) "Local Password" else "PIN") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.NumberPassword
                ),
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pin_unlock_input")
            )
            Button(
                onClick = {
                    if (!onVerifyPin(secret)) {
                        error = if (isPassword) "Incorrect password. Try again." else "Incorrect PIN. Try again."
                    }
                },
                enabled = if (isPassword) secret.trim().length >= 6 else secret.length >= 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("pin_unlock_button")
            ) {
                Text("Unlock")
            }
            if (biometricEnabled) {
                OutlinedButton(
                    onClick = {
                        onRequestBiometric(context) { msg -> error = msg }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("biometric_unlock_button")
                ) {
                    Icon(UmboniIcons.OutlinedFingerprint, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use Biometric")
                }
            }
        }
    }
}
