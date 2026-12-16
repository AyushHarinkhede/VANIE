package com.vanie.ai.ui.components

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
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
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.cloud.VanieGoogleAuthManager
import com.vanie.ai.control.AutomationSettingsSnapshot
import java.text.SimpleDateFormat
import java.util.Date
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
import kotlin.math.roundToInt

private val quickChatPromptChips = listOf(
    "Read notifications",
    "System report",
    "Today's weather",
    "Set 5 min timer",
    "Who created you?"
)

/**
 * Animated bottom pop-up Liquid Glass hover card overlay with scrim blur/dim,
 * bottom-up spring entrance & exit, drag-to-dismiss handle, and back-press support.
 */
@Composable
fun LiquidGlassHoverSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    var dragOffsetPx by remember(visible) { mutableFloatStateOf(0f) }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(190))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF010207).copy(alpha = 0.74f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(
                initialOffsetY = { (it * 0.72f).toInt().coerceAtLeast(220) },
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 360f)
            ) + fadeIn(tween(220)) + scaleIn(
                initialScale = 0.94f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
            ),
            exit = slideOutVertically(
                targetOffsetY = { (it * 0.82f).toInt().coerceAtLeast(240) },
                animationSpec = tween(200, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(180)) + scaleOut(
                targetScale = 0.95f,
                transformOrigin = TransformOrigin(0.5f, 1f),
                animationSpec = tween(180)
            )
        ) {
            LiquidGlassContainer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp)
                    .offset { IntOffset(0, dragOffsetPx.roundToInt().coerceAtLeast(0)) }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(30.dp),
                topTint = Color(0xFF0E142C).copy(alpha = 0.86f),
                bottomTint = Color(0xFF04050B).copy(alpha = 0.95f),
                glowTint = VanieNeonViolet.copy(alpha = 0.18f),
                borderStart = Color.White.copy(alpha = 0.36f),
                blurRadius = 20.dp,
                borderEnd = Color.White.copy(alpha = 0.14f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 640.dp)
                        .padding(bottom = 14.dp)
                ) {
                    // Liquid Glass Drag Handle
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = {
                                        if (dragOffsetPx > 140f) {
                                            onDismiss()
                                        }
                                        dragOffsetPx = 0f
                                    },
                                    onDragCancel = { dragOffsetPx = 0f }
                                ) { _, dragAmount ->
                                    if (dragOffsetPx + dragAmount >= 0f) {
                                        dragOffsetPx += dragAmount
                                    }
                                }
                            }
                            .padding(top = 10.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.34f))
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content
                    )
                }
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
                shape = RoundedCornerShape(28.dp),
                topTint = Color(0xFF0E142C).copy(alpha = 0.88f),
                bottomTint = Color(0xFF04050B).copy(alpha = 0.96f),
                glowTint = accent.copy(alpha = 0.20f),
                blurRadius = 20.dp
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
 * Animated Liquid Glass modal for checking & installing VANIE updates straight from GitHub main.
 */
