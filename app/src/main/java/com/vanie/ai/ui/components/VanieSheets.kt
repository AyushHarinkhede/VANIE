package com.vanie.ai.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.api.WebSearchProvider
import com.vanie.ai.control.AutomationSettingsSnapshot
import java.util.Locale
import com.vanie.ai.ui.theme.VanieGlassBorder
import com.vanie.ai.ui.theme.VanieLavenderBeam
import com.vanie.ai.ui.theme.VanieMicBlueEnd
import com.vanie.ai.ui.theme.VanieMicBlueStart
import com.vanie.ai.ui.theme.VanieNeonViolet
import com.vanie.ai.ui.theme.VaniePeriwinkleStart
import com.vanie.ai.ui.theme.VanieSoftLavender
import com.vanie.ai.ui.theme.VanieTextMuted
import com.vanie.ai.ui.theme.VanieTextPrimary
import com.vanie.ai.ui.theme.VanieTextSecondary
import com.vanie.ai.ui.theme.VanieVioletCore
import com.vanie.ai.update.VanieAppUpdater
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieHaptics
import com.vanie.ai.util.VanieUserProfile

private val MatteSheetCardBg = Color.White.copy(alpha = 0.05f)
private val MatteSheetCardBorder = Color.White.copy(alpha = 0.14f)

/**
 * Full-screen liquid-glass page that expands directly from its circular 58dp launch button
 * using the exact `liquid-arrive` (860ms) / `liquid-collapse` (480ms) squish-morph keyframes
 * from Liquid_Glass.html:
 * - Arrive: 0% (0.72, 0.72) -> 38% (1.08, 0.88) -> 62% (0.96, 1.06) -> 82% (1.025, 0.985) -> 100% (1, 1)
 * - Collapse: 0% (1, 1) -> 45% (1.04, 0.90) -> 100% (0.72, 0.72)
 */
@Composable
fun LiquidGlassExpansionSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    expansionAlignment: Alignment = Alignment.TopEnd,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val density = LocalDensity.current
    val launcherSizePx = with(density) { 58.dp.roundToPx() }
    val transformOrigin = when (expansionAlignment) {
        Alignment.TopStart -> TransformOrigin(0f, 0f)
        Alignment.TopEnd -> TransformOrigin(1f, 0f)
        else -> TransformOrigin(0.5f, 0f)
    }

    val scaleXAnim = remember { Animatable(0.72f) }
    val scaleYAnim = remember { Animatable(0.72f) }
    val morphProgress = remember { Animatable(0f) }

    androidx.compose.runtime.LaunchedEffect(visible) {
        if (visible) {
            scaleXAnim.snapTo(0.72f)
            scaleYAnim.snapTo(0.72f)
            morphProgress.snapTo(0f)
            scaleXAnim.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 860
                    0.72f at 0 using CubicBezierEasing(0.2f, 1.35f, 0.35f, 1f)
                    1.08f at 327
                    0.96f at 533
                    1.025f at 705
                    1.0f at 860
                }
            )
        } else {
            scaleXAnim.animateTo(
                targetValue = 0.72f,
                animationSpec = keyframes {
                    durationMillis = 480
                    1.0f at 0 using CubicBezierEasing(0.6f, -0.1f, 0.8f, 0.4f)
                    1.04f at 216
                    0.72f at 480
                }
            )
        }
    }
    androidx.compose.runtime.LaunchedEffect(visible) {
        if (visible) {
            scaleYAnim.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 860
                    0.72f at 0 using CubicBezierEasing(0.2f, 1.35f, 0.35f, 1f)
                    0.88f at 327
                    1.06f at 533
                    0.985f at 705
                    1.0f at 860
                }
            )
        } else {
            scaleYAnim.animateTo(
                targetValue = 0.72f,
                animationSpec = keyframes {
                    durationMillis = 480
                    1.0f at 0 using CubicBezierEasing(0.6f, -0.1f, 0.8f, 0.4f)
                    0.90f at 216
                    0.72f at 480
                }
            )
        }
    }
    androidx.compose.runtime.LaunchedEffect(visible) {
        morphProgress.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = tween(
                durationMillis = if (visible) 520 else 320,
                easing = if (visible) CubicBezierEasing(0.2f, 1.15f, 0.35f, 1f) else FastOutSlowInEasing
            )
        )
    }

    val dynamicCornerDp = (40f + (1f - morphProgress.value.coerceIn(0f, 1f)) * 28f).dp

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(180))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.fillMaxSize(),
            enter = expandIn(
                expandFrom = expansionAlignment,
                initialSize = { targetSize ->
                    IntSize(
                        launcherSizePx.coerceAtMost(targetSize.width),
                        launcherSizePx.coerceAtMost(targetSize.height)
                    )
                },
                animationSpec = tween(640, easing = CubicBezierEasing(0.2f, 1.25f, 0.35f, 1f))
            ) + fadeIn(tween(150)),
            exit = shrinkOut(
                shrinkTowards = expansionAlignment,
                targetSize = { targetSize ->
                    IntSize(
                        launcherSizePx.coerceAtMost(targetSize.width),
                        launcherSizePx.coerceAtMost(targetSize.height)
                    )
                },
                animationSpec = tween(420, easing = CubicBezierEasing(0.6f, 0.0f, 0.8f, 0.4f))
            ) + fadeOut(tween(260))
        ) {
            LiquidGlassContainer(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(8.dp)
                    .graphicsLayer {
                        this.transformOrigin = transformOrigin
                        scaleX = scaleXAnim.value
                        scaleY = scaleYAnim.value
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(dynamicCornerDp),
                topTint = Color(0xFF10152B).copy(alpha = 0.78f),
                bottomTint = Color(0xFF050712).copy(alpha = 0.88f),
                glowTint = VanieNeonViolet.copy(alpha = 0.14f),
                glowSecondaryTint = VaniePeriwinkleStart.copy(alpha = 0.11f),
                borderStart = Color.White.copy(alpha = 0.60f),
                borderMid = Color.Transparent,
                borderEnd = Color.White.copy(alpha = 0.22f),
                blurRadius = 14.dp,
                shadowElevation = 18.dp,
                ambientGlowAlpha = 0.12f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content
                )
            }
        }
    }
}

/**
 * Animated centered Liquid Glass confirmation modal for destructive or sensitive actions
 * (Clear Chat History warning & Export Chat confirmation).
 */
