package com.vanie.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.control.AutomationSettingsSnapshot
import com.vanie.ai.ui.components.VanieChatControlsSheet
import com.vanie.ai.ui.components.VanieEmblemLogo
import com.vanie.ai.ui.components.VanieNeuralGridBackground
import com.vanie.ai.ui.components.VanieSendIcon
import com.vanie.ai.ui.components.VanieUserProfileSheet
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.ui.theme.VanieAiBorderGlow
import com.vanie.ai.ui.theme.VanieAiGlassBottom
import com.vanie.ai.ui.theme.VanieAiGlassTop
import com.vanie.ai.ui.theme.VanieInputSurface
import com.vanie.ai.ui.theme.VanieLavenderBeam
import com.vanie.ai.ui.theme.VanieMicBlueEnd
import com.vanie.ai.ui.theme.VanieMicBlueStart
import com.vanie.ai.ui.theme.VanieNeonViolet
import com.vanie.ai.ui.theme.VaniePeriwinkleSoft
import com.vanie.ai.ui.theme.VaniePeriwinkleStart
import com.vanie.ai.ui.theme.VanieSoftLavender
import com.vanie.ai.ui.theme.VanieTextMuted
import com.vanie.ai.ui.theme.VanieTextPrimary
import com.vanie.ai.ui.theme.VanieTextSecondary
import com.vanie.ai.ui.theme.VanieUserBorderGlow
import com.vanie.ai.ui.theme.VanieUserGlassBottom
import com.vanie.ai.ui.theme.VanieUserGlassTop
import com.vanie.ai.ui.theme.VanieVioletCore
import com.vanie.ai.ui.theme.VanieVoidBlack
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieHaptics
import com.vanie.ai.util.VanieResponseFormatter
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

/**
 * Custom message-bubble shape with 3 smoothly rounded corners and 1 straight/tapered
 * directional corner pointer pointing toward the sender's side (right for User, left for AI).
 */