@Composable
fun LiquidGlassUpdateDialog(
    visible: Boolean,
    updateState: VanieAppUpdater.UpdateUiState,
    onCheckUpdate: () -> Unit,
    onDownloadAndInstall: (forceDownload: Boolean) -> Unit,
    onInstallReadyApk: () -> Unit,
    onCancelUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    val isBusy = updateState.status in setOf("checking", "downloading", "verifying")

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
                shape = RoundedCornerShape(28.dp),
                topTint = Color(0xFF0E142C).copy(alpha = 0.88f),
                bottomTint = Color(0xFF04050B).copy(alpha = 0.96f),
                glowTint = VaniePeriwinkleStart.copy(alpha = 0.20f),
                blurRadius = 20.dp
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
                                    text = "Installed: v${updateState.currentVersionName.ifBlank { "3.2.0" }} (Build ${updateState.currentVersionCode.coerceAtLeast(1)})",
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
                                text = updateState.message.ifBlank { "Ready to check GitHub for latest VANIE build." },
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = Color.White.copy(alpha = 0.90f)
                            )

                            if (updateState.remoteVersionName.isNotBlank()) {
                                val sizeLabel = if (updateState.totalBytes > 0L) {
                                    " • %.1f MB".format(updateState.totalBytes / (1024f * 1024f))
                                } else ""
                                Text(
                                    text = "Latest Git Build: v${updateState.remoteVersionName}$sizeLabel",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = VaniePeriwinkleStart
                                )
                            }

                            if (updateState.status == "downloading" || updateState.status == "verifying") {
                                LinearProgressIndicator(
                                    progress = { updateState.progress.coerceIn(0, 100) / 100f },
                                    color = VanieNeonViolet,
                                    trackColor = Color.White.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                            }
                        }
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
                                    label = "Cancel",
                                    enabled = true,
                                    accent = Color(0xFFF87171),
                                    onClick = onCancelUpdate
                                )
                            }
                            updateState.readyToInstall -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.SystemUpdate,
                                    label = "Install & Replace",
                                    enabled = true,
                                    accent = Color(0xFF34D399),
                                    onClick = onInstallReadyApk
                                )
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.Download,
                                    label = "Re-fetch Git",
                                    enabled = true,
                                    accent = VaniePeriwinkleStart,
                                    onClick = { onDownloadAndInstall(true) }
                                )
                            }
                            updateState.status == "available" -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.Download,
                                    label = "Download & Update",
                                    enabled = true,
                                    accent = Color(0xFF34D399),
                                    onClick = { onDownloadAndInstall(false) }
                                )
                            }
                            else -> {
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.SystemUpdate,
                                    label = "Check Git",
                                    enabled = true,
                                    accent = VaniePeriwinkleStart,
                                    onClick = onCheckUpdate
                                )
                                ControlActionPill(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Rounded.Download,
                                    label = "Replace Latest",
                                    enabled = true,
                                    accent = VanieNeonViolet,
                                    onClick = { onDownloadAndInstall(true) }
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
    onGoogleSyncNow: () -> Unit = {},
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

    LiquidGlassHoverSheet(
        visible = visible,
        onDismiss = onDismiss
    ) {
        // Profile Header & Photo Selector (no circle border when using default VANIE logo!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, VanieGlassBorder, RoundedCornerShape(22.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.clickable { imagePickerLauncher.launch("image/*") },
                contentAlignment = Alignment.Center
            ) {
                VanieAvatarGraphic(
                    avatarPath = avatarPathInput,
                    avatarSize = 62.dp,
                    independentLogoSize = 62.dp,
                    pulseGlow = true
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column {
                    Text(
                        text = "Your Profile",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Upload a photo or sync directly from Google",
                        fontSize = 11.sp,
                        color = VanieTextMuted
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

        // Google Login & Cloud Sync Card
        GoogleAccountSyncCard(
            profile = profile,
            syncBusy = googleSyncBusy,
            syncStatus = googleSyncStatus,
            customClientId = customGoogleClientId,
            onGoogleSignIn = onGoogleSignIn,
            onGooglePkceSignIn = onGooglePkceSignIn,
            onGoogleSyncNow = onGoogleSyncNow,
            onGoogleSignOut = onGoogleSignOut
        )

        GlassProfileField(
            label = "Your Name",
            value = nameInput,
            placeholder = "e.g. Aayush",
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
 * Voice Replies -> Simple Choose AI Radio selector (on tap) -> Chat Add-ons -> Device Controls.
 */
@Composable
fun VanieChatControlsSheet(
    visible: Boolean,
    profile: VanieUserProfile,
    apiSettings: ApiSettingsSnapshot,
    automationSettings: AutomationSettingsSnapshot = AutomationSettingsSnapshot(),
    updateState: VanieAppUpdater.UpdateUiState = VanieAppUpdater.UpdateUiState(),
    googleSyncBusy: Boolean = false,
    googleSyncStatus: String? = null,
    customGoogleClientId: String = "",
    apiTestStatus: String?,
    hasMessages: Boolean,
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenUpdateDialog: () -> Unit,
    onGoogleSignIn: () -> Unit = {},
    onGooglePkceSignIn: (String) -> Unit = {},
    onGoogleSyncNow: () -> Unit = {},
    onGoogleSignOut: () -> Unit = {},
    onToggleTts: (Boolean) -> Unit,
    onChangeSpeechRate: (Float) -> Unit = {},
    onToggleTypingAnim: (Boolean) -> Unit,
    onToggleConciseMode: (Boolean) -> Unit = {},
    onToggleAutoListen: (Boolean) -> Unit = {},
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
    var showKey by remember { mutableStateOf(false) }
    var showAiChooser by remember(visible) { mutableStateOf(false) }
    var showAutomationPanel by remember { mutableStateOf(false) }

    fun currentAiDraft(
        nextOnline: Boolean = onlineAiEnabled,
        nextProvider: ApiProvider = selectedProvider,
        nextModel: String = modelInput
    ): ApiSettingsSnapshot {
        val resolvedKey = if (keyInput.isNotBlank()) keyInput.trim() else apiSettings.apiKey
        return apiSettings.copy(
            onlineAiEnabled = nextOnline,
            provider = nextProvider.id,
            apiKey = resolvedKey,
            model = nextModel.trim().ifBlank { nextProvider.defaultModel },
            customBaseUrl = baseUrlInput.trim()
        )
    }

    val activeAiLabel = if (!onlineAiEnabled) {
        "VANIE Offline Brain"
    } else {
        selectedProvider.displayName
    }

    LiquidGlassHoverSheet(
        visible = visible,
        onDismiss = onDismiss
    ) {
        // Upper Menu Bar with direct GitHub Update button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Menu",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                VaniePeriwinkleStart.copy(alpha = 0.28f),
                                VanieVioletCore.copy(alpha = 0.34f)
                            )
                        )
                    )
                    .border(1.dp, VaniePeriwinkleStart.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .clickable {
                        VanieHaptics.performClick(context)
                        onDismiss()
                        onOpenUpdateDialog()
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.SystemUpdate,
                    contentDescription = "Update App",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (updateState.readyToInstall) "Install Update"
                    else if (updateState.updateAvailable) "Update Ready"
                    else "Update",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                if (updateState.updateAvailable || updateState.readyToInstall) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF34D399))
                    )
                }
            }
        }

        // 1. User Profile Info Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .border(1.dp, VanieGlassBorder, RoundedCornerShape(22.dp))
                .clickable {
                    VanieHaptics.performClick(context)
                    onDismiss()
                    onOpenProfile()
                }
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

        // Google Login & Cloud Backup Card right inside Menu
        GoogleAccountSyncCard(
            profile = profile,
            syncBusy = googleSyncBusy,
            syncStatus = googleSyncStatus,
            customClientId = customGoogleClientId,
            onGoogleSignIn = onGoogleSignIn,
            onGooglePkceSignIn = onGooglePkceSignIn,
            onGoogleSyncNow = onGoogleSyncNow,
            onGoogleSignOut = onGoogleSignOut
        )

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
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, VanieGlassBorder, RoundedCornerShape(20.dp))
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

        // 4. Simple Choose AI Button -> Tap opens Radio Select List (zero raw API jargon!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, VanieGlassBorder, RoundedCornerShape(20.dp))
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
                            text = "Choose AI",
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
                    contentDescription = "Choose AI",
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

        // 5. Useful Chat Add-ons
        ControlSwitchRow(
            icon = Icons.Rounded.AutoAwesome,
            title = "Answer Reveal Animation",
            subtitle = "Animate VANIE replies word-by-word",
            checked = profile.typingAnimationEnabled,
            onCheckedChange = onToggleTypingAnim
        )

        ControlSwitchRow(
            icon = Icons.Rounded.GraphicEq,
            title = "Hands-Free Auto Listen",
            subtitle = "Automatically open mic after spoken reply",
            checked = profile.autoListenAfterReply,
            onCheckedChange = onToggleAutoListen
        )

        ControlSwitchRow(
            icon = Icons.Rounded.Edit,
            title = "Short & Crisp Answers",
            subtitle = "Keep chat answers compact by default",
            checked = profile.conciseMode,
            onCheckedChange = onToggleConciseMode
        )

        // Quick Chat Starters inside Menu
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, VanieGlassBorder, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Quick Chat Actions",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickChatPromptChips) { promptText ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, VanieGlassBorder, RoundedCornerShape(999.dp))
                            .clickable {
                                VanieHaptics.performClick(context)
                                onDismiss()
                                onQuickPromptClick(promptText)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = promptText,
                            fontSize = 12.sp,
                            color = VanieSoftLavender
                        )
                    }
                }
            }
        }

        // 6. Smart Device Control & Automation
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, VanieGlassBorder, RoundedCornerShape(20.dp))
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
                            automationSettings.autoAnswerCalls,
                            automationSettings.autoReplyMissedCalls,
                            automationSettings.autoReplyMessages,
                            automationSettings.autoReadMessages,
                            automationSettings.localControlApiEnabled
                        ).count { it }
                        Text(
                            text = if (activeCount == 0) "Calls, message auto-reply & offline control"
                            else "$activeCount automation module(s) active",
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
                    subtitle = "Speak new message notifications automatically",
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ControlActionPill(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.SettingsSuggest,
                        label = "Accessibility",
                        enabled = true,
                        accent = VanieMicBlueStart,
                        onClick = { onOpenSpecialPermission("accessibility") }
                    )
                    ControlActionPill(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.NotificationsActive,
                        label = "Notifications",
                        enabled = true,
                        accent = VanieNeonViolet,
                        onClick = { onOpenSpecialPermission("notification_listener") }
                    )
                }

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

        // Subtle Creator Footer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "VANIE • Created by Aayush Harinkhede • v${updateState.currentVersionName.ifBlank { "3.2.0" }}",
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

