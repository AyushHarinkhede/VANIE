package com.vanie.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.ui.components.VanieChatControlsSheet
import com.vanie.ai.ui.components.VanieEmblemLogo
import com.vanie.ai.ui.components.VanieNeuralGridBackground
import com.vanie.ai.ui.components.VanieSendIcon
import com.vanie.ai.ui.components.VanieUserProfileSheet
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.ui.theme.VanieBorderSubtle
import com.vanie.ai.ui.theme.VanieBorderUser
import com.vanie.ai.ui.theme.VanieElectricPurple
import com.vanie.ai.ui.theme.VanieGlassBorder
import com.vanie.ai.ui.theme.VanieIndigoGlass
import com.vanie.ai.ui.theme.VanieInputSurface
import com.vanie.ai.ui.theme.VanieMicBlueEnd
import com.vanie.ai.ui.theme.VanieMicBlueStart
import com.vanie.ai.ui.theme.VanieNeonViolet
import com.vanie.ai.ui.theme.VanieObsidian
import com.vanie.ai.ui.theme.VaniePeriwinkleMid
import com.vanie.ai.ui.theme.VaniePeriwinkleSoft
import com.vanie.ai.ui.theme.VaniePeriwinkleStart
import com.vanie.ai.ui.theme.VanieSoftLavender
import com.vanie.ai.ui.theme.VanieTextMuted
import com.vanie.ai.ui.theme.VanieTextPrimary
import com.vanie.ai.ui.theme.VanieTextSecondary
import com.vanie.ai.ui.theme.VanieVioletCore
import com.vanie.ai.ui.theme.VanieVoidBlack
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieHaptics
import com.vanie.ai.util.VanieUserProfile
import java.util.UUID
import kotlinx.coroutines.delay

@Immutable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String, // "user" or "vanie"
    val text: String,
    val timestamp: String = "Now",
    val animateTyping: Boolean = false
)

private data class StarterPrompt(
    val icon: ImageVector,
    val title: String
)