@Composable
fun LiquidGlassConfirmationDialog(
    visible: Boolean,
    icon: ImageVector,
    accent: Color,
    title: String,
    message: String,
    confirmLabel: String,
    cancelLabel: String = "Cancel",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF010207).copy(alpha = 0.78f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(200)) + scaleIn(
                initialScale = 0.86f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 400f)
            ),
            exit = fadeOut(tween(150)) + scaleOut(
                targetScale = 0.88f,
                animationSpec = tween(150)
            )
        ) {
            LiquidGlassContainer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(40.dp),
                topTint = Color(0xFF10152B).copy(alpha = 0.82f),
                bottomTint = Color(0xFF050712).copy(alpha = 0.92f),
                glowTint = accent.copy(alpha = 0.18f),
                borderStart = Color.White.copy(alpha = 0.60f),
                borderMid = Color.Transparent,
                borderEnd = Color.White.copy(alpha = 0.22f),
                blurRadius = 14.dp,
                shadowElevation = 18.dp,
                ambientGlowAlpha = 0.12f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.20f))
                                .border(1.dp, accent.copy(alpha = 0.50f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = title,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    Text(
                        text = message,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = Color.White.copy(alpha = 0.84f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ControlActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Close,
                            label = cancelLabel,
                            enabled = true,
                            accent = Color.White.copy(alpha = 0.78f),
                            onClick = onDismiss
                        )
                        ControlActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Check,
                            label = confirmLabel,
                            enabled = true,
                            accent = accent,
                            onClick = {
                                onConfirm()
                                onDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Animated Liquid Glass modal for downloading and installing VANIE updates.
 */
@Composable
fun LiquidGlassUpdateDialog(
    visible: Boolean,
    updateState: VanieAppUpdater.UpdateUiState,
    onCheckUpdate: () -> Unit,
    onDownloadAndInstall: (forceDownload: Boolean) -> Unit,
    onInstallReadyApk: () -> Unit,
    onCancelUpdate: () -> Unit,
    onToggleAutoWifi: (Boolean) -> Unit = {},
    onDismissBanner: () -> Unit = {},
    onDismiss: () -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val isBusy = updateState.status in setOf("checking", "downloading", "verifying")
    val statusMessage = when (updateState.status) {
        "idle" -> "Check for the latest update."
        "checking" -> "Checking for updates..."
        "downloading" -> "Downloading update..."
        "verifying" -> "Finishing download..."
        "available" -> "A new update is ready to download."
        "up_to_date" -> "You’re using the latest version."
        "ready" -> "Download complete. Ready to install."
        "needs_permission" -> "Allow VANIE to install updates in Android settings, then tap Install."
        "installing" -> "Confirm installation in the Android prompt."
        "error" -> updateState.message.ifBlank { "Couldn't connect. Check your internet connection and try again." }
        else -> updateState.message.ifBlank { "Check for the latest update." }
    }

    fun formatUpdateSize(bytes: Long): String {
        val megabytes = bytes / (1024f * 1024f)
        return if (megabytes >= 1024f) {
            String.format(Locale.US, "%.1f GB", megabytes / 1024f)
        } else {
            String.format(Locale.US, "%.1f MB", megabytes)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF020309).copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (!isBusy) onDismiss() }
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(200)) + scaleIn(
                initialScale = 0.86f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 400f)
            ),
            exit = fadeOut(tween(150)) + scaleOut(
                targetScale = 0.88f,
                animationSpec = tween(150)
            )
        ) {
            LiquidGlassContainer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(40.dp),
                topTint = Color(0xFF10152B).copy(alpha = 0.82f),
                bottomTint = Color(0xFF050712).copy(alpha = 0.92f),
                glowTint = VaniePeriwinkleStart.copy(alpha = 0.18f),
                borderStart = Color.White.copy(alpha = 0.60f),
                borderMid = Color.Transparent,
                borderEnd = Color.White.copy(alpha = 0.22f),
                blurRadius = 14.dp,
                shadowElevation = 18.dp,
                ambientGlowAlpha = 0.12f
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            VanieEmblemLogo(
                                modifier = Modifier.size(36.dp),
                                strokeScale = 4.2f,
                                showHalo = true,
                                pulseGlow = isBusy
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "VANIE Update",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Text(
                                    text = "Installed build #${updateState.currentVersionCode.coerceAtLeast(1)}",
                                    fontSize = 11.sp,
                                    color = VanieTextMuted
                                )
                            }
                        }

                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = VanieTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (updateState.justUpdatedToBanner.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF34D399).copy(alpha = 0.14f))
                                .border(1.dp, Color(0xFF34D399).copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = updateState.justUpdatedToBanner,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White
                                )
                            }
                            IconButton(
                                onClick = onDismissBanner,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, VanieGlassBorder, RoundedCornerShape(16.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = statusMessage,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = if (updateState.status == "error") {
                                    Color(0xFFFF9A9A)
                                } else {
                                    Color.White.copy(alpha = 0.92f)
                                }
                            )

                            if (updateState.remoteVersionCode > 0L) {
                                Text(
                                    text = "Latest published build #${updateState.remoteVersionCode}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = VaniePeriwinkleStart
                                )
                            }

                            if (updateState.totalBytes > 0L && updateState.status != "downloading") {
                                Text(
                                    text = "Download size: ${formatUpdateSize(updateState.totalBytes)}",
                                    fontSize = 11.sp,
                                    color = VanieTextMuted
                                )
                            }

                            if (updateState.updatedAtLabel.isNotBlank()) {
                                Text(
                                    text = "Published ${updateState.updatedAtLabel}",
                                    fontSize = 11.sp,
                                    color = VanieTextMuted
                                )
                            }

                            if (updateState.status == "checking" || updateState.status == "verifying") {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                    color = VanieNeonViolet,
                                    trackColor = Color.White.copy(alpha = 0.14f)
                                )
                            } else if (updateState.status == "downloading") {
                                LinearProgressIndicator(
                                    progress = { updateState.progress.coerceIn(0, 100) / 100f },
                                    color = VanieNeonViolet,
                                    trackColor = Color.White.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                                val speedBytesPerSec = updateState.downloadSpeedBytesPerSec
                                val speed = when {
                                    speedBytesPerSec <= 0L -> "Calculating speed..."
                                    speedBytesPerSec >= 1024L * 1024L ->
                                        String.format(Locale.US, "%.1f MB/s", speedBytesPerSec / (1024f * 1024f))
                                    else -> "${(speedBytesPerSec / 1024L).coerceAtLeast(1L)} KB/s"
                                }
                                val transfer = if (updateState.totalBytes > 0L) {
                                    "${formatUpdateSize(updateState.downloadedBytes)} / ${formatUpdateSize(updateState.totalBytes)}"
                                } else {
                                    formatUpdateSize(updateState.downloadedBytes)
                                }
                                Text(
                                    text = "$transfer • $speed",
                                    fontSize = 11.sp,
                                    color = VanieTextMuted
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.045f))
                            .border(1.dp, VanieGlassBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = VaniePeriwinkleStart,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Auto-download over Wi-Fi",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color.White
                                )
                                Text(
                                    text = "Saves mobile data",
                                    fontSize = 10.sp,
                                    color = VanieTextMuted
                                )
                            }
                        }
                        Switch(
                            checked = updateState.autoDownloadOnWifi,
                            onCheckedChange = onToggleAutoWifi,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = VanieNeonViolet,
                                uncheckedThumbColor = VanieTextMuted,
                                uncheckedTrackColor = Color.White.copy(alpha = 0.14f)
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when {
                            isBusy -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.Close,
                                    label = "Cancel download",
                                    enabled = true,
                                    accent = Color(0xFFF87171),
                                    onClick = onCancelUpdate
                                )
                            }
                            updateState.readyToInstall -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.SystemUpdate,
                                    label = if (updateState.status == "needs_permission") {
                                        "Allow & Install"
                                    } else {
                                        "Install & Replace"
                                    },
                                    enabled = true,
                                    accent = Color(0xFF34D399),
                                    onClick = onInstallReadyApk
                                )
                            }
                            updateState.status == "available" -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.Download,
                                    label = "Download",
                                    enabled = true,
                                    accent = Color(0xFF34D399),
                                    onClick = { onDownloadAndInstall(false) }
                                )
                            }
                            else -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.Refresh,
                                    label = if (updateState.status == "idle") "Check for updates" else "Check again",
                                    enabled = true,
                                    accent = VaniePeriwinkleStart,
                                    onClick = onCheckUpdate
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Animated Liquid Glass User Profile Editor supporting Google account auto-sync,
 * uploading/changing/removing profile photo, and editing Name, Age, City, and Bio.
 */