private class LiquidChatBubbleShape(
    private val isUser: Boolean,
    private val cornerRadius: Dp = 22.dp,
    private val tailExtend: Dp = 7.dp
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val w = size.width
        val h = size.height
        val tail = with(density) { tailExtend.toPx() }.coerceAtMost(w * 0.18f)
        val r = with(density) { cornerRadius.toPx() }
            .coerceAtMost((w - tail) / 2f)
            .coerceAtMost(h / 2f)
        val tipR = with(density) { 2.5.dp.toPx() }.coerceAtMost(r * 0.4f)

        val path = Path().apply {
            if (isUser) {
                val bodyRight = w - tail
                // Start top-left corner arc
                moveTo(0f, r)
                arcTo(Rect(0f, 0f, r * 2f, r * 2f), 180f, 90f, false)
                // Top edge to top-right corner
                lineTo(bodyRight - r, 0f)
                arcTo(Rect(bodyRight - r * 2f, 0f, bodyRight, r * 2f), 270f, 90f, false)
                // Right side down into sleek directional bottom-right pointer
                val shoulderY = (h - r * 0.85f).coerceAtLeast(r)
                lineTo(bodyRight, shoulderY)
                quadraticBezierTo(bodyRight + tail * 0.25f, h - tipR * 1.1f, w - tipR * 0.4f, h - tipR * 0.8f)
                quadraticBezierTo(w, h, w - tipR * 1.2f, h)
                // Straight bottom edge back toward bottom-left
                lineTo(r, h)
                arcTo(Rect(0f, h - r * 2f, r * 2f, h), 90f, 90f, false)
                close()
            } else {
                val bodyLeft = tail
                // Start top-left corner arc (inset by tail)
                moveTo(bodyLeft, r)
                arcTo(Rect(bodyLeft, 0f, bodyLeft + r * 2f, r * 2f), 180f, 90f, false)
                // Top edge to top-right
                lineTo(w - r, 0f)
                arcTo(Rect(w - r * 2f, 0f, w, r * 2f), 270f, 90f, false)
                // Right edge to bottom-right
                lineTo(w, h - r)
                arcTo(Rect(w - r * 2f, h - r * 2f, w, h), 0f, 90f, false)
                // Straight bottom edge across to directional bottom-left pointer
                lineTo(tipR * 1.2f, h)
                quadraticBezierTo(0f, h, tipR * 0.4f, h - tipR * 0.8f)
                val shoulderY = (h - r * 0.85f).coerceAtLeast(r)
                quadraticBezierTo(bodyLeft - tail * 0.25f, h - tipR * 1.1f, bodyLeft, shoulderY)
                close()
            }
        }
        return Outline.Generic(path)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    isThinking: Boolean,
    isVoiceListening: Boolean = false,
    voicePartialText: String = "",
    userProfile: VanieUserProfile = VanieUserProfile(),
    apiSettings: ApiSettingsSnapshot = ApiSettingsSnapshot(),
    automationSettings: AutomationSettingsSnapshot = AutomationSettingsSnapshot(),
    apiTestStatus: String? = null,
    onSendMessage: (String) -> Unit,
    onMicClick: () -> Unit = {},
    onClearChat: () -> Unit = {},
    onExportChat: () -> Unit = {},
    onSaveProfile: (name: String, city: String, bio: String) -> Unit = { _, _, _ -> },
    onToggleTts: (Boolean) -> Unit = {},
    onToggleTypingAnim: (Boolean) -> Unit = {},
    onSaveApiConfig: (ApiSettingsSnapshot) -> Unit = {},
    onTestApiConnection: (ApiSettingsSnapshot) -> Unit = {},
    onUpdateAutomation: (AutomationSettingsSnapshot) -> Unit = {},
    onOpenSpecialPermission: (String) -> Unit = {},
    onRequestSystemReport: () -> Unit = {}
) {
    var textState by remember { mutableStateOf("") }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showControlsSheet by remember { mutableStateOf(false) }
    var isClearingChat by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val animatedMessageIds = remember { mutableStateMapOf<String, Boolean>() }
    val seenMessageIds = remember {
        mutableStateMapOf<String, Boolean>().apply {
            messages.forEach { put(it.id, true) }
        }
    }

    val hasChatContent = messages.isNotEmpty() || isThinking
    val greetingLine = remember(messages.size) { VanieChatStorage.timeGreeting() }
    val displayName = userProfile.name.trim().ifBlank { "Friend" }

    val statusTopPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomBarInsetPad = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()

    LaunchedEffect(isClearingChat) {
        if (isClearingChat) {
            delay(230)
            onClearChat()
            isClearingChat = false
        }
    }

    LaunchedEffect(messages.size, isThinking) {
        val total = messages.size + (if (isThinking) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(index = total - 1)
        }
    }

    fun triggerAnimatedClear() {
        if (messages.isNotEmpty() && !isClearingChat) {
            isClearingChat = true
        }
    }

    fun copyToClipboard(text: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        VanieHaptics.performClick(context)
        val cleanText = VanieResponseFormatter.stripFormattingForCopy(text).ifBlank { text }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("VANIE Message", cleanText))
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
        // 1. Deep Dark Blurred Liquid Aurora Background (edge-to-edge behind everything)
        VanieNeuralGridBackground(modifier = Modifier.fillMaxSize())

        // 2. Full-Screen Edge-to-Edge Chat Stream (glides behind floating Top Header & Bottom Input Bar)
        if (!hasChatContent) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = statusTopPad + 86.dp,
                        bottom = bottomBarInsetPad + 86.dp,
                        start = 22.dp,
                        end = 22.dp
                    )
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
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
                        color = Color.White.copy(alpha = 0.92f)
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
                        color = Color.White.copy(alpha = 0.56f)
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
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
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 10.dp,
                    end = 10.dp,
                    top = statusTopPad + 78.dp,
                    bottom = bottomBarInsetPad + 88.dp
                ),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                items(
                    items = messages,
                    key = { it.id }
                ) { msg ->
                    val isUser = msg.sender == "user"
                    val isAlreadySeen = remember(msg.id) { seenMessageIds.containsKey(msg.id) }
                    val visibleState = remember(msg.id) {
                        MutableTransitionState(isAlreadySeen).apply {
                            targetState = !isClearingChat
                        }
                    }

                    LaunchedEffect(msg.id, isClearingChat) {
                        if (!isAlreadySeen) {
                            seenMessageIds[msg.id] = true
                        }
                        visibleState.targetState = !isClearingChat
                    }

                    val cornerOrigin = if (isUser) TransformOrigin(1f, 1f) else TransformOrigin(0f, 1f)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItemPlacement(
                                spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                    ) {
                        AnimatedVisibility(
                            visibleState = visibleState,
                            enter = fadeIn(tween(220)) +
                                scaleIn(
                                    initialScale = 0.82f,
                                    transformOrigin = cornerOrigin,
                                    animationSpec = spring(
                                        dampingRatio = 0.74f,
                                        stiffness = 420f
                                    )
                                ) +
                                slideInVertically(
                                    initialOffsetY = { it / 4 },
                                    animationSpec = spring(
                                        dampingRatio = 0.80f,
                                        stiffness = 380f
                                    )
                                ),
                            exit = fadeOut(tween(180)) +
                                scaleOut(
                                    targetScale = 0.80f,
                                    transformOrigin = cornerOrigin,
                                    animationSpec = tween(200, easing = FastOutSlowInEasing)
                                ) +
                                shrinkVertically(
                                    animationSpec = tween(200)
                                )
                        ) {
                            if (isUser) {
                                UserLiquidBubble(
                                    message = msg,
                                    onLongPress = { copyToClipboard(msg.text) }
                                )
                            } else {
                                VanieLiquidBubble(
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
                }

                item(key = "vanie_thinking_capsule") {
                    AnimatedVisibility(
                        visible = isThinking && !isClearingChat,
                        enter = fadeIn(tween(180)) +
                            expandVertically(animationSpec = tween(200)) +
                            scaleIn(
                                initialScale = 0.84f,
                                transformOrigin = TransformOrigin(0f, 1f),
                                animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f)
                            ),
                        exit = fadeOut(tween(160)) +
                            shrinkVertically(animationSpec = tween(180)) +
                            scaleOut(
                                targetScale = 0.82f,
                                transformOrigin = TransformOrigin(0f, 1f),
                                animationSpec = tween(170)
                            )
                    ) {
                        ThinkingLiquidBubble()
                    }
                }
            }
        }

        // 3. Floating Translucent Liquid-Glass Top Header Bar
        VanieTopControlBar(
            modifier = Modifier.align(Alignment.TopCenter),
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
                triggerAnimatedClear()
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

        // 4. Floating Translucent Liquid-Glass Bottom Input Bar
        VanieBottomInputBar(
            modifier = Modifier.align(Alignment.BottomCenter),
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
            automationSettings = automationSettings,
            apiTestStatus = apiTestStatus,
            hasMessages = messages.isNotEmpty(),
            onDismiss = { showControlsSheet = false },
            onOpenProfile = { showProfileSheet = true },
            onToggleTts = onToggleTts,
            onToggleTypingAnim = onToggleTypingAnim,
            onClearChat = { triggerAnimatedClear() },
            onExportChat = onExportChat,
            onSaveApiConfig = onSaveApiConfig,
            onTestApiConnection = onTestApiConnection,
            onUpdateAutomation = onUpdateAutomation,
            onOpenSpecialPermission = onOpenSpecialPermission,
            onRequestSystemReport = onRequestSystemReport
        )
    }
}