@Composable
private fun GoogleAccountSyncCard(
    profile: VanieUserProfile,
    syncBusy: Boolean,
    syncStatus: String?,
    customClientId: String,
    onGoogleSignIn: () -> Unit,
    onGooglePkceSignIn: (String) -> Unit,
    onGoogleSyncNow: () -> Unit,
    onGoogleSignOut: () -> Unit
) {
    val context = LocalContext.current
    var showOAuthSetup by remember { mutableStateOf(false) }
    var clientIdDraft by remember(customClientId) { mutableStateOf(customClientId) }
    val appSha1 = remember { VanieGoogleAuthManager.readSigningSha1(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF16244A).copy(alpha = 0.56f),
                        Color.White.copy(alpha = 0.05f)
                    )
                )
            )
            .border(1.dp, VanieGlassBorder, RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (profile.isGoogleLinked && profile.email.isNotBlank()) {
            val lastSyncText = if (profile.lastCloudSyncMs > 0L) {
                SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(profile.lastCloudSyncMs))
            } else {
                "Ready"
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.email,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Cloud Sync: $lastSyncText",
                        fontSize = 11.sp,
                        color = VanieTextMuted
                    )
                }
            }

            if (!syncStatus.isNullOrBlank()) {
                Text(
                    text = syncStatus,
                    fontSize = 11.sp,
                    color = VanieTextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ControlActionPill(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.CloudSync,
                    label = if (syncBusy) "Syncing..." else "Sync Cloud",
                    enabled = !syncBusy,
                    accent = VaniePeriwinkleStart,
                    onClick = {
                        VanieHaptics.performClick(context)
                        onGoogleSyncNow()
                    }
                )
                ControlActionPill(
                    modifier = Modifier.weight(0.85f),
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    label = "Sign Out",
                    enabled = !syncBusy,
                    accent = Color(0xFFF87171),
                    onClick = {
                        VanieHaptics.performClick(context)
                        onGoogleSignOut()
                    }
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = Color(0xFF60A5FA),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Google Account & Cloud Chat",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        text = "Sync name, age, location, photo & cloud chat backup",
                        fontSize = 11.sp,
                        color = VanieTextMuted
                    )
                }
            }

            if (!syncStatus.isNullOrBlank()) {
                Text(
                    text = syncStatus,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = VanieTextSecondary
                )
            }

            ControlActionPill(
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.AccountCircle,
                label = if (syncBusy) "Connecting Google..." else "Continue with Google",
                enabled = !syncBusy,
                accent = Color(0xFF60A5FA),
                onClick = {
                    VanieHaptics.performClick(context)
                    onGoogleSignIn()
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showOAuthSetup = !showOAuthSetup },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "OAuth Client Setup (Optional)",
                    fontSize = 11.sp,
                    color = VanieTextMuted
                )
                Icon(
                    imageVector = if (showOAuthSetup) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle OAuth Setup",
                    tint = VanieTextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }

            AnimatedVisibility(visible = showOAuthSetup) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Package: ${context.packageName}\nSHA-1: $appSha1",
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        color = VanieTextSecondary
                    )
                    OutlinedTextField(
                        value = clientIdDraft,
                        onValueChange = { clientIdDraft = it },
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
                        label = "Browser Sign-In (PKCE)",
                        enabled = !syncBusy && clientIdDraft.isNotBlank(),
                        accent = VanieNeonViolet,
                        onClick = { onGooglePkceSignIn(clientIdDraft.trim()) }
                    )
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, VanieGlassBorder, RoundedCornerShape(18.dp))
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

@Composable
fun ControlActionPill(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = if (enabled) 0.24f else 0.07f),
                        accent.copy(alpha = if (enabled) 0.12f else 0.04f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (enabled) 0.34f else 0.10f),
                        accent.copy(alpha = if (enabled) 0.50f else 0.15f)
                    )
                ),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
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