private val defaultStarterPrompts = listOf(
    StarterPrompt(Icons.Rounded.AutoAwesome, "Unique and creative project ideas for today"),
    StarterPrompt(Icons.Rounded.FlashlightOn, "Turn on flashlight & check battery status"),
    StarterPrompt(Icons.Rounded.Psychology, "Explain quantum computing in simple words")
)

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    isThinking: Boolean,
    isVoiceListening: Boolean = false,
    voicePartialText: String = "",
    userProfile: VanieUserProfile = VanieUserProfile(),
    apiSettings: ApiSettingsSnapshot = ApiSettingsSnapshot(),
    apiTestStatus: String? = null,
    onSendMessage: (String) -> Unit,
    onMicClick: () -> Unit = {},
    onClearChat: () -> Unit = {},
    onExportChat: () -> Unit = {},
    onSaveProfile: (name: String, city: String, bio: String) -> Unit = { _, _, _ -> },
    onToggleTts: (Boolean) -> Unit = {},
    onToggleTypingAnim: (Boolean) -> Unit = {},
    onSaveApiConfig: (ApiSettingsSnapshot) -> Unit = {},
    onTestApiConnection: (ApiSettingsSnapshot) -> Unit = {}
) {
    var textState by remember { mutableStateOf("") }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showControlsSheet by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val animatedMessageIds = remember { mutableStateMapOf<String, Boolean>() }

    val hasChatContent = messages.isNotEmpty() || isThinking
    val greetingLine = remember(messages.size) { VanieChatStorage.timeGreeting() }
    val displayName = userProfile.name.trim().ifBlank { "Friend" }

    LaunchedEffect(messages.size, isThinking) {
        val total = messages.size + (if (isThinking) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(index = total - 1)
        }
    }

    fun copyToClipboard(text: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        VanieHaptics.performClick(context)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("VANIE Message", text))
        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    fun submitText() {
        val trimmed = textState.trim()
        if (trimmed.isNotEmpty()) {
            VanieHaptics.performSuccess(context)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onSendMessage(trimmed)
            textState = ""
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VanieVoidBlack)
    ) {
        // Smooth luminous indigo-blue-violet gradient + subtle grid & glowing nodes in background
        VanieNeuralGridBackground(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Top Bar: Circular Logo Profile (Tap -> Edit User Info) + Side Chat Control Icons
            VanieTopControlBar(
                userName = displayName,
                greeting = greetingLine,
                showInlineGreeting = hasChatContent,
                hasMessages = messages.isNotEmpty(),
                onProfileClick = {
                    VanieHaptics.performClick(context)
                    showProfileSheet = true
                },
                onClearChat = {
                    VanieHaptics.performClick(context)
                    onClearChat()
                },
                onExportChat = {
                    VanieHaptics.performClick(context)
                    onExportChat()
                },
                onOpenControls = {
                    VanieHaptics.performClick(context)
                    showControlsSheet = true
                }
            )

            if (!hasChatContent) {
                // Empty Home State matching the new reference image layout
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp)
                ) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                VanieHaptics.performClick(context)
                                showProfileSheet = true
                            }
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                    ) {
                        Text(
                            text = greetingLine,
                            fontSize = 31.sp,
                            fontWeight = FontWeight.Light,
                            lineHeight = 38.sp,
                            letterSpacing = (-0.5).sp,
                            color = Color.White.copy(alpha = 0.94f)
                        )
                        Text(
                            text = displayName,
                            fontSize = 31.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 38.sp,
                            letterSpacing = (-0.5).sp,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (userProfile.name == "Friend") "Tap profile to add your name & info" else "VANIE AI • Tap profile to edit",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.62f)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Glassmorphic Starter Cards Row (matching reference image bottom cards)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 14.dp)
                    ) {
                        items(defaultStarterPrompts) { item ->
                            GlassStarterCard(
                                icon = item.icon,
                                text = item.title,
                                onClick = {
                                    VanieHaptics.performClick(context)
                                    onSendMessage(item.title)
                                }
                            )
                        }
                    }
                }
            } else {
                // Pure Full-Screen Glassmorphic Chat Stream (ONLY User sent + VANIE AI received capsules)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(
                        items = messages,
                        key = { it.id }
                    ) { msg ->
                        val isUser = msg.sender == "user"
                        AnimatedVisibility(
                            visible = true,
                            enter = fadeIn(tween(220)) + slideInVertically(
                                initialOffsetY = { it / 4 },
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                            )
                        ) {
                            if (isUser) {
                                UserCapsuleBubble(
                                    message = msg,
                                    userBadge = displayName.take(3).uppercase().ifBlank { "YOU" },
                                    onLongPress = { copyToClipboard(msg.text) }
                                )
                            } else {
                                VanieCapsuleBubble(
                                    message = msg,
                                    hasAnimated = !msg.animateTyping ||
                                        !userProfile.typingAnimationEnabled ||
                                        animatedMessageIds.containsKey(msg.id),
                                    onAnimationComplete = { animatedMessageIds[msg.id] = true },
                                    onLongPress = { copyToClipboard(msg.text) }
                                )
                            }
                        }
                    }

                    if (isThinking) {
                        item(key = "vanie_thinking_capsule") {
                            ThinkingCapsuleIndicator()
                        }
                    }
                }
            }

            // Bottom Floating Glass Input Bar + Mic + Conditional Image-3 Send Button
            VanieBottomInputBar(
                value = textState,
                isVoiceListening = isVoiceListening,
                voicePartialText = voicePartialText,
                onValueChange = { next ->
                    if (next.length > textState.length) {
                        VanieHaptics.performModePulse(context)
                    }
                    textState = next
                },
                onMicClick = {
                    VanieHaptics.performClick(context)
                    onMicClick()
                },
                onSend = { submitText() }
            )
        }
    }

    if (showProfileSheet) {
        VanieUserProfileSheet(
            profile = userProfile,
            onDismiss = { showProfileSheet = false },
            onSaveProfile = onSaveProfile
        )
    }

    if (showControlsSheet) {
        VanieChatControlsSheet(
            profile = userProfile,
            apiSettings = apiSettings,
            apiTestStatus = apiTestStatus,
            hasMessages = messages.isNotEmpty(),
            onDismiss = { showControlsSheet = false },
            onOpenProfile = { showProfileSheet = true },
            onToggleTts = onToggleTts,
            onToggleTypingAnim = onToggleTypingAnim,
            onClearChat = onClearChat,
            onExportChat = onExportChat,
            onSaveApiConfig = onSaveApiConfig,
            onTestApiConnection = onTestApiConnection
        )
    }
}