@Composable
private fun VanieTopControlBar(
    modifier: Modifier = Modifier,
    userName: String,
    greeting: String,
    showInlineGreeting: Boolean,
    hasMessages: Boolean,
    onProfileClick: () -> Unit,
    onClearChat: () -> Unit,
    onExportChat: () -> Unit,
    onOpenControls: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to VanieVoidBlack.copy(alpha = 0.86f),
                        0.68f to VanieVoidBlack.copy(alpha = 0.48f),
                        1.00f to Color.Transparent
                    )
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Frosted Liquid-Glass Profile Pill
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color(0xFF0A0D1C).copy(alpha = 0.56f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.36f),
                                Color.White.copy(alpha = 0.10f)
                            )
                        ),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable(onClick = onProfileClick)
                    .padding(start = 5.dp, end = if (showInlineGreeting) 14.dp else 5.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    VanieVioletCore.copy(alpha = 0.28f),
                                    Color(0xFF060711).copy(alpha = 0.85f)
                                )
                            )
                        )
                        .border(0.8.dp, Color.White.copy(alpha = 0.32f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    VanieEmblemLogo(
                        modifier = Modifier.size(23.dp),
                        strokeScale = 4.0f,
                        showHalo = true
                    )
                }

                if (showInlineGreeting) {
                    Spacer(modifier = Modifier.width(9.dp))
                    Column {
                        Text(
                            text = greeting.trimEnd(','),
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1
                        )
                        Text(
                            text = userName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Right: Frosted Liquid-Glass Control Cluster
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color(0xFF0A0D1C).copy(alpha = 0.56f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.36f),
                                Color.White.copy(alpha = 0.10f)
                            )
                        ),
                        shape = RoundedCornerShape(999.dp)
                    )
                    .padding(horizontal = 5.dp, vertical = 3.dp),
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
                        tint = if (hasMessages) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.32f),
                        modifier = Modifier.size(18.dp)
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
                        tint = if (hasMessages) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.32f),
                        modifier = Modifier.size(18.dp)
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
}

