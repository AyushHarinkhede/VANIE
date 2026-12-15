package com.vanie.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vanie.ai.api.ApiProvider
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.control.AutomationSettingsSnapshot
import com.vanie.ai.ui.theme.VanieAuroraRoyalBlue
import com.vanie.ai.ui.theme.VanieGlassBorder
import com.vanie.ai.ui.theme.VanieIndigoGlass
import com.vanie.ai.ui.theme.VanieLavenderBeam
import com.vanie.ai.ui.theme.VanieMicBlueEnd
import com.vanie.ai.ui.theme.VanieMicBlueStart
import com.vanie.ai.ui.theme.VanieNeonViolet
import com.vanie.ai.ui.theme.VanieObsidian
import com.vanie.ai.ui.theme.VaniePeriwinkleStart
import com.vanie.ai.ui.theme.VanieTextMuted
import com.vanie.ai.ui.theme.VanieTextPrimary
import com.vanie.ai.ui.theme.VanieTextSecondary
import com.vanie.ai.ui.theme.VanieVioletCore
import com.vanie.ai.util.VanieUserProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VanieUserProfileSheet(
    profile: VanieUserProfile,
    onDismiss: () -> Unit,
    onSaveProfile: (name: String, city: String, bio: String) -> Unit
) {
    var nameInput by remember(profile.name) {
        mutableStateOf(if (profile.name == "Friend") "" else profile.name)
    }
    var cityInput by remember(profile.city) { mutableStateOf(profile.city) }
    var bioInput by remember(profile.bio) { mutableStateOf(profile.bio) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = Color(0xFF060711),
        scrimColor = Color.Black.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, VanieGlassBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    VanieEmblemLogo(
                        modifier = Modifier.size(32.dp),
                        strokeScale = 4.0f,
                        showHalo = true
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = "User Profile",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Personalizes greeting & VANIE AI context",
                        fontSize = 12.sp,
                        color = VanieTextMuted
                    )
                }
            }

            GlassProfileField(
                label = "Your Name",
                value = nameInput,
                placeholder = "e.g. Ayush",
                onValueChange = { nameInput = it }
            )

            GlassProfileField(
                label = "City / Location",
                value = cityInput,
                placeholder = "e.g. Bhopal",
                onValueChange = { cityInput = it }
            )

            GlassProfileField(
                label = "Bio / AI Preference",
                value = bioInput,
                placeholder = "e.g. Developer, keep replies short in Hinglish",
                onValueChange = { bioInput = it },
                singleLine = false
            )

            Button(
                onClick = {
                    val cleanName = nameInput.trim().ifBlank { "Friend" }
                    onSaveProfile(cleanName, cityInput.trim(), bioInput.trim())
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = Color.White
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(VanieMicBlueStart, VanieVioletCore)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Profile", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VanieChatControlsSheet(
    profile: VanieUserProfile,
    apiSettings: ApiSettingsSnapshot,
    automationSettings: AutomationSettingsSnapshot = AutomationSettingsSnapshot(),
    apiTestStatus: String?,
    hasMessages: Boolean,
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onToggleTypingAnim: (Boolean) -> Unit,
    onClearChat: () -> Unit,
    onExportChat: () -> Unit,
    onSaveApiConfig: (ApiSettingsSnapshot) -> Unit,
    onTestApiConnection: (ApiSettingsSnapshot) -> Unit,
    onUpdateAutomation: (AutomationSettingsSnapshot) -> Unit = {},
    onOpenSpecialPermission: (String) -> Unit = {},
    onRequestSystemReport: () -> Unit = {}
) {
    var onlineAiEnabled by remember(apiSettings) { mutableStateOf(apiSettings.onlineAiEnabled) }
    var selectedProvider by remember(apiSettings) { mutableStateOf(ApiProvider.fromId(apiSettings.provider)) }
    var apiKeyInput by remember(apiSettings) { mutableStateOf("") }
    var modelInput by remember(apiSettings) { mutableStateOf(apiSettings.effectiveModel()) }
    var baseUrlInput by remember(apiSettings) { mutableStateOf(apiSettings.customBaseUrl) }
    var showKey by remember { mutableStateOf(false) }
    var showApiEditor by remember { mutableStateOf(false) }
    var showAutomationPanel by remember { mutableStateOf(false) }

    fun currentApiDraft(): ApiSettingsSnapshot {
        val resolvedKey = if (apiKeyInput.isNotBlank()) apiKeyInput.trim() else apiSettings.apiKey
        return apiSettings.copy(
            onlineAiEnabled = onlineAiEnabled,
            provider = selectedProvider.id,
            apiKey = resolvedKey,
            model = modelInput.trim().ifBlank { selectedProvider.defaultModel },
            customBaseUrl = baseUrlInput.trim()
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = Color(0xFF060711),
        scrimColor = Color.Black.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Chat & Profile Controls",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            // User Profile Quick Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, VanieGlassBorder, RoundedCornerShape(20.dp))
                    .clickable {
                        onDismiss()
                        onOpenProfile()
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(VanieAuroraRoyalBlue.copy(alpha = 0.25f))
                        .border(1.dp, VanieGlassBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    VanieEmblemLogo(modifier = Modifier.size(25.dp), strokeScale = 4.2f, showHalo = false)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile.name.ifBlank { "Friend" },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    val sub = listOfNotNull(
                        profile.city.takeIf { it.isNotBlank() },
                        profile.bio.takeIf { it.isNotBlank() }
                    ).joinToString(" • ").ifBlank { "Tap to add your info & preferences" }
                    Text(
                        text = sub,
                        fontSize = 12.sp,
                        color = VanieTextMuted,
                        maxLines = 1
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit Profile",
                    tint = VanieTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Voice & Chat Behavior Toggles
            ControlSwitchRow(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = "Voice Replies (Speak Out Loud)",
                subtitle = "Automatically read VANIE replies using TTS",
                checked = profile.ttsEnabled,
                onCheckedChange = onToggleTts
            )

            ControlSwitchRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Smooth Typing Animation",
                subtitle = "Reveal new VANIE responses smoothly",
                checked = profile.typingAnimationEnabled,
                onCheckedChange = onToggleTypingAnim
            )

            // Quick Chat Actions (Export & Clear)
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
                        onExportChat()
                        onDismiss()
                    }
                )
                ControlActionPill(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.DeleteSweep,
                    label = "Clear History",
                    enabled = hasMessages,
                    accent = Color(0xFFF87171),
                    onClick = {
                        onClearChat()
                        onDismiss()
                    }
                )
            }

            // AI Engine & API Settings Collapsible Glass Card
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
                        .clickable { showApiEditor = !showApiEditor },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = VanieLavenderBeam,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "AI Brain & API Setup",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                            Text(
                                text = if (apiSettings.apiKey.isNotBlank()) {
                                    "${selectedProvider.displayName} (${apiSettings.maskedKey()})"
                                } else {
                                    "Offline NPU + Free Web Search"
                                },
                                fontSize = 11.sp,
                                color = VanieTextMuted
                            )
                        }
                    }
                    Text(
                        text = if (showApiEditor) "Hide" else "Configure",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = VanieLavenderBeam
                    )
                }

                if (showApiEditor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Enable Online Cloud AI", fontSize = 13.sp, color = VanieTextPrimary)
                        Switch(
                            checked = onlineAiEnabled,
                            onCheckedChange = { onlineAiEnabled = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = VanieVioletCore)
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ApiProvider.entries) { provider ->
                            val selected = provider == selectedProvider
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (selected) VanieVioletCore.copy(alpha = 0.35f)
                                        else Color.White.copy(alpha = 0.06f)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) VanieNeonViolet else VanieGlassBorder,
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable {
                                        selectedProvider = provider
                                        modelInput = provider.defaultModel
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = provider.displayName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (selected) Color.White else VanieTextMuted
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text("API Key") },
                        placeholder = {
                            Text(
                                if (apiSettings.apiKey.isNotBlank()) "Saved (${apiSettings.maskedKey()})"
                                else "Paste API key..."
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
                            label = { Text("Base URL") },
                            placeholder = { Text("https://your-endpoint/v1") },
                            singleLine = true,
                            colors = glassTextFieldColors(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (!apiTestStatus.isNullOrBlank()) {
                        Text(
                            text = apiTestStatus,
                            fontSize = 12.sp,
                            color = VanieTextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ControlActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Check,
                            label = "Save API",
                            enabled = true,
                            accent = VanieMicBlueStart,
                            onClick = { onSaveApiConfig(currentApiDraft()) }
                        )
                        ControlActionPill(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.AutoAwesome,
                            label = "Test API",
                            enabled = true,
                            accent = VanieNeonViolet,
                            onClick = { onTestApiConnection(currentApiDraft()) }
                        )
                    }
                }
            }

            // Autonomous Device Integration & System Control API Card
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
                                text = "Device Automation & System API",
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
                                text = if (activeCount == 0) "Hands-free calls, auto-reply & local API"
                                else "$activeCount automation module(s) active",
                                fontSize = 11.sp,
                                color = VanieTextMuted
                            )
                        }
                    }
                    Text(
                        text = if (showAutomationPanel) "Hide" else "Manage",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = VaniePeriwinkleStart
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
                        subtitle = "Reply via WhatsApp/Telegram/SMS notification RemoteInput",
                        checked = automationSettings.autoReplyMessages,
                        onCheckedChange = {
                            onUpdateAutomation(automationSettings.copy(autoReplyMessages = it))
                        }
                    )

                    ControlSwitchRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = "Read Incoming Messages Aloud",
                        subtitle = "Speak new message notifications automatically via TTS",
                        checked = automationSettings.autoReadMessages,
                        onCheckedChange = {
                            onUpdateAutomation(automationSettings.copy(autoReadMessages = it))
                        }
                    )

                    ControlSwitchRow(
                        icon = Icons.Rounded.SettingsSuggest,
                        title = "Local System Control HTTP API",
                        subtitle = if (automationSettings.localControlApiEnabled) {
                            "http://127.0.0.1:${automationSettings.localControlPort} (Token: ${automationSettings.localApiToken.take(6)}...)"
                        } else {
                            "Enable localhost JSON control API across any ABI"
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

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun GlassProfileField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        colors = glassTextFieldColors(),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    )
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
private fun ControlActionPill(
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
            .background(accent.copy(alpha = if (enabled) 0.16f else 0.06f))
            .border(1.dp, accent.copy(alpha = if (enabled) 0.45f else 0.15f), RoundedCornerShape(16.dp))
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
            color = if (enabled) Color.White else VanieTextMuted.copy(alpha = 0.4f)
        )
    }
}