@Composable
private fun VanieTopControlBar(
    userName: String,
    greeting: String,
    showInlineGreeting: Boolean,
    hasMessages: Boolean,
    onProfileClick: () -> Unit,
    onClearChat: () -> Unit,
    onExportChat: () -> Unit,
    onOpenControls: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: VANIE Logo inside User Profile Circle + Name (Tap to edit profile)
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onProfileClick)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A0D1E).copy(alpha = 0.56f))
                    .border(1.dp, Color.White.copy(alpha = 0.34f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                VanieEmblemLogo(
                    modifier = Modifier.size(28.dp),
                    strokeScale = 4.0f,
                    showHalo = true
                )
            }

            if (showInlineGreeting) {
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = greeting.trimEnd(','),
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                    Text(
                        text = userName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Right: Glassmorphic Chat Control Cluster (Clear History, Export Chat, More/Profile Controls)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.11f))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClearChat,
                enabled = hasMessages,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear Chat History",
                    tint = if (hasMessages) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(
                onClick = onExportChat,
                enabled = hasMessages,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Export Chat",
                    tint = if (hasMessages) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp)
                )
            }

            IconButton(
                onClick = onOpenControls,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Chat & Profile Controls",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun GlassStarterCard(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .width(166.dp)
            .height(126.dp)
            .clip(cardShape)
            .background(Color(0xFF0A0D1E).copy(alpha = 0.66f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), cardShape)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f))
                .border(0.8.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = VaniePeriwinkleSoft,
                modifier = Modifier.size(16.dp)
            )
        }

        Text(
            text = text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal,
            color = Color.White.copy(alpha = 0.90f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * VANIE AI Message Capsule (Image 2 Glassmorphic Capsule):
 * Translucent dark glass capsule with redesigned VANIE Logo on left,
 * glowing vertical white-violet laser divider, and volumetric purple aura cone on right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VanieCapsuleBubble(
    message: ChatMessage,
    hasAnimated: Boolean,
    onAnimationComplete: () -> Unit,
    onLongPress: () -> Unit
) {
    var displayedText by remember(message.id) {
        mutableStateOf(if (hasAnimated) message.text else "")
    }
    var isTypingFinished by remember(message.id) {
        mutableStateOf(hasAnimated)
    }

    LaunchedEffect(message.id, message.text, hasAnimated) {
        if (!hasAnimated) {
            val fullText = message.text
            val step = if (fullText.length > 140) 3 else 1
            var idx = step
            while (idx <= fullText.length) {
                displayedText = fullText.substring(0, idx)
                delay(10)
                idx += step
            }
            displayedText = fullText
            isTypingFinished = true
            onAnimationComplete()
        } else {
            displayedText = message.text
            isTypingFinished = true
        }
    }

    val capsuleShape = RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 160.dp, max = 332.dp)
                .height(IntrinsicSize.Min)
                .clip(capsuleShape)
                .background(VanieObsidian.copy(alpha = 0.72f))
                .drawWithCache {
                    val beamX = 52.dp.toPx()
                    val centerY = size.height / 2f
                    val glowSpan = 22.dp.toPx()
                    val coneRadius = (size.width - beamX).coerceAtLeast(120.dp.toPx()) * 0.95f

                    onDrawBehind {
                        // Top glass sheen
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                endY = size.height * 0.45f
                            )
                        )

                        // Volumetric purple light cone radiating rightward from the laser slit
                        withTransform({
                            scale(
                                scaleX = 1.45f,
                                scaleY = 1.0f,
                                pivot = Offset(beamX, centerY)
                            )
                        }) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        VanieNeonViolet.copy(alpha = 0.40f),
                                        VanieVioletCore.copy(alpha = 0.20f),
                                        VanieElectricPurple.copy(alpha = 0.06f),
                                        Color.Transparent
                                    ),
                                    center = Offset(beamX, centerY),
                                    radius = coneRadius
                                ),
                                radius = coneRadius,
                                center = Offset(beamX, centerY)
                            )
                        }

                        // Soft wide vertical aura around laser slit
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    VanieNeonViolet.copy(alpha = 0.34f),
                                    Color.White.copy(alpha = 0.30f),
                                    VanieNeonViolet.copy(alpha = 0.40f),
                                    Color.Transparent
                                ),
                                startX = beamX - glowSpan * 0.45f,
                                endX = beamX + glowSpan * 1.15f
                            )
                        )

                        // Crisp glowing vertical white-lavender laser beam
                        val slitMargin = 7.dp.toPx()
                        if (size.height > slitMargin * 2f) {
                            drawLine(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        VanieSoftLavender.copy(alpha = 0.90f),
                                        Color.White,
                                        VanieSoftLavender.copy(alpha = 0.90f),
                                        Color.Transparent
                                    ),
                                    startY = slitMargin,
                                    endY = size.height - slitMargin
                                ),
                                start = Offset(beamX, slitMargin),
                                end = Offset(beamX, size.height - slitMargin),
                                strokeWidth = 1.8.dp.toPx()
                            )
                        }

                        // Subtle micro-sparkles near the laser beam
                        val sparkles = listOf(
                            Offset(beamX + 9.dp.toPx(), centerY - 12.dp.toPx()),
                            Offset(beamX + 16.dp.toPx(), centerY + 9.dp.toPx()),
                            Offset(beamX + 5.dp.toPx(), centerY + 15.dp.toPx()),
                            Offset(beamX - 6.dp.toPx(), centerY - 8.dp.toPx())
                        )
                        for ((i, pt) in sparkles.withIndex()) {
                            if (pt.y > 6.dp.toPx() && pt.y < size.height - 6.dp.toPx()) {
                                drawCircle(
                                    color = VanieSoftLavender.copy(alpha = if (i % 2 == 0) 0.55f else 0.35f),
                                    radius = if (i == 0) 1.2.dp.toPx() else 0.9.dp.toPx(),
                                    center = pt
                                )
                            }
                        }
                    }
                }
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            VanieGlassBorder,
                            VanieNeonViolet.copy(alpha = 0.56f),
                            VanieBorderSubtle.copy(alpha = 0.45f)
                        )
                    ),
                    shape = capsuleShape
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = onLongPress
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                VanieEmblemLogo(
                    modifier = Modifier.size(26.dp),
                    strokeScale = 4.3f,
                    showHalo = true
                )
            }

            Spacer(modifier = Modifier.width(3.dp))

            Column(
                modifier = Modifier.padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
            ) {
                Text(
                    text = "VANIE AI",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = VanieTextSecondary
                )
                Spacer(modifier = Modifier.height(3.dp))
                val textToRender = if (!isTypingFinished) "$displayedText ▋" else displayedText
                Text(
                    text = textToRender,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = VanieTextPrimary
                )
            }
        }
    }
}