@Composable
private fun GlassStarterCard(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .width(166.dp)
            .height(126.dp)
            .clip(cardShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.10f),
                        Color(0xFF0A0D1D).copy(alpha = 0.62f),
                        Color(0xFF151029).copy(alpha = 0.56f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.08f)
                    )
                ),
                shape = cardShape
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
                .border(0.8.dp, Color.White.copy(alpha = 0.28f), CircleShape),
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
 * VANIE AI Liquid Glass Message Bubble:
 * Clean smoky obsidian-violet liquid glass (no logo, no name, no beam divider),
 * with a directional bottom-left pointer corner and glossy glass refraction.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VanieLiquidBubble(
    message: ChatMessage,
    hasAnimated: Boolean,
    onAnimationComplete: () -> Unit,
    onLongPress: () -> Unit
) {
    val formattedAnnotated = remember(message.id, message.text) {
        VanieResponseFormatter.buildChatAnnotatedString(
            rawText = message.text,
            headingColor = Color.White,
            codeTextColor = VanieSoftLavender,
            codeBgColor = Color.White.copy(alpha = 0.11f)
        )
    }

    var visibleCount by remember(message.id) {
        mutableStateOf(if (hasAnimated) formattedAnnotated.length else 0)
    }
    var isTypingFinished by remember(message.id) {
        mutableStateOf(hasAnimated)
    }

    LaunchedEffect(message.id, formattedAnnotated.text, hasAnimated) {
        val totalLen = formattedAnnotated.length
        if (!hasAnimated && totalLen > 0) {
            val step = if (totalLen > 160) 3 else 1
            var idx = step
            while (idx <= totalLen) {
                visibleCount = idx
                delay(10)
                idx += step
            }
            visibleCount = totalLen
            isTypingFinished = true
            onAnimationComplete()
        } else {
            visibleCount = totalLen
            isTypingFinished = true
        }
    }

    val bubbleShape = remember { LiquidChatBubbleShape(isUser = false) }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 76.dp, max = 324.dp)
                .clip(bubbleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            VanieAiGlassTop.copy(alpha = 0.72f),
                            VanieAiGlassBottom.copy(alpha = 0.78f)
                        )
                    )
                )
                .drawWithCache {
                    onDrawBehind {
                        // Internal liquid amethyst refraction caustic
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    VanieNeonViolet.copy(alpha = 0.22f),
                                    VanieVioletCore.copy(alpha = 0.10f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.24f),
                                radius = size.maxDimension * 0.85f
                            ),
                            radius = size.maxDimension * 0.85f,
                            center = Offset(size.width * 0.22f, size.height * 0.24f)
                        )

                        // Top curved liquid glass meniscus sheen
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.16f),
                                    Color.White.copy(alpha = 0.04f),
                                    Color.Transparent
                                ),
                                endY = (size.height * 0.36f).coerceAtMost(28.dp.toPx())
                            )
                        )

                        // Soft bottom internal rim glow
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    VanieLavenderBeam.copy(alpha = 0.09f)
                                ),
                                startY = size.height * 0.72f,
                                endY = size.height
                            )
                        )
                    }
                }
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.34f),
                            VanieAiBorderGlow.copy(alpha = 0.52f),
                            Color.White.copy(alpha = 0.12f)
                        )
                    ),
                    shape = bubbleShape
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = onLongPress
                )
                .padding(start = 22.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
        ) {
            val renderedText: AnnotatedString = if (!isTypingFinished) {
                val safeEnd = visibleCount.coerceIn(0, formattedAnnotated.length)
                buildAnnotatedString {
                    append(formattedAnnotated.subSequence(0, safeEnd))
                    pushStyle(SpanStyle(color = VanieLavenderBeam))
                    append(" ▋")
                    pop()
                }
            } else {
                formattedAnnotated
            }
            Text(
                text = renderedText,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = VanieTextPrimary
            )
        }
    }
}