@Composable
fun VanieUserProfileSheet(
    visible: Boolean,
    profile: VanieUserProfile,
    googleSyncBusy: Boolean = false,
    googleSyncStatus: String? = null,
    customGoogleClientId: String = "",
    onDismiss: () -> Unit,
    onGoogleSignIn: () -> Unit = {},
    onGooglePkceSignIn: (String) -> Unit = {},
    onGoogleSignOut: () -> Unit = {},
    onSaveProfile: (name: String, age: Int?, city: String, bio: String, avatarPath: String) -> Unit
) {
    val context = LocalContext.current
    var nameInput by remember(profile.name, visible) {
        mutableStateOf(if (profile.name == "Friend") "" else profile.name)
    }
    var ageInput by remember(profile.age, visible) {
        mutableStateOf(profile.age?.toString() ?: "")
    }
    var cityInput by remember(profile.city, visible) { mutableStateOf(profile.city) }
    var bioInput by remember(profile.bio, visible) { mutableStateOf(profile.bio) }
    var avatarPathInput by remember(profile.avatarPath, visible) { mutableStateOf(profile.avatarPath) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            val savedPath = VanieChatStorage.saveProfileAvatarFromUri(context, pickedUri)
            if (savedPath != null) {
                avatarPathInput = savedPath
                VanieHaptics.performSuccess(context)
                Toast.makeText(context, "Photo selected", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Could not load selected image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LiquidGlassExpansionSheet(
        visible = visible,
        onDismiss = onDismiss,
        expansionAlignment = Alignment.TopStart
    ) {
        // Sheet Header Title + Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(VanieVioletCore.copy(alpha = 0.32f))
                        .border(1.dp, VaniePeriwinkleStart.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = VanieLavenderBeam,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(11.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Your Profile",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Personalize your identity and preferences",
                        fontSize = 11.sp,
                        color = VanieTextMuted
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = VanieTextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Profile Identity & Photo Selector Card
        LiquidGlassContainer(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            topTint = Color(0xFF131932).copy(alpha = 0.72f),
            bottomTint = Color(0xFF0A0D1C).copy(alpha = 0.84f),
            glowTint = VaniePeriwinkleStart.copy(alpha = 0.12f),
            borderStart = Color.White.copy(alpha = 0.28f),
            borderMid = VaniePeriwinkleStart.copy(alpha = 0.22f),
            borderEnd = Color.White.copy(alpha = 0.10f),
            blurRadius = 16.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.clickable { imagePickerLauncher.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    VanieAvatarGraphic(
                        avatarPath = avatarPathInput,
                        avatarSize = 64.dp,
                        independentLogoSize = 64.dp,
                        pulseGlow = true
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(VanieMicBlueStart, VanieVioletCore)
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column {
                        Text(
                            text = nameInput.trim().ifBlank { "Friend" },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = cityInput.trim().ifBlank { "Tap avatar to upload photo" },
                            fontSize = 11.sp,
                            color = VanieTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.PhotoCamera,
                            label = if (avatarPathInput.isBlank()) "Add Photo" else "Change",
                            enabled = true,
                            accent = VaniePeriwinkleStart,
                            onClick = {
                                VanieHaptics.performClick(context)
                                imagePickerLauncher.launch("image/*")
                            }
                        )
                        if (avatarPathInput.isNotBlank()) {
                            ControlActionPill(
                                modifier = Modifier.weight(0.85f),
                                icon = Icons.Rounded.DeleteOutline,
                                label = "Remove",
                                enabled = true,
                                accent = Color(0xFFF87171),
                                onClick = {
                                    VanieHaptics.performClick(context)
                                    VanieChatStorage.deleteProfileAvatar(context, avatarPathInput)
                                    avatarPathInput = ""
                                }
                            )
                        }
                    }
                }
            }
        }

        // Google account card
        GoogleAccountSyncCard(
            profile = profile,
            syncBusy = googleSyncBusy,
            syncStatus = googleSyncStatus,
            customClientId = customGoogleClientId,
            onGoogleSignIn = onGoogleSignIn,
            onGooglePkceSignIn = onGooglePkceSignIn,
            onGoogleSignOut = onGoogleSignOut
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = "PERSONAL DETAILS",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = VanieTextSecondary.copy(alpha = 0.85f),
            modifier = Modifier.padding(start = 2.dp)
        )

        GlassProfileField(
            label = "Your Name",
            value = nameInput,
            placeholder = "e.g. Ayush",
            onValueChange = { nameInput = it }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(modifier = Modifier.weight(0.65f)) {
                GlassProfileField(
                    label = "Age",
                    value = ageInput,
                    placeholder = "e.g. 21",
                    keyboardType = KeyboardType.Number,
                    onValueChange = { next ->
                        if (next.length <= 3 && next.all { it.isDigit() }) {
                            ageInput = next
                        }
                    }
                )
            }
            Box(modifier = Modifier.weight(1.35f)) {
                GlassProfileField(
                    label = "Main Location / City",
                    value = cityInput,
                    placeholder = "e.g. Bhopal",
                    onValueChange = { cityInput = it }
                )
            }
        }

        GlassProfileField(
            label = "Preferences / Notes",
            value = bioInput,
            placeholder = "e.g. Reply in concise Hinglish",
            onValueChange = { bioInput = it },
            singleLine = false
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(VanieMicBlueStart, VanieVioletCore)
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.36f), RoundedCornerShape(999.dp))
                .clickable {
                    val cleanName = nameInput.trim().ifBlank { "Friend" }
                    val parsedAge = ageInput.trim().toIntOrNull()?.takeIf { it in 1..130 }
                    VanieHaptics.performSuccess(context)
                    onSaveProfile(cleanName, parsedAge, cityInput.trim(), bioInput.trim(), avatarPathInput)
                    onDismiss()
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Save Profile", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

/**
 * Animated Liquid Glass Menu Hover Sheet:
 * Top Update button -> Profile card -> Export/Clear (with Confirmation) ->
 * Voice Replies -> System routing -> Chat Add-ons -> Device Controls.
 */
@Composable
fun VanieChatControlsSheet(
    visible: Boolean,
    profile: VanieUserProfile,
    apiSettings: ApiSettingsSnapshot,
    automationSettings: AutomationSettingsSnapshot = AutomationSettingsSnapshot(),
    accessibilityControlConnected: Boolean = false,
    updateState: VanieAppUpdater.UpdateUiState = VanieAppUpdater.UpdateUiState(),
    apiTestStatus: String?,
    hasMessages: Boolean,
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onChangeSpeechRate: (Float) -> Unit = {},
    onToggleConciseMode: (Boolean) -> Unit = {},
    onToggleAutoListen: (Boolean) -> Unit = {},
    onToggleFloatingBubble: (Boolean) -> Unit = {},
    onRequestClearChat: () -> Unit,
    onRequestExportChat: () -> Unit,
    onQuickPromptClick: (String) -> Unit = {},
    onSaveApiConfig: (ApiSettingsSnapshot) -> Unit,
    onTestApiConnection: (ApiSettingsSnapshot) -> Unit,
    onUpdateAutomation: (AutomationSettingsSnapshot) -> Unit = {},
    onOpenSpecialPermission: (String) -> Unit = {},
    onRequestSystemReport: () -> Unit = {}
) {
    val context = LocalContext.current
    var onlineAiEnabled by remember(apiSettings, visible) { mutableStateOf(apiSettings.onlineAiEnabled) }
    var selectedProvider by remember(apiSettings, visible) { mutableStateOf(ApiProvider.fromId(apiSettings.provider)) }
    var keyInput by remember(apiSettings, visible) { mutableStateOf("") }
    var modelInput by remember(apiSettings, visible) { mutableStateOf(apiSettings.effectiveModel()) }
    var baseUrlInput by remember(apiSettings, visible) { mutableStateOf(apiSettings.customBaseUrl) }
    var liveWebGrounding by remember(apiSettings, visible) { mutableStateOf(apiSettings.liveWebGroundingEnabled) }
    var liveToolApis by remember(apiSettings, visible) { mutableStateOf(apiSettings.toolerApisEnabled) }
    var selectedSearchProvider by remember(apiSettings, visible) {
        mutableStateOf(WebSearchProvider.fromId(apiSettings.webSearchProvider))
    }
    var searchKeyInput by remember(apiSettings, visible) { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var showSearchKey by remember { mutableStateOf(false) }
    var showAiChooser by remember(visible) { mutableStateOf(false) }
    var showInternetInfoPanel by remember(visible) { mutableStateOf(false) }
    var showAutomationPanel by remember { mutableStateOf(false) }

    fun currentAiDraft(
        nextOnline: Boolean = onlineAiEnabled,
        nextProvider: ApiProvider = selectedProvider,
        nextModel: String = modelInput,
        nextWebGrounding: Boolean = liveWebGrounding,
        nextToolApis: Boolean = liveToolApis,
        nextSearchProvider: WebSearchProvider = selectedSearchProvider
    ): ApiSettingsSnapshot {
        val resolvedKey = if (keyInput.isNotBlank()) keyInput.trim() else apiSettings.apiKey
        val resolvedSearchKey = if (searchKeyInput.isNotBlank()) searchKeyInput.trim() else apiSettings.webSearchApiKey
        return apiSettings.copy(
            onlineAiEnabled = nextOnline,
            provider = nextProvider.id,
            apiKey = resolvedKey,
            model = nextModel.trim().ifBlank { nextProvider.defaultModel },
            customBaseUrl = baseUrlInput.trim(),
            liveWebGroundingEnabled = nextWebGrounding,
            webFallbackEnabled = nextWebGrounding,
            toolerApisEnabled = nextToolApis,
            webSearchProvider = nextSearchProvider.id,
            webSearchApiKey = resolvedSearchKey
        )
    }

    val activeAiLabel = when {
        !onlineAiEnabled && (liveWebGrounding || liveToolApis) ->
            "Offline brain + smart live API routing"
        !onlineAiEnabled -> "VANIE Offline Brain"
        liveWebGrounding || liveToolApis ->
            "${selectedProvider.displayName} + smart web/API routing"
        else -> selectedProvider.displayName
    }

    LiquidGlassExpansionSheet(
        visible = visible,
        onDismiss = onDismiss,
        expansionAlignment = Alignment.TopEnd
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(VanieVioletCore.copy(alpha = 0.32f))
                        .border(1.dp, VaniePeriwinkleStart.copy(alpha = 0.28f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SettingsSuggest,
                        contentDescription = null,
                        tint = VanieLavenderBeam,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(11.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Menu",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Personalize how VANIE works",
                        fontSize = 11.sp,
                        color = VanieTextMuted
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.06f))
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = VanieTextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // 1. User Profile Info Card
        LiquidGlassContainer(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    VanieHaptics.performClick(context)
                    onDismiss()
                    onOpenProfile()
                },
            shape = RoundedCornerShape(22.dp),
            topTint = Color(0xFF151B30).copy(alpha = 0.72f),
            bottomTint = Color(0xFF080B17).copy(alpha = 0.84f),
            glowTint = VaniePeriwinkleStart.copy(alpha = 0.10f),
            borderStart = Color.White.copy(alpha = 0.24f),
            borderMid = VaniePeriwinkleStart.copy(alpha = 0.16f),
            borderEnd = Color.White.copy(alpha = 0.08f),
            blurRadius = 16.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VanieAvatarGraphic(
                    avatarPath = profile.avatarPath,
                    avatarSize = 46.dp,
                    independentLogoSize = 46.dp,
                    pulseGlow = false
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name.ifBlank { "Friend" },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    val sub = listOfNotNull(
                        profile.age?.let { "Age $it" },
                        profile.city.takeIf { it.isNotBlank() },
                        profile.bio.takeIf { it.isNotBlank() }
                    ).joinToString(" • ").ifBlank { "Tap to edit profile & photo" }
                    Text(
                        text = sub,
                        fontSize = 12.sp,
                        color = VanieTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit Profile",
                    tint = VanieTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // 2. Export Chat & Clear Chat (both trigger confirmation warnings — never direct!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ControlActionPill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Download,
                label = "Export Chat",
                enabled = hasMessages,
                accent = VaniePeriwinkleStart,
                onClick = {
                    VanieHaptics.performClick(context)
                    onDismiss()
                    onRequestExportChat()
                }
            )
            ControlActionPill(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.DeleteSweep,
                label = "Clear Chat",
                enabled = hasMessages,
                accent = Color(0xFFF87171),
                onClick = {
                    VanieHaptics.performClick(context)
                    onDismiss()
                    onRequestClearChat()
                }
            )
        }

        // 3. Voice Replies + Voice Speed + Auto-Listen
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MatteSheetCardBg)
                .border(1.dp, MatteSheetCardBorder, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = VaniePeriwinkleStart,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Voice Replies", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    Text("Speak VANIE answers out loud", fontSize = 11.sp, color = VanieTextMuted)
                }
                Switch(
                    checked = profile.ttsEnabled,
                    onCheckedChange = onToggleTts,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = VanieMicBlueEnd
                    )
                )
            }

            if (profile.ttsEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = VanieLavenderBeam,
                        modifier = Modifier.size(16.dp)
                    )
                    Text("Speed", fontSize = 12.sp, color = VanieTextSecondary)
                    listOf(0.85f to "0.85x", 1.0f to "1.0x", 1.15f to "1.15x").forEach { (rate, label) ->
                        val active = kotlin.math.abs(profile.speechRate - rate) < 0.05f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (active) VanieVioletCore.copy(alpha = 0.42f)
                                    else Color.White.copy(alpha = 0.06f)
                                )
                                .border(
                                    1.dp,
                                    if (active) VanieNeonViolet else VanieGlassBorder,
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable { onChangeSpeechRate(rate) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(label, fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // System routing chooses between the configured AI, live web search and utility APIs.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            VanieVioletCore.copy(alpha = 0.26f),
                            VanieMicBlueStart.copy(alpha = 0.16f)
                        )
                    )
                )
                .border(1.dp, VaniePeriwinkleStart.copy(alpha = 0.26f), RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.SettingsSuggest,
                contentDescription = null,
                tint = VanieLavenderBeam,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "System",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = "VANIE understands each request and routes it to the best available AI, web source or live utility.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = VanieTextSecondary
                )
            }
        }

        // AI provider and API credentials are configured inside System settings.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MatteSheetCardBg)
                .border(1.dp, MatteSheetCardBorder, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        VanieHaptics.performClick(context)
                        showAiChooser = !showAiChooser
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = VanieLavenderBeam,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "AI provider",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = activeAiLabel,
                            fontSize = 12.sp,
                            color = VanieTextMuted
                        )
                    }
                }
                Icon(
                    imageVector = if (showAiChooser) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "AI provider settings",
                    tint = VanieLavenderBeam
                )
            }

            AnimatedVisibility(
                visible = showAiChooser,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AiRadioOptionRow(
                        title = "VANIE Offline Brain",
                        subtitle = "Fast private on-device AI & device control",
                        selected = !onlineAiEnabled,
                        onSelect = {
                            onlineAiEnabled = false
                            onSaveApiConfig(currentAiDraft(nextOnline = false))
                        }
                    )

                    ApiProvider.entries.forEach { provider ->
                        val isChosen = onlineAiEnabled && selectedProvider == provider
                        AiRadioOptionRow(
                            title = provider.displayName,
                            subtitle = provider.defaultModel,
                            selected = isChosen,
                            onSelect = {
                                onlineAiEnabled = true
                                selectedProvider = provider
                                modelInput = provider.defaultModel
                                onSaveApiConfig(
                                    currentAiDraft(
                                        nextOnline = true,
                                        nextProvider = provider,
                                        nextModel = provider.defaultModel
                                    )
                                )
                            }
                        )
                    }

                    if (onlineAiEnabled) {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            label = { Text("Access Key") },
                            placeholder = {
                                Text(
                                    if (apiSettings.apiKey.isNotBlank()) "Saved (${apiSettings.maskedKey()})"
                                    else "Paste key for ${selectedProvider.displayName}"
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle key visibility",
                                        tint = VanieTextMuted
                                    )
                                }
                            },
                            colors = glassTextFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = modelInput,
                            onValueChange = { modelInput = it },
                            label = { Text("Model") },
                            singleLine = true,
                            colors = glassTextFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (selectedProvider == ApiProvider.CUSTOM) {
                            OutlinedTextField(
                                value = baseUrlInput,
                                onValueChange = { baseUrlInput = it },
                                label = { Text("Custom Endpoint URL") },
                                placeholder = { Text("https://your-endpoint/v1") },
                                singleLine = true,
                                colors = glassTextFieldColors(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (!apiTestStatus.isNullOrBlank()) {
                            Text(text = apiTestStatus, fontSize = 12.sp, color = VanieTextSecondary)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ControlActionPill(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Rounded.Check,
                                label = "Apply",
                                enabled = true,
                                accent = VanieMicBlueStart,
                                onClick = { onSaveApiConfig(currentAiDraft()) }
                            )
                            ControlActionPill(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Rounded.AutoAwesome,
                                label = "Verify",
                                enabled = true,
                                accent = VanieNeonViolet,
                                onClick = { onTestApiConnection(currentAiDraft()) }
                            )
                        }
                    }
                }
            }
        }

        // Live Internet Info & Search APIs remain part of the System group.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MatteSheetCardBg)
                .border(1.dp, MatteSheetCardBorder, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        VanieHaptics.performClick(context)
                        showInternetInfoPanel = !showInternetInfoPanel
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = VaniePeriwinkleStart,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Live Knowledge & APIs",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Text(
                            text = if (liveWebGrounding) {
                                "${selectedSearchProvider.displayName} · automatic"
                            } else {
                                "Live web grounding off"
                            },
                            fontSize = 12.sp,
                            color = VanieTextMuted
                        )
                    }
                }
                Icon(
                    imageVector = if (showInternetInfoPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Live Knowledge & APIs",
                    tint = VaniePeriwinkleStart
                )
            }

            AnimatedVisibility(
                visible = showInternetInfoPanel,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlSwitchRow(
                        icon = Icons.Rounded.Public,
                        title = "Auto Web Grounding",
                        subtitle = "Fetch live web info to enrich AI & free answers",
                        checked = liveWebGrounding,
                        onCheckedChange = { enabled ->
                            liveWebGrounding = enabled
                            onSaveApiConfig(currentAiDraft(nextWebGrounding = enabled))
                        }
                    )

                    ControlSwitchRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Live Utility APIs (No Key)",
                        subtitle = "News, Crypto, Weather, FX, Countries, Recipes, Books, Time",
                        checked = liveToolApis,
                        onCheckedChange = { enabled ->
                            liveToolApis = enabled
                            onSaveApiConfig(currentAiDraft(nextToolApis = enabled))
                        }
                    )

                    WebSearchProvider.entries.forEach { searchOpt ->
                        val isChosen = selectedSearchProvider == searchOpt
                        AiRadioOptionRow(
                            title = searchOpt.displayName,
                            subtitle = searchOpt.description,
                            selected = isChosen,
                            onSelect = {
                                selectedSearchProvider = searchOpt
                                onSaveApiConfig(currentAiDraft(nextSearchProvider = searchOpt))
                            }
                        )
                    }

                    if (selectedSearchProvider.requiresKey) {
                        OutlinedTextField(
                            value = searchKeyInput,
                            onValueChange = { searchKeyInput = it },
                            label = { Text("${selectedSearchProvider.displayName} Key") },
                            placeholder = {
                                Text(
                                    if (apiSettings.webSearchApiKey.isNotBlank()) "Saved (${apiSettings.maskedWebSearchKey()})"
                                    else "Paste search key (optional)"
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showSearchKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showSearchKey = !showSearchKey }) {
                                    Icon(
                                        imageVector = if (showSearchKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle search key visibility",
                                        tint = VanieTextMuted
                                    )
                                }
                            },
                            colors = glassTextFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        ControlActionPill(
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Check,
                            label = "Save Search Key",
                            enabled = true,
                            accent = VaniePeriwinkleStart,
                            onClick = { onSaveApiConfig(currentAiDraft()) }
                        )
                    }
                }
            }
        }

        // 5. Useful Chat Add-ons
        ControlSwitchRow(
            icon = Icons.Rounded.GraphicEq,
            title = "Continuous Voice Chat",
            subtitle = "Keep listening until stopped or 'bye' / 'thanks' / 'ab ho gaya'",
            checked = profile.autoListenAfterReply,
            onCheckedChange = onToggleAutoListen
        )

        ControlSwitchRow(
            icon = Icons.Rounded.AutoAwesome,
            title = "Floating Live Bubble (BG RAM)",
            subtitle = "Hover live VANIE orb over any app when minimized",
            checked = profile.floatingBubbleEnabled,
            onCheckedChange = onToggleFloatingBubble
        )

        ControlSwitchRow(
            icon = Icons.Rounded.Edit,
            title = "Short & Crisp Answers",
            subtitle = "Keep chat answers compact by default",
            checked = profile.conciseMode,
            onCheckedChange = onToggleConciseMode
        )

        // 6. Smart Device Control & Automation
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MatteSheetCardBg)
                .border(1.dp, MatteSheetCardBorder, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAutomationPanel = !showAutomationPanel },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.SettingsSuggest,
                        contentDescription = null,
                        tint = VaniePeriwinkleStart,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Device Automation",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        val activeCount = listOf(
                            automationSettings.bgVoiceControlEnabled,
                            automationSettings.autoAnnounceIncomingCalls,
                            automationSettings.autoAnswerCalls,
                            automationSettings.autoReplyMissedCalls,
                            automationSettings.autoReplyMessages,
                            automationSettings.autoReadMessages,
                            automationSettings.localControlApiEnabled
                        ).count { it }
                        Text(
                            text = if (activeCount == 0) "BG voice, silent call/msg control & step automation"
                            else "$activeCount live control module(s) active",
                            fontSize = 11.sp,
                            color = VanieTextMuted
                        )
                    }
                }
                Icon(
                    imageVector = if (showAutomationPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Manage",
                    tint = VaniePeriwinkleStart
                )
            }

            if (showAutomationPanel) {
                ControlSwitchRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Background Live Voice ('VANIE')",
                    subtitle = "Listens for voice commands in the background with an ongoing notification; needs microphone and notification access",
                    checked = automationSettings.bgVoiceControlEnabled,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(bgVoiceControlEnabled = it))
                    }
                )

                ControlSwitchRow(
                    icon = Icons.Rounded.Call,
                    title = "Auto-Announce Caller Name",
                    subtitle = if (automationSettings.autoAnnounceIncomingCalls) {
                        "Speaks caller name once (respects Silent/Mute)"
                    } else {
                        "Silent by default — speaks only when you ask 'VANIE kiska call hai'"
                    },
                    checked = automationSettings.autoAnnounceIncomingCalls,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(autoAnnounceIncomingCalls = it))
                    }
                )

                ControlSwitchRow(
                    icon = Icons.Rounded.Call,
                    title = "Auto-Answer Calls",
                    subtitle = "Pick up ringing calls after ${automationSettings.autoAnswerDelaySec}s on speakerphone",
                    checked = automationSettings.autoAnswerCalls,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(autoAnswerCalls = it))
                    }
                )

                ControlSwitchRow(
                    icon = Icons.Rounded.Call,
                    title = "Auto-Reply Missed Calls (SMS)",
                    subtitle = "Send busy message automatically if a call is missed",
                    checked = automationSettings.autoReplyMissedCalls,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(autoReplyMissedCalls = it))
                    }
                )

                ControlSwitchRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Auto-Reply Incoming Messages",
                    subtitle = "Reply via WhatsApp/Telegram/SMS notifications",
                    checked = automationSettings.autoReplyMessages,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(autoReplyMessages = it))
                    }
                )

                ControlSwitchRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = "Read Incoming Messages Aloud",
                    subtitle = if (automationSettings.autoReadMessages) {
                        "Auto-reads aloud (skipped when muted/DND)"
                    } else {
                        "Silent by default — asks only on 'VANIE kiska message / read message'"
                    },
                    checked = automationSettings.autoReadMessages,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(autoReadMessages = it))
                    }
                )

                ControlSwitchRow(
                    icon = Icons.Rounded.SettingsSuggest,
                    title = "Local Control Bridge",
                    subtitle = if (automationSettings.localControlApiEnabled) {
                        "Active on port ${automationSettings.localControlPort}"
                    } else {
                        "Enable local background control bridge"
                    },
                    checked = automationSettings.localControlApiEnabled,
                    onCheckedChange = {
                        onUpdateAutomation(automationSettings.copy(localControlApiEnabled = it))
                    }
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Focus Mode", "Sleep Mode", "Driving Mode", "Meeting Mode")) { routineLabel ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VanieVioletCore.copy(alpha = 0.22f))
                                .border(1.dp, VanieNeonViolet.copy(alpha = 0.40f), RoundedCornerShape(999.dp))
                                .clickable {
                                    VanieHaptics.performClick(context)
                                    onDismiss()
                                    onQuickPromptClick(routineLabel)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = routineLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }
                    }
                }

                ControlActionPill(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.SettingsSuggest,
                    label = "1. Allow restricted settings",
                    enabled = true,
                    accent = VanieMicBlueStart,
                    onClick = { onOpenSpecialPermission("app_details") }
                )
                ControlActionPill(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.SettingsSuggest,
                    label = "2. Enable screen control",
                    enabled = true,
                    accent = VanieMicBlueStart,
                    onClick = { onOpenSpecialPermission("accessibility") }
                )

                Text(
                    text = if (accessibilityControlConnected) {
                        "Screen control: Ready"
                    } else {
                        "Screen control: Not enabled"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (accessibilityControlConnected) VanieNeonViolet else VanieTextSecondary
                )
                Text(
                    text = "Screen control can read visible labels and perform taps, typing, or scrolling for your commands. Android requires you to enable Accessibility manually.",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = VanieTextMuted
                )
                Text(
                    text = "If Android says “Controlled by restricted setting”: tap step 1, open the ⋮ menu, choose “Allow restricted settings”, then return and tap step 2 to enable VANIE. Android requires you to approve this; VANIE cannot switch it on for you.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = VanieTextSecondary
                )

                ControlActionPill(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.NotificationsActive,
                    label = "Notification Access",
                    enabled = true,
                    accent = VanieNeonViolet,
                    onClick = { onOpenSpecialPermission("notification_listener") }
                )

                ControlActionPill(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.GraphicEq,
                    label = "Floating Bubble Overlay Permission",
                    enabled = true,
                    accent = Color(0xFF22D3EE),
                    onClick = { onOpenSpecialPermission("overlay") }
                )

                ControlActionPill(
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.AutoAwesome,
                    label = "Run Device & Architecture Report",
                    enabled = true,
                    accent = VaniePeriwinkleStart,
                    onClick = {
                        onDismiss()
                        onRequestSystemReport()
                    }
                )
            }
        }

        // 7. App Update Row inside Menu lines
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MatteSheetCardBg)
                .border(
                    1.dp,
                    if (updateState.updateAvailable || updateState.readyToInstall) {
                        Color(0xFF34D399).copy(alpha = 0.32f)
                    } else {
                        MatteSheetCardBorder
                    },
                    RoundedCornerShape(20.dp)
                )
                .clickable {
                    VanieHaptics.performClick(context)
                    onDismiss()
                    onOpenUpdateDialog()
                }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = "App Update",
                tint = if (updateState.updateAvailable || updateState.readyToInstall) {
                    Color(0xFF34D399)
                } else {
                    VaniePeriwinkleStart
                },
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        updateState.readyToInstall -> "Install Update"
                        updateState.updateAvailable -> "Update Available"
                        else -> "App Update"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = when {
                        updateState.remoteVersionName.isNotBlank() &&
                            (updateState.updateAvailable || updateState.readyToInstall) ->
                            "v${updateState.remoteVersionName} ready to install"
                        updateState.justUpdatedToBanner.isNotBlank() ->
                            updateState.justUpdatedToBanner
                        else ->
                            "Installed v${updateState.currentVersionName.ifBlank { "3.5.0" }}"
                    },
                    fontSize = 11.sp,
                    color = VanieTextMuted
                )
            }
            if (updateState.updateAvailable || updateState.readyToInstall) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34D399))
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = VanieTextMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        // Subtle Creator Footer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "VANIE • Created by Aayush Harinkhede • v${updateState.currentVersionName.ifBlank { "3.5.0" }}",
                fontSize = 11.sp,
                color = VanieTextMuted
            )
        }
    }
}