/**
 * User Message Capsule (Mirrored Image 2 Glassmorphic Capsule):
 * Right-aligned translucent indigo-glass capsule with periwinkle light cone & glowing divider.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserCapsuleBubble(
    message: ChatMessage,
    userBadge: String,
    onLongPress: () -> Unit
) {
    val capsuleShape = RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 120.dp, max = 314.dp)
                .height(IntrinsicSize.Min)
                .clip(capsuleShape)
                .background(VanieIndigoGlass.copy(alpha = 0.76f))
                .drawWithCache {
                    val badgeW = 48.dp.toPx()
                    val beamX = size.width - badgeW
                    val centerY = size.height / 2f
                    val glowSpan = 20.dp.toPx()
                    val coneRadius = beamX.coerceAtLeast(110.dp.toPx()) * 0.95f

                    onDrawBehind {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.08f),
                                    Color.Transparent
                                ),
                                endY = size.height * 0.45f
                            )
                        )

                        withTransform({
                            scale(
                                scaleX = 1.40f,
                                scaleY = 1.0f,
                                pivot = Offset(beamX, centerY)
                            )
                        }) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        VaniePeriwinkleStart.copy(alpha = 0.36f),
                                        VaniePeriwinkleMid.copy(alpha = 0.18f),
                                        Color.Transparent
                                    ),
                                    center = Offset(beamX, centerY),
                                    radius = coneRadius
                                ),
                                radius = coneRadius,
                                center = Offset(beamX, centerY)
                            )
                        }

                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    VaniePeriwinkleStart.copy(alpha = 0.38f),
                                    Color.White.copy(alpha = 0.28f),
                                    VaniePeriwinkleStart.copy(alpha = 0.28f),
                                    Color.Transparent
                                ),
                                startX = beamX - glowSpan * 1.1f,
                                endX = beamX + glowSpan * 0.45f
                            )
                        )

                        val slitMargin = 7.dp.toPx()
                        if (size.height > slitMargin * 2f) {
                            drawLine(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        VaniePeriwinkleSoft.copy(alpha = 0.90f),
                                        Color.White,
                                        VaniePeriwinkleSoft.copy(alpha = 0.90f),
                                        Color.Transparent
                                    ),
                                    startY = slitMargin,
                                    endY = size.height - slitMargin
                                ),
                                start = Offset(beamX, slitMargin),
                                end = Offset(beamX, size.height - slitMargin),
                                strokeWidth = 1.7.dp.toPx()
                            )
                        }
                    }
                }
                .border(
                    width = 1.dp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            VanieBorderUser.copy(alpha = 0.45f),
                            VaniePeriwinkleStart.copy(alpha = 0.62f),
                            VanieGlassBorder
                        )
                    ),
                    shape = capsuleShape
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = onLongPress
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(start = 17.dp, end = 13.dp, top = 12.dp, bottom = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = message.text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.width(2.dp))

            Box(
                modifier = Modifier
                    .width(46.dp)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = userBadge,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    color = VaniePeriwinkleSoft,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ThinkingCapsuleIndicator() {
    val infiniteTransition = rememberInfiniteTransition(label = "thinkingDots")
    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(550, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d1"
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(550, delayMillis = 160, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d2"
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(550, delayMillis = 320, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d3"
    )

    val capsuleShape = RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .clip(capsuleShape)
                .background(VanieObsidian.copy(alpha = 0.76f))
                .drawWithCache {
                    val beamX = 48.dp.toPx()
                    val centerY = size.height / 2f
                    onDrawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    VanieNeonViolet.copy(alpha = 0.34f),
                                    VanieVioletCore.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = Offset(beamX, centerY),
                                radius = 95.dp.toPx()
                            ),
                            radius = 95.dp.toPx(),
                            center = Offset(beamX, centerY)
                        )
                        drawLine(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, VanieSoftLavender, Color.White, VanieSoftLavender, Color.Transparent),
                                startY = 7.dp.toPx(),
                                endY = size.height - 7.dp.toPx()
                            ),
                            start = Offset(beamX, 7.dp.toPx()),
                            end = Offset(beamX, size.height - 7.dp.toPx()),
                            strokeWidth = 1.6.dp.toPx()
                        )
                    }
                }
                .border(1.dp, VanieGlassBorder, capsuleShape)
                .padding(end = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.width(48.dp),
                contentAlignment = Alignment.Center
            ) {
                VanieEmblemLogo(
                    modifier = Modifier.size(23.dp),
                    strokeScale = 4.3f,
                    showHalo = true,
                    pulseGlow = true
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Thinking",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = VanieTextSecondary
            )
            Spacer(modifier = Modifier.width(7.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(dot1, dot2, dot3).forEach { alpha ->
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(VanieNeonViolet.copy(alpha = alpha))
                    )
                }
            }
        }
    }
}

/**
 * Bottom Glassmorphic Input Bar:
 * Matches the new reference image when idle (clean input + glowing royal blue Mic circle),
 * and smoothly reveals the Image-3 Send Button ONLY when the user types text.
 */