/**
 * User Liquid Glass Message Bubble:
 * Distinct royal sapphire-indigo translucent liquid glass (no name badge, no divider),
 * with a directional bottom-right pointer corner pointing toward the user's side.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserLiquidBubble(
    message: ChatMessage,
    onLongPress: () -> Unit
) {
    val bubbleShape = remember { LiquidChatBubbleShape(isUser = true) }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 64.dp, max = 306.dp)
                .clip(bubbleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            VanieUserGlassTop.copy(alpha = 0.68f),
                            VanieUserGlassBottom.copy(alpha = 0.76f)
                        )
                    )
                )
                .drawWithCache {
                    onDrawBehind {
                        // Internal sapphire-periwinkle liquid glow
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    VaniePeriwinkleStart.copy(alpha = 0.30f),
                                    VanieMicBlueStart.copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.80f, size.height * 0.25f),
                                radius = size.maxDimension * 0.90f
                            ),
                            radius = size.maxDimension * 0.90f,
                            center = Offset(size.width * 0.80f, size.height * 0.25f)
                        )

                        // Glossy liquid glass top highlight
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = 0.05f),
                                    Color.Transparent
                                ),
                                endY = (size.height * 0.38f).coerceAtMost(26.dp.toPx())
                            )
                        )

                        // Bottom sapphire refraction rim
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    VaniePeriwinkleSoft.copy(alpha = 0.12f)
                                ),
                                startY = size.height * 0.70f,
                                endY = size.height
                            )
                        )
                    }
                }
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.38f),
                            VanieUserBorderGlow.copy(alpha = 0.68f),
                            Color.White.copy(alpha = 0.18f)
                        )
                    ),
                    shape = bubbleShape
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = onLongPress
                )
                .padding(start = 16.dp, end = 22.dp, top = 11.dp, bottom = 11.dp)
        ) {
            Text(
                text = message.text,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = Color.White
            )
        }
    }
}

@Composable
private fun ThinkingLiquidBubble() {
    val infiniteTransition = rememberInfiniteTransition(label = "thinkingDots")
    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d1"
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(520, delayMillis = 150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d2"
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(520, delayMillis = 300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d3"
    )

    val bubbleShape = remember { LiquidChatBubbleShape(isUser = false) }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            modifier = Modifier
                .clip(bubbleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            VanieAiGlassTop.copy(alpha = 0.72f),
                            VanieAiGlassBottom.copy(alpha = 0.78f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.30f),
                            VanieAiBorderGlow.copy(alpha = 0.45f)
                        )
                    ),
                    shape = bubbleShape
                )
                .padding(start = 22.dp, end = 18.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "Thinking",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = VanieTextSecondary
            )
            Spacer(modifier = Modifier.width(3.dp))
            listOf(dot1, dot2, dot3).forEach { alpha ->
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(VanieNeonViolet.copy(alpha = alpha))
                )
            }
        }
    }
}

/**
 * Floating Liquid-Glass Bottom Input Bar:
 * Translucent frosted glass capsule over the edge-to-edge chat stream,
 * with glowing royal blue Mic circle and animated Send button.
 */
@Composable
private fun VanieBottomInputBar(
    modifier: Modifier = Modifier,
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
            isVoiceListening -> Color(0xFFF43F5E).copy(alpha = 0.78f)
            isTyping -> VaniePeriwinkleStart.copy(alpha = 0.78f)
            else -> Color.White.copy(alpha = 0.24f)
        },
        animationSpec = tween(220),
        label = "inputBarBorder"
    )

    val capsuleShape = RoundedCornerShape(30.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.38f to VanieVoidBlack.copy(alpha = 0.62f),
                        1.00f to VanieVoidBlack.copy(alpha = 0.92f)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(capsuleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.13f),
                            VanieInputSurface.copy(alpha = 0.76f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            borderColor,
                            borderColor.copy(alpha = 0.35f)
                        )
                    ),
                    shape = capsuleShape
                )
                .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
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

            // Glowing Royal Blue-Indigo Mic Button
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
                    .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape)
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

            // Animated Send Button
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
                            .border(1.dp, VanieSoftLavender.copy(alpha = 0.48f), CircleShape)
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

@Preview(showBackground = true, backgroundColor = 0xFF020206, widthDp = 390, heightDp = 844)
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

@Preview(showBackground = true, backgroundColor = 0xFF020206, widthDp = 390, heightDp = 844)
@Composable
private fun VanieChatActivePreview() {
    VANIETheme {
        ChatScreen(
            messages = listOf(
                ChatMessage(
                    id = "1",
                    sender = "user",
                    text = "Who is the Prime Minister of India?"
                ),
                ChatMessage(
                    id = "2",
                    sender = "vanie",
                    text = "**Narendra Modi** is the current Prime Minister of India, serving since 2014."
                )
            ),
            isThinking = true,
            userProfile = VanieUserProfile(name = "Ayush"),
            onSendMessage = {}
        )
    }
}