@Composable
private fun AiRadioOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) VanieVioletCore.copy(alpha = 0.24f)
                else Color.White.copy(alpha = 0.04f)
            )
            .border(
                1.dp,
                if (selected) VanieNeonViolet.copy(alpha = 0.72f) else VanieGlassBorder,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(
                selectedColor = VanieNeonViolet,
                unselectedColor = VanieTextMuted
            )
        )
        Spacer(modifier = Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = Color.White
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = VanieTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GlassProfileField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = glassTextFieldColors(),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    )
}

private fun maskGoogleEmail(email: String): String {
    val separator = email.indexOf('@')
    if (separator <= 0) return "••••"
    return "${email.take(1)}••••${email.substring(separator)}"
}

@Composable
private fun GoogleAccountSyncCard(
    profile: VanieUserProfile,
    syncBusy: Boolean,
    syncStatus: String?,
    customClientId: String,
    onGoogleSignIn: () -> Unit,
    onGooglePkceSignIn: (String) -> Unit,
    onGoogleSignOut: () -> Unit
) {
    val context = LocalContext.current
    var showPkceInput by remember { mutableStateOf(false) }
    var showEmail by remember(profile.email) { mutableStateOf(false) }
    var pkceClientIdDraft by remember(customClientId) { mutableStateOf(customClientId) }
    val isLinked = profile.isGoogleLinked && profile.email.isNotBlank()
    val errorStatus = syncStatus?.takeIf { status ->
        val normalized = status.lowercase(Locale.US)
        listOf(
            "failed", "error", "could not", "offline", "denied", "permission",
            "canceled", "cancelled", "invalid", "not found", "choose", "select", "enter a valid"
        )
            .any { normalized.contains(it) }
    }

    LiquidGlassContainer(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        topTint = Color(0xFF121830).copy(alpha = 0.72f),
        bottomTint = Color(0xFF0A0D1B).copy(alpha = 0.84f),
        glowTint = VaniePeriwinkleStart.copy(alpha = 0.12f),
        borderStart = Color.White.copy(alpha = 0.28f),
        borderMid = VaniePeriwinkleStart.copy(alpha = 0.22f),
        borderEnd = Color.White.copy(alpha = 0.10f),
        blurRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        if (isLinked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    VanieGoogleLogoIcon(modifier = Modifier.size(20.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF070A16).copy(alpha = 0.70f))
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showEmail) profile.email else maskGoogleEmail(profile.email),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.94f),
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                    overflow = TextOverflow.Ellipsis
                )
                IconButton(
                    onClick = { showEmail = !showEmail },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (showEmail) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showEmail) "Hide email" else "Show email",
                        tint = VanieTextMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            ControlActionPill(
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Rounded.Logout,
                label = if (syncBusy) "Please wait..." else "Logout",
                enabled = !syncBusy,
                accent = Color(0xFFF87171),
                onClick = {
                    VanieHaptics.performClick(context)
                    onGoogleSignOut()
                }
            )

            errorStatus?.let {
                Text(text = it, fontSize = 11.sp, lineHeight = 15.sp, color = Color(0xFFFCA5A5))
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    VanieGoogleLogoIcon(modifier = Modifier.size(20.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFF192242).copy(alpha = if (syncBusy) 0.55f else 0.96f),
                                Color(0xFF141830).copy(alpha = if (syncBusy) 0.55f else 0.96f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = VaniePeriwinkleStart.copy(alpha = if (syncBusy) 0.18f else 0.42f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable(enabled = !syncBusy) {
                        VanieHaptics.performClick(context)
                        onGoogleSignIn()
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                VanieGoogleLogoIcon(modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = if (syncBusy) "Connecting..." else "Sign in",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }

            errorStatus?.let {
                Text(text = it, fontSize = 11.sp, lineHeight = 15.sp, color = Color(0xFFFCA5A5))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showPkceInput = !showPkceInput }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (showPkceInput) "Hide custom OAuth Client ID" else "Use custom OAuth Client ID (Advanced)",
                    fontSize = 11.sp,
                    color = VanieTextMuted
                )
                Icon(
                    imageVector = if (showPkceInput) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = VanieTextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(visible = showPkceInput) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pkceClientIdDraft,
                        onValueChange = { pkceClientIdDraft = it },
                        label = { Text("Google OAuth Client ID") },
                        placeholder = { Text("123456-abc.apps.googleusercontent.com") },
                        singleLine = true,
                        colors = glassTextFieldColors(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    ControlActionPill(
                        modifier = Modifier.fillMaxWidth(),
                        icon = Icons.Rounded.CloudSync,
                        label = "Sign in with OAuth Client ID",
                        enabled = !syncBusy && pkceClientIdDraft.isNotBlank(),
                        accent = VaniePeriwinkleStart,
                        onClick = {
                            VanieHaptics.performClick(context)
                            onGooglePkceSignIn(pkceClientIdDraft.trim())
                        }
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun glassTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.White.copy(alpha = 0.05f),
    unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
    focusedBorderColor = VaniePeriwinkleStart,
    unfocusedBorderColor = VanieGlassBorder,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedLabelColor = VanieTextSecondary,
    unfocusedLabelColor = VanieTextMuted,
    focusedPlaceholderColor = VanieTextMuted,
    unfocusedPlaceholderColor = VanieTextMuted
)

@Composable
private fun ControlSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    LiquidGlassContainer(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        topTint = Color(0xFF151B30).copy(alpha = 0.78f),
        bottomTint = Color(0xFF080B17).copy(alpha = 0.86f),
        glowTint = VaniePeriwinkleStart.copy(alpha = 0.10f),
        borderStart = Color.White.copy(alpha = 0.24f),
        borderMid = VaniePeriwinkleStart.copy(alpha = 0.16f),
        borderEnd = Color.White.copy(alpha = 0.08f),
        blurRadius = 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VaniePeriwinkleStart,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White)
                Text(text = subtitle, fontSize = 11.sp, color = VanieTextMuted)
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = VanieMicBlueEnd
                )
            )
        }
    }
}

@Composable
fun ControlActionPill(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val interactionSource = remember { MutableInteractionSource() }
    LiquidGlassContainer(
        modifier = modifier.height(44.dp),
        shape = shape,
        topTint = Color(0xFF14192C).copy(alpha = if (enabled) 0.78f else 0.42f),
        bottomTint = accent.copy(alpha = if (enabled) 0.18f else 0.04f),
        glowTint = accent.copy(alpha = if (enabled) 0.14f else 0.02f),
        borderStart = Color.White.copy(alpha = if (enabled) 0.60f else 0.12f),
        borderMid = Color.Transparent,
        borderEnd = Color.White.copy(alpha = if (enabled) 0.22f else 0.05f),
        blurRadius = 14.dp,
        shadowElevation = if (enabled) 8.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) accent else VanieTextMuted.copy(alpha = 0.4f),
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) Color.White else VanieTextMuted.copy(alpha = 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