@Composable
private fun VanieBottomInputBar(
    value: String,
    isVoiceListening: Boolean,
    voicePartialText: String,
    onValueChange: (String) -> Unit,
    onMicClick: () -> Unit,
    onSend: () -> Unit
) {
    val isTyping = value.isNotBlank()
    val borderColor by animateColorAsState(
        targetValue = when {
            isVoiceListening -> Color(0xFFF43F5E).copy(alpha = 0.72f)
            isTyping -> VaniePeriwinkleStart.copy(alpha = 0.72f)
            else -> VanieGlassBorder
        },
        animationSpec = tween(220),
        label = "inputBarBorder"
    )

    val capsuleShape = RoundedCornerShape(30.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        VanieVoidBlack.copy(alpha = 0.85f),
                        VanieVoidBlack
                    )
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(capsuleShape)
                .background(VanieInputSurface.copy(alpha = 0.82f))
                .border(1.dp, borderColor, capsuleShape)
                .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = when {
                            isVoiceListening && voicePartialText.isNotBlank() -> voicePartialText
                            isVoiceListening -> "Listening... speak now"
                            else -> "Tap here to chat with VANIE"
                        },
                        fontSize = 15.sp,
                        color = if (isVoiceListening) VanieTextSecondary else VanieTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = Color.White
                    ),
                    cursorBrush = SolidColor(VaniePeriwinkleStart),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Send
                    ),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Glowing Royal Blue-Indigo Mic Button (matching the new reference image)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(
                        brush = if (isVoiceListening) {
                            Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFF9333EA)))
                        } else {
                            Brush.linearGradient(listOf(VanieMicBlueStart, VanieMicBlueEnd))
                        }
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                    .clickable(onClick = onMicClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isVoiceListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (isVoiceListening) "Stop Voice" else "Voice Input",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            // Image 3 Send Button — ONLY appears when the user types something!
            AnimatedVisibility(
                visible = isTyping,
                enter = expandHorizontally(
                    expandFrom = Alignment.End,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(tween(220)) + scaleIn(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ),
                exit = shrinkHorizontally(
                    shrinkTowards = Alignment.End,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium)
                ) + fadeOut(tween(180)) + scaleOut(
                    animationSpec = spring(stiffness = Spring.StiffnessHigh)
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(VanieNeonViolet, VanieVioletCore)
                                )
                            )
                            .border(1.dp, VanieSoftLavender.copy(alpha = 0.45f), CircleShape)
                            .clickable(onClick = onSend),
                        contentAlignment = Alignment.Center
                    ) {
                        VanieSendIcon(
                            modifier = Modifier
                                .size(22.dp)
                                .offset(x = 1.dp),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050508, widthDp = 390, heightDp = 844)
@Composable
private fun VanieChatEmptyPreview() {
    VANIETheme {
        ChatScreen(
            messages = emptyList(),
            isThinking = false,
            userProfile = VanieUserProfile(name = "Ayush"),
            onSendMessage = {}
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050508, widthDp = 390, heightDp = 844)
@Composable
private fun VanieChatActivePreview() {
    VANIETheme {
        ChatScreen(
            messages = listOf(
                ChatMessage(
                    id = "1",
                    sender = "user",
                    text = "Explain quantum computing in two crisp lines."
                ),
                ChatMessage(
                    id = "2",
                    sender = "vanie",
                    text = "Quantum computers use qubits in superposition of 0 and 1 simultaneously, letting interference and entanglement solve complex simulation problems vastly faster than classical bits."
                )
            ),
            isThinking = true,
            userProfile = VanieUserProfile(name = "Ayush"),
            onSendMessage = {}
        )
    }
}
