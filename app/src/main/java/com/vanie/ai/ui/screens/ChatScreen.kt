package com.vanie.ai.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.vanie.ai.api.ApiSettingsSnapshot
import com.vanie.ai.control.AutomationSettingsSnapshot
import com.vanie.ai.control.VanieLiveControlBus
import com.vanie.ai.ui.components.DarkBlurredGlassLayer
import com.vanie.ai.ui.components.LiquidGlassConfirmationDialog
import com.vanie.ai.ui.components.LiquidGlassContainer
import com.vanie.ai.ui.components.LiquidGlassUpdateDialog
import com.vanie.ai.ui.components.liquidGlassRimBrush
import com.vanie.ai.ui.components.VanieAvatarGraphic
import com.vanie.ai.ui.components.VanieChatControlsSheet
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
import com.vanie.ai.ui.theme.VaniePeriwinkleMid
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
import com.vanie.ai.update.VanieAppUpdater
import com.vanie.ai.util.StarterSuggestion
import com.vanie.ai.util.VanieChatStorage
import com.vanie.ai.util.VanieChatSession
import com.vanie.ai.util.VanieHaptics
import com.vanie.ai.util.VanieResponseFormatter
import com.vanie.ai.util.VanieSuggestionEngine
import com.vanie.ai.util.VanieUserProfile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

@Immutable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String, // "user" or "vanie"
    val text: String,
    val timestamp: String = "Now",
    val timestampMs: Long = System.currentTimeMillis(),
    val animateTyping: Boolean = false,
    val replyToMessageId: String? = null,
    val replyToText: String? = null,
    val replyToSender: String? = null,
    val reaction: String? = null
)

private fun resolveSuggestionIcon(iconKey: String): ImageVector = when (iconKey) {
    "bolt" -> Icons.Rounded.FlashlightOn
    "devices" -> Icons.Rounded.Devices
    "notifications" -> Icons.Rounded.NotificationsActive
    "cloud" -> Icons.Rounded.Cloud
    "timer" -> Icons.Rounded.Timer
    "explore" -> Icons.Rounded.Explore
    "psychology" -> Icons.Rounded.Psychology
    else -> Icons.Rounded.AutoAwesome
}

/**
 * Custom message-bubble shape with 3 smoothly rounded corners and 1 straight/tapered
 * directional corner pointer pointing toward the sender's side (right for User, left for VANIE).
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
                moveTo(0f, r)
                arcTo(Rect(0f, 0f, r * 2f, r * 2f), 180f, 90f, false)
                lineTo(bodyRight - r, 0f)
                arcTo(Rect(bodyRight - r * 2f, 0f, bodyRight, r * 2f), 270f, 90f, false)
                val shoulderY = (h - r * 0.85f).coerceAtLeast(r)
                lineTo(bodyRight, shoulderY)
                quadraticBezierTo(bodyRight + tail * 0.25f, h - tipR * 1.1f, w - tipR * 0.4f, h - tipR * 0.8f)
                quadraticBezierTo(w, h, w - tipR * 1.2f, h)
                lineTo(r, h)
                arcTo(Rect(0f, h - r * 2f, r * 2f, h), 90f, 90f, false)
                close()
            } else {
                val bodyLeft = tail
                moveTo(bodyLeft, r)
                arcTo(Rect(bodyLeft, 0f, bodyLeft + r * 2f, r * 2f), 180f, 90f, false)
                lineTo(w - r, 0f)
                arcTo(Rect(w - r * 2f, 0f, w, r * 2f), 270f, 90f, false)
                lineTo(w, h - r)
                arcTo(Rect(w - r * 2f, h - r * 2f, w, h), 0f, 90f, false)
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
    chatSessions: List<VanieChatSession> = emptyList(),
    isThinking: Boolean,
    isVoiceListening: Boolean = false,
    isContinuousVoiceActive: Boolean = false,
    voicePartialText: String = "",
    voiceRmsLevel: Float = 0f,
    isVanieSpeaking: Boolean = false,
    userProfile: VanieUserProfile = VanieUserProfile(),
    apiSettings: ApiSettingsSnapshot = ApiSettingsSnapshot(),
    automationSettings: AutomationSettingsSnapshot = AutomationSettingsSnapshot(),
    accessibilityControlConnected: Boolean = false,
    updateState: VanieAppUpdater.UpdateUiState = VanieAppUpdater.UpdateUiState(),
    openUpdateTrigger: Int = 0,
    googleSyncBusy: Boolean = false,
    googleSyncStatus: String? = null,
    customGoogleClientId: String = "",
    apiTestStatus: String? = null,
    onSendMessage: (String) -> Unit,
    onSendReply: (String, ChatMessage?) -> Unit = { text, _ -> onSendMessage(text) },
    onMicClick: () -> Unit = {},
    onStopVoiceSession: () -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    onNewChat: () -> Unit = {},
    onClearChat: () -> Unit = {},
    onOpenChatHistory: () -> Unit = {},
    onOpenChatSession: (String) -> Unit = {},
    onToggleMessageReaction: (String, String) -> Unit = { _, _ -> },
    onExportChat: () -> Unit = {},
    onSaveProfile: (name: String, age: Int?, city: String, bio: String, avatarPath: String) -> Unit = { _, _, _, _, _ -> },
    onGoogleSignIn: () -> Unit = {},
    onGooglePkceSignIn: (String) -> Unit = {},
    onGoogleSignOut: () -> Unit = {},
    onToggleTts: (Boolean) -> Unit = {},
    onChangeSpeechRate: (Float) -> Unit = {},
    onToggleConciseMode: (Boolean) -> Unit = {},
    onToggleAutoListen: (Boolean) -> Unit = {},
    onToggleFloatingBubble: (Boolean) -> Unit = {},
    onSaveApiConfig: (ApiSettingsSnapshot) -> Unit = {},
    onTestApiConnection: (ApiSettingsSnapshot) -> Unit = {},
    onUpdateAutomation: (AutomationSettingsSnapshot) -> Unit = {},
    onOpenSpecialPermission: (String) -> Unit = {},
    onRequestSystemReport: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    onDownloadAndInstallUpdate: (Boolean) -> Unit = {},
    onInstallReadyUpdate: () -> Unit = {},
    onCancelUpdate: () -> Unit = {},
    onToggleAutoWifiUpdate: (Boolean) -> Unit = {},
    onDismissJustUpdatedBanner: () -> Unit = {}
) {
    var textState by remember { mutableStateOf("") }
    var showProfileSheet by remember { mutableStateOf(false) }
    var showControlsSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showExportConfirm by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showChatHistory by remember { mutableStateOf(false) }
    var isClearingChat by remember { mutableStateOf(false) }
    var replyingToMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var selectedMessageId by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val suggestionListState = rememberLazyListState()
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

    var suggestionBatchEpoch by remember { mutableIntStateOf(0) }
    var previousSuggestionTitles by remember { mutableStateOf<Set<String>>(emptySet()) }
    var activeSuggestions by remember {
        mutableStateOf(
            VanieSuggestionEngine.generateFreshSuggestions(
                count = 6,
                userCity = userProfile.city,
                userAge = userProfile.age
            )
        )
    }

    LaunchedEffect(hasChatContent) {
        if (!hasChatContent) {
            previousSuggestionTitles = activeSuggestions.map { it.title }.toSet()
            suggestionBatchEpoch++
        }
    }

    LaunchedEffect(suggestionBatchEpoch, userProfile.city, userProfile.age) {
        if (suggestionBatchEpoch > 0) {
            val nextBatch = VanieSuggestionEngine.generateFreshSuggestions(
                count = 6,
                excludeTitles = previousSuggestionTitles,
                userCity = userProfile.city,
                userAge = userProfile.age,
                seed = System.nanoTime() + suggestionBatchEpoch * 997L
            )
            previousSuggestionTitles = activeSuggestions.map { it.title }.toSet()
            activeSuggestions = nextBatch
            suggestionListState.animateScrollToItem(0)
        }
    }

    val statusTopPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomBarInsetPad = WindowInsets.navigationBars.union(WindowInsets.ime).asPaddingValues().calculateBottomPadding()

    val anyOverlayOpen = showProfileSheet || showControlsSheet || showClearConfirm ||
        showExportConfirm || showUpdateDialog || showChatHistory
    val backdropBlurRadius by animateDpAsState(
        targetValue = if (anyOverlayOpen) 18.dp else 0.dp,
        animationSpec = tween(240),
        label = "overlayBackdropBlur"
    )

    LaunchedEffect(openUpdateTrigger) {
        if (openUpdateTrigger > 0) {
            showControlsSheet = false
            showUpdateDialog = true
            onCheckUpdate()
        }
    }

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
        if (messages.isNotEmpty() && !isClearingChat && !isThinking) {
            isClearingChat = true
            textState = ""
            replyingToMessage = null
            selectedMessageId = null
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
            onSendReply(trimmed, replyingToMessage)
            textState = ""
            replyingToMessage = null
            selectedMessageId = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VanieVoidBlack)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .blur(backdropBlurRadius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
        ) {
            // 1. Deep Dark Blurred Liquid Aurora Background (edge-to-edge)
            VanieNeuralGridBackground(modifier = Modifier.fillMaxSize())

            // 2. Full-Screen Edge-to-Edge Chat Stream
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
                    Spacer(modifier = Modifier.weight(1f))

                    LazyRow(
                        state = suggestionListState,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        items(
                            items = activeSuggestions,
                            key = { it.id }
                        ) { item: StarterSuggestion ->
                            val itemVisibility = remember(item.id) {
                                MutableTransitionState(false)
                            }
                            LaunchedEffect(item.id) {
                                itemVisibility.targetState = true
                            }
                            AnimatedVisibility(
                                visibleState = itemVisibility,
                                modifier = Modifier.animateItemPlacement(
                                    spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                                enter = fadeIn(tween(280)) +
                                    scaleIn(
                                        initialScale = 0.94f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    ) +
                                    slideInHorizontally(
                                        initialOffsetX = { it / 8 },
                                        animationSpec = tween(320, easing = FastOutSlowInEasing)
                                    )
                            ) {
                                GlassStarterCard(
                                    icon = resolveSuggestionIcon(item.iconKey),
                                    text = item.title,
                                    onClick = {
                                        VanieHaptics.performClick(context)
                                        onSendMessage(item.title)
                                    }
                                )
                            }
                        }
                        item(key = "new_ideas_action") {
                            GlassNewIdeasCard(
                                modifier = Modifier.animateItemPlacement(
                                    spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                                onClick = {
                                    VanieHaptics.performClick(context)
                                    previousSuggestionTitles = activeSuggestions.map { it.title }.toSet()
                                    suggestionBatchEpoch++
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
                        top = statusTopPad + 80.dp,
                        bottom = bottomBarInsetPad + 94.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    itemsIndexed(
                        items = messages,
                        key = { _, message -> message.id }
                    ) { messageIndex, msg ->
                        val isUser = msg.sender == "user"
                        val messageDay = messageDateKey(msg)
                        val previousDay = messages.getOrNull(messageIndex - 1)?.let(::messageDateKey)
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

                        val cornerOrigin = if (isUser) TransformOrigin(0.95f, 1f) else TransformOrigin(0.05f, 1f)

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItemPlacement(
                                    spring(
                                        dampingRatio = Spring.DampingRatioLowBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                        ) {
                            if (previousDay != messageDay) {
                                ChatDateSeparator(messageDateLabel(msg))
                            }
                            if (selectedMessageId == msg.id) {
                                MessageActionToolbar(
                                    isAssistant = !isUser,
                                    selectedReaction = msg.reaction,
                                    onCopy = { copyToClipboard(msg.text) },
                                    onReply = {
                                        replyingToMessage = msg
                                        selectedMessageId = null
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                    onLike = {
                                        onToggleMessageReaction(msg.id, "like")
                                        selectedMessageId = null
                                    },
                                    onDislike = {
                                        onToggleMessageReaction(msg.id, "dislike")
                                        selectedMessageId = null
                                    }
                                )
                                Spacer(modifier = Modifier.height(5.dp))
                            }
                            AnimatedVisibility(
                                visibleState = visibleState,
                                enter = fadeIn(tween(if (isUser) 240 else 280, easing = FastOutSlowInEasing)) +
                                    scaleIn(
                                        initialScale = if (isUser) 0.85f else 0.87f,
                                        transformOrigin = cornerOrigin,
                                        animationSpec = spring(
                                            dampingRatio = if (isUser) 0.72f else 0.76f,
                                            stiffness = if (isUser) 360f else 310f
                                        )
                                    ) +
                                    slideInVertically(
                                        initialOffsetY = { (it * if (isUser) 0.42f else 0.34f).toInt().coerceAtLeast(18) },
                                        animationSpec = spring(
                                            dampingRatio = 0.80f,
                                            stiffness = 330f
                                        )
                                    ),
                                exit = fadeOut(tween(180)) +
                                    scaleOut(
                                        targetScale = 0.82f,
                                        transformOrigin = cornerOrigin,
                                        animationSpec = tween(200, easing = FastOutSlowInEasing)
                                    ) +
                                    shrinkVertically(
                                        animationSpec = tween(200)
                                    )
                            ) {
                                val onSwipeReply = {
                                    replyingToMessage = msg
                                    selectedMessageId = null
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                if (isUser) {
                                    UserLiquidBubble(
                                        message = msg,
                                        isFreshMessage = !isAlreadySeen,
                                        onClick = { selectedMessageId = null },
                                        onLongPress = { selectedMessageId = msg.id },
                                        onSwipeReply = onSwipeReply
                                    )
                                } else {
                                    VanieLiquidBubble(
                                        message = msg,
                                        isFreshMessage = !isAlreadySeen,
                                        hasAnimated = !msg.animateTyping || animatedMessageIds.containsKey(msg.id),
                                        onContentGrowth = {
                                            withFrameNanos { }
                                            val latestIndex = messageIndex
                                            val latestItem = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.index == latestIndex }
                                            if (latestItem != null) {
                                                val scrollOffset = (
                                                    latestItem.offset + latestItem.size -
                                                        listState.layoutInfo.viewportEndOffset
                                                    ).coerceAtLeast(0)
                                                listState.scrollToItem(latestIndex, scrollOffset)
                                            }
                                        },
                                        onAnimationComplete = { animatedMessageIds[msg.id] = true },
                                        onClick = { selectedMessageId = null },
                                        onLongPress = { selectedMessageId = msg.id },
                                        onSwipeReply = onSwipeReply
                                    )
                                }
                            }
                            if (!isUser && !msg.reaction.isNullOrBlank()) {
                                MessageReactionIndicator(
                                    reaction = msg.reaction.orEmpty(),
                                    modifier = Modifier.padding(start = 16.dp, top = 3.dp)
                                )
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
                avatarPath = userProfile.avatarPath,
                greeting = greetingLine,
                isChatActive = hasChatContent,
                isChatBusy = isThinking,
                hasMessages = messages.isNotEmpty() && !isThinking,
                hasUpdateBadge = updateState.updateAvailable || updateState.readyToInstall,
                bgVoiceActive = automationSettings.bgVoiceControlEnabled,
                onProfileClick = {
                    VanieHaptics.performClick(context)
                    showProfileSheet = true
                },
                onNewChat = {
                    VanieHaptics.performClick(context)
                    textState = ""
                    replyingToMessage = null
                    selectedMessageId = null
                    onNewChat()
                },
                onRequestClearChat = {
                    VanieHaptics.performClick(context)
                    showClearConfirm = true
                },
                onOpenControls = {
                    VanieHaptics.performClick(context)
                    showControlsSheet = true
                },
                onOpenChatHistory = {
                    VanieHaptics.performClick(context)
                    if (!isThinking) {
                        onOpenChatHistory()
                        showChatHistory = true
                    }
                }
            )

            // 4. Floating Translucent Liquid-Glass Bottom Input Bar
            VanieBottomInputBar(
                modifier = Modifier.align(Alignment.BottomCenter),
                value = textState,
                isVoiceListening = isVoiceListening,
                isContinuousVoiceActive = isContinuousVoiceActive,
                voicePartialText = voicePartialText,
                voiceRmsLevel = voiceRmsLevel,
                isVanieSpeaking = isVanieSpeaking,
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
                onStopVoiceSession = {
                    VanieHaptics.performClick(context)
                    onStopVoiceSession()
                },
                onStopSpeaking = {
                    VanieHaptics.performClick(context)
                    onStopSpeaking()
                },
                replyTo = replyingToMessage,
                onCancelReply = { replyingToMessage = null },
                onSend = { submitText() }
            )
        }

        // 5. Animated Liquid-Glass Pop-up Hover Sheets & Confirmation Modals
        if (showChatHistory) {
            ChatHistoryDialog(
                sessions = chatSessions,
                onDismiss = { showChatHistory = false },
                onOpenSession = { sessionId ->
                    textState = ""
                    replyingToMessage = null
                    selectedMessageId = null
                    onOpenChatSession(sessionId)
                    showChatHistory = false
                }
            )
        }

        VanieUserProfileSheet(
            visible = showProfileSheet,
            profile = userProfile,
            googleSyncBusy = googleSyncBusy,
            googleSyncStatus = googleSyncStatus,
            customGoogleClientId = customGoogleClientId,
            onDismiss = { showProfileSheet = false },
            onGoogleSignIn = onGoogleSignIn,
            onGooglePkceSignIn = onGooglePkceSignIn,
            onGoogleSignOut = onGoogleSignOut,
            onSaveProfile = onSaveProfile
        )

        VanieChatControlsSheet(
            visible = showControlsSheet,
            profile = userProfile,
            apiSettings = apiSettings,
            automationSettings = automationSettings,
            accessibilityControlConnected = accessibilityControlConnected,
            updateState = updateState,
            apiTestStatus = apiTestStatus,
            hasMessages = messages.isNotEmpty() && !isThinking,
            onDismiss = { showControlsSheet = false },
            onOpenProfile = { showProfileSheet = true },
            onOpenUpdateDialog = {
                showUpdateDialog = true
                onCheckUpdate()
            },
            onToggleTts = onToggleTts,
            onChangeSpeechRate = onChangeSpeechRate,
            onToggleConciseMode = onToggleConciseMode,
            onToggleAutoListen = onToggleAutoListen,
            onToggleFloatingBubble = onToggleFloatingBubble,
            onRequestClearChat = { showClearConfirm = true },
            onRequestExportChat = { showExportConfirm = true },
            onQuickPromptClick = { promptText -> onSendMessage(promptText) },
            onSaveApiConfig = onSaveApiConfig,
            onTestApiConnection = onTestApiConnection,
            onUpdateAutomation = onUpdateAutomation,
            onOpenSpecialPermission = onOpenSpecialPermission,
            onRequestSystemReport = onRequestSystemReport
        )

        LiquidGlassConfirmationDialog(
            visible = showClearConfirm,
            icon = Icons.Rounded.WarningAmber,
            accent = Color(0xFFF87171),
            title = "Clear Current Chat?",
            message = "This removes the active conversation only. Chats saved in Chat History and your profile will stay intact.",
            confirmLabel = "Clear Chat",
            cancelLabel = "Keep Chat",
            onConfirm = { triggerAnimatedClear() },
            onDismiss = { showClearConfirm = false }
        )

        LiquidGlassConfirmationDialog(
            visible = showExportConfirm,
            icon = Icons.Rounded.Download,
            accent = VaniePeriwinkleStart,
            title = "Export Conversation?",
            message = "Confirm exporting your chat transcript to Downloads and opening the Android Share menu.",
            confirmLabel = "Export Now",
            cancelLabel = "Cancel",
            onConfirm = { onExportChat() },
            onDismiss = { showExportConfirm = false }
        )

        LiquidGlassUpdateDialog(
            visible = showUpdateDialog,
            updateState = updateState,
            onCheckUpdate = onCheckUpdate,
            onDownloadAndInstall = onDownloadAndInstallUpdate,
            onInstallReadyApk = onInstallReadyUpdate,
            onCancelUpdate = onCancelUpdate,
            onToggleAutoWifi = onToggleAutoWifiUpdate,
            onDismissBanner = onDismissJustUpdatedBanner,
            onDismiss = { showUpdateDialog = false }
        )
    }
}

@Composable
private fun ChatHistoryDialog(
    sessions: List<VanieChatSession>,
    onDismiss: () -> Unit,
    onOpenSession: (String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassContainer(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(40.dp),
            topTint = Color(0xFF10152B).copy(alpha = 0.84f),
            bottomTint = Color(0xFF050712).copy(alpha = 0.94f),
            glowTint = VaniePeriwinkleStart.copy(alpha = 0.16f),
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
                    .padding(20.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Chat history",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VanieTextPrimary
                    )
                    Text(
                        text = "Pick up where you left off",
                        fontSize = 12.sp,
                        color = VanieTextMuted
                    )
                }
                MessageActionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close chat history",
                    selected = false,
                    onClick = onDismiss
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Your previous chats will appear here after you start a new chat.",
                        fontSize = 14.sp,
                        color = VanieTextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 500.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        val preview = session.messages.lastOrNull()?.text.orEmpty()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.055f))
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.08f),
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable { onOpenSession(session.id) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = session.title,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VanieTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = sessionDateLabel(session.updatedAtMs),
                                    fontSize = 10.sp,
                                    color = VanieTextMuted,
                                    maxLines = 1
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = preview,
                                fontSize = 12.sp,
                                color = VanieTextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${session.messages.size} messages",
                                modifier = Modifier.padding(top = 5.dp),
                                fontSize = 10.sp,
                                color = VanieTextMuted.copy(alpha = 0.86f)
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ChatDateSeparator(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.075f))
                .padding(horizontal = 11.dp, vertical = 5.dp),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = VanieTextMuted
        )
    }
}

@Composable
private fun MessageActionToolbar(
    isAssistant: Boolean,
    selectedReaction: String?,
    onCopy: () -> Unit,
    onReply: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit
) {
    LiquidGlassContainer(
        shape = RoundedCornerShape(999.dp),
        topTint = Color(0xFF11152A).copy(alpha = 0.82f),
        bottomTint = Color(0xFF060814).copy(alpha = 0.92f),
        glowTint = VaniePeriwinkleStart.copy(alpha = 0.14f),
        borderStart = Color.White.copy(alpha = 0.60f),
        borderMid = Color.Transparent,
        borderEnd = Color.White.copy(alpha = 0.22f),
        blurRadius = 14.dp,
        shadowElevation = 10.dp,
        ambientGlowAlpha = 0.11f
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MessageActionButton(Icons.Rounded.ContentCopy, "Copy message", false, onCopy)
            MessageActionButton(Icons.AutoMirrored.Rounded.Reply, "Reply to message", false, onReply)
            if (isAssistant) {
                MessageActionButton(Icons.Rounded.ThumbUp, "Like response", selectedReaction == "like", onLike)
                MessageActionButton(Icons.Rounded.ThumbDown, "Dislike response", selectedReaction == "dislike", onDislike)
            }
        }
    }
}

@Composable
private fun MessageActionButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(29.dp)
            .clip(CircleShape)
            .background(if (selected) VaniePeriwinkleStart.copy(alpha = 0.25f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (selected) VaniePeriwinkleSoft else VanieTextMuted,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun MessageReactionIndicator(reaction: String, modifier: Modifier = Modifier) {
    Icon(
        imageVector = if (reaction == "like") Icons.Rounded.ThumbUp else Icons.Rounded.ThumbDown,
        contentDescription = if (reaction == "like") "Liked response" else "Disliked response",
        tint = if (reaction == "like") Color(0xFF86EFAC) else Color(0xFFFDA4AF),
        modifier = modifier.size(14.dp)
    )
}

private fun messageTimestampMs(message: ChatMessage): Long =
    message.timestampMs.takeIf { it > 0L } ?: System.currentTimeMillis()

private fun messageDateKey(message: ChatMessage): String {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = messageTimestampMs(message)
    }
    return "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.DAY_OF_YEAR)}"
}

private fun messageDateLabel(message: ChatMessage): String {
    val messageCalendar = Calendar.getInstance().apply {
        timeInMillis = messageTimestampMs(message)
    }
    val today = Calendar.getInstance()
    return if (
        messageCalendar.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        messageCalendar.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    ) {
        "Today"
    } else {
        SimpleDateFormat("MMMM d, yyyy", Locale.getDefault())
            .format(Date(messageTimestampMs(message)))
    }
}

private fun messageTimeLabel(message: ChatMessage): String =
    SimpleDateFormat("h:mm a", Locale.getDefault())
        .format(Date(messageTimestampMs(message)))

private fun sessionDateLabel(timestampMs: Long): String =
    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestampMs))

@Composable
private fun VanieTopControlBar(
    modifier: Modifier = Modifier,
    userName: String,
    avatarPath: String,
    greeting: String,
    isChatActive: Boolean,
    isChatBusy: Boolean,
    hasMessages: Boolean,
    hasUpdateBadge: Boolean,
    bgVoiceActive: Boolean = false,
    onProfileClick: () -> Unit,
    onNewChat: () -> Unit,
    onRequestClearChat: () -> Unit,
    onOpenControls: () -> Unit,
    onOpenChatHistory: () -> Unit
) {
    val softRoundedFont = remember {
        FontFamily(android.graphics.Typeface.create("sans-serif-rounded", android.graphics.Typeface.NORMAL))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to VanieVoidBlack.copy(alpha = 0.76f),
                        0.68f to VanieVoidBlack.copy(alpha = 0.38f),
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
            // Left: User Photo (or Large Independent VANIE Logo without any circle border) + User Name
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onProfileClick
                    )
                    .padding(end = 10.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VanieAvatarGraphic(
                    avatarPath = avatarPath,
                    avatarSize = if (isChatActive) 40.dp else 50.dp,
                    independentLogoSize = if (isChatActive) 44.dp else 54.dp
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column {
                    Text(
                        text = remember(greeting) {
                            buildAnnotatedString {
                                val title = greeting.trimEnd(',')
                                if (title.isNotEmpty()) {
                                    append(title.first())
                                    addStyle(
                                        SpanStyle(fontWeight = FontWeight.Bold),
                                        start = 0,
                                        end = 1
                                    )
                                    append(title.drop(1))
                                }
                            }
                        },
                        fontSize = if (isChatActive) 16.sp else 15.sp,
                        lineHeight = if (isChatActive) 20.sp else 19.sp,
                        fontFamily = softRoundedFont,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.1.sp,
                        color = if (isChatActive) {
                            Color.White.copy(alpha = 0.92f)
                        } else {
                            VanieTextMuted.copy(alpha = 0.96f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = userName,
                            fontSize = if (isChatActive) 12.sp else 21.sp,
                            lineHeight = if (isChatActive) 16.sp else 25.sp,
                            fontFamily = softRoundedFont,
                            fontWeight = if (isChatActive) FontWeight.Normal else FontWeight.Bold,
                            color = if (isChatActive) {
                                VanieTextMuted.copy(alpha = 0.92f)
                            } else {
                                VanieTextPrimary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (bgVoiceActive) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF34D399))
                            )
                        }
                    }
                }
            }

            // Right: Soft liquid-glass New Chat/Clear Chat controls and menu.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassContainer(
                    shape = RoundedCornerShape(999.dp),
                    topTint = Color(0xFF10152B).copy(alpha = 0.72f),
                    bottomTint = Color(0xFF050712).copy(alpha = 0.84f),
                    glowTint = VaniePeriwinkleStart.copy(alpha = 0.14f),
                    borderStart = Color.White.copy(alpha = 0.60f),
                    borderMid = Color.Transparent,
                    borderEnd = Color.White.copy(alpha = 0.22f),
                    blurRadius = 14.dp,
                    shadowElevation = 10.dp,
                    ambientGlowAlpha = 0.11f
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        TopLiquidGlassButton(
                            icon = Icons.Rounded.EditNote,
                            contentDescription = "New Chat",
                            enabled = !isChatBusy,
                            onClick = onNewChat
                        )

                        TopLiquidGlassButton(
                            icon = Icons.Rounded.History,
                            contentDescription = "Chat History",
                            enabled = !isChatBusy,
                            onClick = onOpenChatHistory
                        )

                        TopLiquidGlassButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = "Clear Current Chat",
                            enabled = hasMessages,
                            onClick = onRequestClearChat
                        )
                    }
                }

                Box {
                    LiquidGlassContainer(
                        shape = CircleShape,
                        topTint = Color(0xFF10152B).copy(alpha = 0.74f),
                        bottomTint = Color(0xFF050712).copy(alpha = 0.86f),
                        glowTint = VaniePeriwinkleStart.copy(alpha = 0.14f),
                        borderStart = Color.White.copy(alpha = 0.60f),
                        borderMid = Color.Transparent,
                        borderEnd = Color.White.copy(alpha = 0.22f),
                        blurRadius = 14.dp,
                        shadowElevation = 10.dp,
                        ambientGlowAlpha = 0.11f
                    ) {
                        Box(
                            modifier = Modifier.padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            TopLiquidGlassButton(
                                icon = Icons.Rounded.MoreHoriz,
                                contentDescription = "Menu",
                                enabled = true,
                                onClick = onOpenControls
                            )
                        }
                    }
                    if (hasUpdateBadge) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = (-2).dp, y = 2.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF34D399))
                                .border(1.dp, Color.Black, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopLiquidGlassButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 520f),
        label = "topButtonPressScale"
    )
    val surfaceGlow by animateColorAsState(
        targetValue = if (isPressed && enabled) {
            VaniePeriwinkleStart.copy(alpha = 0.32f)
        } else {
            VaniePeriwinkleStart.copy(alpha = 0.13f)
        },
        animationSpec = tween(180),
        label = "topButtonGlow"
    )

    LiquidGlassContainer(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        shape = CircleShape,
        topTint = Color.White.copy(alpha = if (enabled) 0.17f else 0.05f),
        bottomTint = Color(0xFF070A16).copy(alpha = if (enabled) 0.68f else 0.42f),
        glowTint = surfaceGlow,
        glowSecondaryTint = VaniePeriwinkleStart.copy(alpha = if (enabled) 0.08f else 0.02f),
        borderStart = Color.White.copy(alpha = if (enabled) 0.60f else 0.12f),
        borderMid = Color.Transparent,
        borderEnd = Color.White.copy(alpha = if (enabled) 0.22f else 0.05f),
        blurRadius = 14.dp,
        shadowElevation = if (enabled) 6.dp else 0.dp,
        ambientGlowAlpha = if (enabled) 0.12f else 0.03f
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) Color.White else Color.White.copy(alpha = 0.32f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun GlassStarterCard(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(24.dp)
    LiquidGlassContainer(
        modifier = Modifier
            .then(modifier)
            .width(166.dp)
            .height(126.dp)
            .clickable(onClick = onClick),
        shape = cardShape,
        topTint = Color(0xFF0D1124).copy(alpha = 0.80f),
        bottomTint = Color(0xFF04050C).copy(alpha = 0.90f),
        glowTint = VaniePeriwinkleStart.copy(alpha = 0.16f),
        blurRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.24f), CircleShape),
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
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassNewIdeasCard(
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(24.dp)
    LiquidGlassContainer(
        modifier = Modifier
            .then(modifier)
            .width(142.dp)
            .height(126.dp)
            .clickable(onClick = onClick),
        shape = cardShape,
        topTint = Color(0xFF101322).copy(alpha = 0.86f),
        bottomTint = Color(0xFF05060C).copy(alpha = 0.94f),
        glowTint = VaniePeriwinkleStart.copy(alpha = 0.12f),
        blurRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = VaniePeriwinkleSoft,
                modifier = Modifier.size(22.dp)
            )
            Column {
                Text(
                    text = "New Ideas",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.94f),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "Explore more",
                    fontSize = 11.sp,
                    color = VanieTextMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.replySwipeGesture(messageId: String, onSwipeReply: () -> Unit): Modifier =
    pointerInput(messageId) {
        val replyThreshold = 72.dp.toPx()
        var dragDistance = 0f
        detectHorizontalDragGestures(
            onHorizontalDrag = { change, dragAmount ->
                dragDistance += dragAmount
                change.consume()
            },
            onDragEnd = {
                if (abs(dragDistance) >= replyThreshold) onSwipeReply()
                dragDistance = 0f
            },
            onDragCancel = { dragDistance = 0f }
        )
    }

/**
 * VANIE Liquid Glass Message Bubble with smooth frontier-fade word reveal animation,
 * frosted translucent liquid glass depth (preserving exact shape & color), and liquid sheen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VanieLiquidBubble(
    message: ChatMessage,
    isFreshMessage: Boolean = false,
    hasAnimated: Boolean,
    onContentGrowth: suspend () -> Unit,
    onAnimationComplete: () -> Unit,
    onClick: () -> Unit,
    onSwipeReply: () -> Unit,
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

    val wordRanges = remember(formattedAnnotated.text) {
        val raw = formattedAnnotated.text
        val ranges = mutableListOf<IntRange>()
        var i = 0
        while (i < raw.length) {
            val start = i
            while (i < raw.length && !raw[i].isWhitespace()) i++
            while (i < raw.length && raw[i].isWhitespace()) i++
            if (i > start) ranges.add(start until i)
        }
        if (ranges.isEmpty() && raw.isNotEmpty()) ranges.add(0 until raw.length)
        ranges
    }

    var revealedWordCount by remember(message.id) {
        mutableIntStateOf(if (hasAnimated) wordRanges.size else 0)
    }
    val wordRevealTimes = remember(message.id) { mutableStateMapOf<Int, Long>() }
    var streamFrameNowMs by remember(message.id) { mutableLongStateOf(0L) }
    var isTypingFinished by remember(message.id) {
        mutableStateOf(hasAnimated)
    }

    val sheenProgress = remember(message.id) { Animatable(if (isFreshMessage) 0f else -1f) }
    LaunchedEffect(message.id, isFreshMessage) {
        if (isFreshMessage) {
            sheenProgress.snapTo(0f)
            sheenProgress.animateTo(1f, tween(680, easing = FastOutSlowInEasing))
            sheenProgress.snapTo(-1f)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "streamCursor")
    val cursorAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "cursorDotAlpha"
    )

    LaunchedEffect(message.id, formattedAnnotated.text, hasAnimated) {
        if (!hasAnimated && wordRanges.isNotEmpty()) {
            val wordsPerStep = if (wordRanges.size > 65) 2 else 1
            val stepDelay = if (wordRanges.size > 65) 20L else 28L
            var idx = 0
            while (idx < wordRanges.size) {
                val now = SystemClock.uptimeMillis()
                val nextCount = (idx + wordsPerStep).coerceAtMost(wordRanges.size)
                for (w in idx until nextCount) {
                    wordRevealTimes[w] = now
                }
                revealedWordCount = nextCount
                onContentGrowth()
                delay(stepDelay)
                idx = nextCount
            }
            delay(175L)
            isTypingFinished = true
            wordRevealTimes.clear()
            onAnimationComplete()
        } else {
            revealedWordCount = wordRanges.size
            isTypingFinished = true
        }
    }

    LaunchedEffect(message.id, isTypingFinished) {
        if (!isTypingFinished) {
            while (!isTypingFinished) {
                withFrameNanos {
                    streamFrameNowMs = SystemClock.uptimeMillis()
                }
            }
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
                .replySwipeGesture(message.id, onSwipeReply)
                .shadow(
                    elevation = 10.dp,
                    shape = bubbleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.48f),
                    spotColor = VanieNeonViolet.copy(alpha = 0.28f)
                )
                .clip(bubbleShape)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = 340f
                    )
                )
                .border(
                    width = 1.5.dp,
                    brush = liquidGlassRimBrush(
                        specStart = Color.White.copy(alpha = 0.60f),
                        specMid = Color.Transparent,
                        specEnd = VanieAiBorderGlow.copy(alpha = 0.36f)
                    ),
                    shape = bubbleShape
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongPress
                )
        ) {
            DarkBlurredGlassLayer(
                topTint = VanieAiGlassTop.copy(alpha = 0.68f),
                bottomTint = VanieAiGlassBottom.copy(alpha = 0.80f),
                glowTint = VanieNeonViolet.copy(alpha = 0.22f),
                glowSecondaryTint = VaniePeriwinkleStart.copy(alpha = 0.12f),
                glowCenterFraction = Offset(0.12f, 0.0f),
                blurRadius = 14.dp,
                liquidFrostAlpha = 0.045f,
                shimmerSweepProgress = sheenProgress.value,
                ambientGlowAlpha = 0.12f
            )
            val renderedText: AnnotatedString = if (!isTypingFinished) {
                val safeCount = revealedWordCount.coerceIn(0, wordRanges.size)
                val now = streamFrameNowMs.takeIf { it > 0L } ?: SystemClock.uptimeMillis()
                buildAnnotatedString {
                    for (wIdx in 0 until safeCount) {
                        val range = wordRanges[wIdx]
                        val bornAt = wordRevealTimes[wIdx] ?: 0L
                        val rawP = ((now - bornAt) / 165f).coerceIn(0f, 1f)
                        val eased = 1f - (1f - rawP) * (1f - rawP)
                        val slice = formattedAnnotated.subSequence(range.first, range.last + 1)
                        if (eased < 0.99f) {
                            val wordTint = lerp(
                                VanieLavenderBeam.copy(alpha = 0.14f + 0.86f * eased),
                                VanieTextPrimary,
                                eased
                            )
                            pushStyle(
                                SpanStyle(
                                    color = wordTint,
                                    shadow = Shadow(
                                        color = VanieNeonViolet.copy(alpha = (1f - eased) * 0.45f),
                                        blurRadius = (1f - eased) * 10f
                                    )
                                )
                            )
                            append(slice)
                            pop()
                        } else {
                            append(slice)
                        }
                    }
                    pushStyle(
                        SpanStyle(
                            color = VanieLavenderBeam.copy(alpha = cursorAlpha),
                            shadow = Shadow(
                                color = VanieNeonViolet.copy(alpha = 0.65f * cursorAlpha),
                                blurRadius = 8f
                            )
                        )
                    )
                    append(" ●")
                    pop()
                }
            } else {
                formattedAnnotated
            }
            Column(
                modifier = Modifier.padding(start = 22.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
            ) {
                Text(
                    text = renderedText,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = VanieTextPrimary
                )
                Text(
                    text = messageTimeLabel(message),
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 2.dp),
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    color = VanieTextMuted.copy(alpha = 0.88f)
                )
            }
        }
    }
}

/**
 * User Liquid Glass Message Bubble with distinct royal sapphire-indigo surface,
 * subtle frosted blur depth (preserving exact shape & color), arrival sheen, and tail pointer.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserLiquidBubble(
    message: ChatMessage,
    isFreshMessage: Boolean = false,
    onClick: () -> Unit,
    onSwipeReply: () -> Unit,
    onLongPress: () -> Unit
) {
    val bubbleShape = remember { LiquidChatBubbleShape(isUser = true) }
    val sheenProgress = remember(message.id) { Animatable(if (isFreshMessage) 0f else -1f) }
    LaunchedEffect(message.id, isFreshMessage) {
        if (isFreshMessage) {
            sheenProgress.snapTo(0f)
            sheenProgress.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
            sheenProgress.snapTo(-1f)
        }
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 64.dp, max = 306.dp)
                .replySwipeGesture(message.id, onSwipeReply)
                .shadow(
                    elevation = 10.dp,
                    shape = bubbleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.48f),
                    spotColor = VaniePeriwinkleStart.copy(alpha = 0.32f)
                )
                .clip(bubbleShape)
                .border(
                    width = 1.5.dp,
                    brush = liquidGlassRimBrush(
                        specStart = Color.White.copy(alpha = 0.62f),
                        specMid = Color.Transparent,
                        specEnd = VanieUserBorderGlow.copy(alpha = 0.42f)
                    ),
                    shape = bubbleShape
                )
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongPress
                )
        ) {
            DarkBlurredGlassLayer(
                topTint = VanieUserGlassTop.copy(alpha = 0.66f),
                bottomTint = VanieUserGlassBottom.copy(alpha = 0.78f),
                glowTint = VaniePeriwinkleStart.copy(alpha = 0.26f),
                glowSecondaryTint = VanieMicBlueStart.copy(alpha = 0.14f),
                glowCenterFraction = Offset(0.88f, 0.0f),
                blurRadius = 14.dp,
                liquidFrostAlpha = 0.05f,
                shimmerSweepProgress = sheenProgress.value,
                ambientGlowAlpha = 0.14f
            )
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 22.dp, top = 11.dp, bottom = 8.dp)
            ) {
                if (!message.replyToText.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 7.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(32.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.8f))
                        )
                        Column(modifier = Modifier.padding(start = 7.dp)) {
                            Text(
                                text = if (message.replyToSender == "user") "You" else "VANIE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1
                            )
                            Text(
                                text = message.replyToText.orEmpty(),
                                fontSize = 10.sp,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    text = message.text,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = Color.White
                )
                Text(
                    text = messageTimeLabel(message),
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(top = 2.dp),
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    color = Color.White.copy(alpha = 0.76f)
                )
            }
        }
    }
}

/**
 * Rich animated thinking indicator with bouncing plasma orbs and liquid shimmer sweep.
 */
@Composable
private fun ThinkingLiquidBubble() {
    val liveProgress by VanieLiveControlBus.progress.collectAsState()
    val infiniteTransition = rememberInfiniteTransition(label = "thinkingMotion")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "thinkingWave"
    )
    val labelAlpha by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.98f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "thinkingLabelAlpha"
    )
    val shimmerSweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1900, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "thinkingShimmer"
    )

    val bubbleShape = remember { LiquidChatBubbleShape(isUser = false) }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .shadow(
                    elevation = 10.dp,
                    shape = bubbleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.45f),
                    spotColor = VanieNeonViolet.copy(alpha = 0.26f)
                )
                .clip(bubbleShape)
                .border(
                    width = 1.5.dp,
                    brush = liquidGlassRimBrush(
                        specStart = Color.White.copy(alpha = 0.60f),
                        specMid = Color.Transparent,
                        specEnd = VanieAiBorderGlow.copy(alpha = 0.36f)
                    ),
                    shape = bubbleShape
                )
        ) {
            DarkBlurredGlassLayer(
                topTint = VanieAiGlassTop.copy(alpha = 0.68f),
                bottomTint = VanieAiGlassBottom.copy(alpha = 0.80f),
                glowTint = VanieNeonViolet.copy(alpha = 0.20f),
                blurRadius = 14.dp,
                liquidFrostAlpha = 0.045f,
                shimmerSweepProgress = shimmerSweep,
                ambientGlowAlpha = 0.12f
            )
            Row(
                modifier = Modifier.padding(start = 22.dp, end = 18.dp, top = 13.dp, bottom = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                val statusLabel = if (liveProgress.active && liveProgress.totalSteps > 0) {
                    "Step ${liveProgress.stepIndex}/${liveProgress.totalSteps}: ${liveProgress.currentLabel}"
                } else {
                    "VANIE is thinking"
                }
                Text(
                    text = statusLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = VanieSoftLavender.copy(alpha = labelAlpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(2.dp))
                for (idx in 0 until 4) {
                    val osc = sin(wavePhase - idx * 0.75f)
                    val yOff = (-4.5f * osc).dp
                    val dotAlpha = (0.45f + 0.55f * ((osc + 1f) / 2f)).coerceIn(0.3f, 1f)
                    val dotScale = 0.78f + 0.34f * ((osc + 1f) / 2f)
                    Box(
                        modifier = Modifier
                            .offset(y = yOff)
                            .size(7.dp)
                            .graphicsLayer {
                                scaleX = dotScale
                                scaleY = dotScale
                            }
                            .clip(CircleShape)
                            .background(
                                if (idx % 2 == 0) VaniePeriwinkleStart.copy(alpha = dotAlpha)
                                else VanieNeonViolet.copy(alpha = dotAlpha)
                            )
                    )
                }
            }
        }
    }
}

private data class VanishingTokenGhost(
    val id: Long,
    val text: String,
    val xPx: Float,
    val yPx: Float,
    val startedAtMs: Long
)

private data class WordBloomHighlight(
    val id: Long,
    val rect: Rect,
    val startedAtMs: Long
)

/**
 * Floating Liquid-Glass Bottom Input Bar:
 * - Clean single-capsule layout (no floating chip strip above the bar)
 * - Smooth inline word appear & disappear animations directly inside the Ask VANIE input field
 * - Real-time multi-harmonic user waveform + distinct cyan/aqua live VANIE speaking waveform
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VanieBottomInputBar(
    modifier: Modifier = Modifier,
    value: String,
    isVoiceListening: Boolean,
    isContinuousVoiceActive: Boolean,
    voicePartialText: String,
    voiceRmsLevel: Float,
    isVanieSpeaking: Boolean,
    onValueChange: (String) -> Unit,
    onMicClick: () -> Unit,
    onStopVoiceSession: () -> Unit,
    onStopSpeaking: () -> Unit,
    replyTo: ChatMessage?,
    onCancelReply: () -> Unit,
    onSend: () -> Unit
) {
    val isTyping = value.isNotBlank()
    val voiceWaveActive = isVoiceListening || isVanieSpeaking || isContinuousVoiceActive
    var isKeystrokePulse by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val charSpawnTimes = remember { mutableStateMapOf<Int, Long>() }
    val vanishingGhosts = remember { mutableStateListOf<VanishingTokenGhost>() }
    val wordBlooms = remember { mutableStateListOf<WordBloomHighlight>() }
    var previousValue by remember { mutableStateOf(value) }
    var lastTextLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pendingWordBloomRange by remember { mutableStateOf<IntRange?>(null) }
    var nextFxId by remember { mutableLongStateOf(1L) }
    var animNowMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(value) {
        if (value.isNotEmpty()) {
            isKeystrokePulse = true
            delay(170L)
            isKeystrokePulse = false
        }
    }

    // Track exact inline word/character appear and disappear transitions inside the input field
    LaunchedEffect(value) {
        val oldVal = previousValue
        if (oldVal == value) return@LaunchedEffect
        val now = SystemClock.uptimeMillis()
        val prevLayout = lastTextLayout

        var prefix = 0
        val minLen = minOf(oldVal.length, value.length)
        while (prefix < minLen && oldVal[prefix] == value[prefix]) {
            prefix++
        }
        var oldEnd = oldVal.length
        var newEnd = value.length
        while (oldEnd > prefix && newEnd > prefix && oldVal[oldEnd - 1] == value[newEnd - 1]) {
            oldEnd--
            newEnd--
        }

        val removedCount = oldEnd - prefix
        val addedCount = newEnd - prefix

        // Shift existing character birth times cleanly across edits
        val delta = addedCount - removedCount
        if (charSpawnTimes.isNotEmpty()) {
            val shifted = mutableMapOf<Int, Long>()
            for ((idx, t) in charSpawnTimes) {
                when {
                    idx < prefix -> shifted[idx] = t
                    idx >= oldEnd -> {
                        val nextIdx = idx + delta
                        if (nextIdx in 0 until value.length) shifted[nextIdx] = t
                    }
                }
            }
            charSpawnTimes.clear()
            charSpawnTimes.putAll(shifted)
        }

        // Capture disappearing characters/words at exact layout coordinates inside the input bar
        if (removedCount > 0 && prevLayout != null) {
            val removedText = oldVal.substring(prefix, oldEnd)
            val isFullClearOrBulk = removedCount > 2 || value.isEmpty()
            if (isFullClearOrBulk) {
                // Split into word tokens so entire sentences dissolve gracefully word-by-word
                val wordRegex = Regex("\\S+")
                val matches = wordRegex.findAll(removedText).toList().takeLast(7)
                for (m in matches) {
                    val globalStart = (prefix + m.range.first).coerceIn(0, (oldVal.length - 1).coerceAtLeast(0))
                    val box = runCatching { prevLayout.getBoundingBox(globalStart) }.getOrNull()
                    if (box != null) {
                        vanishingGhosts.add(
                            VanishingTokenGhost(
                                id = nextFxId++,
                                text = m.value,
                                xPx = box.left,
                                yPx = box.top,
                                startedAtMs = now
                            )
                        )
                    }
                }
            } else {
                val safeCharIdx = prefix.coerceIn(0, (oldVal.length - 1).coerceAtLeast(0))
                val box = runCatching { prevLayout.getBoundingBox(safeCharIdx) }.getOrNull()
                if (box != null && removedText.isNotBlank()) {
                    vanishingGhosts.add(
                        VanishingTokenGhost(
                            id = nextFxId++,
                            text = removedText,
                            xPx = box.left,
                            yPx = box.top,
                            startedAtMs = now
                        )
                    )
                }
            }
            while (vanishingGhosts.size > 12) {
                vanishingGhosts.removeAt(0)
            }
        }

        // Mark appearing characters/words for soft luminous bloom inside the input bar
        if (addedCount > 0) {
            for (idx in prefix until newEnd) {
                charSpawnTimes[idx] = now
            }
            // Also detect word completion or fresh word entry for subtle inline shimmer
            val wordStart = (0 until prefix).reversed().firstOrNull { value[it].isWhitespace() }?.plus(1) ?: 0
            val wordEnd = (newEnd until value.length).firstOrNull { value[it].isWhitespace() } ?: newEnd
            if (wordEnd > wordStart && !value.substring(wordStart, wordEnd).isBlank()) {
                pendingWordBloomRange = wordStart until wordEnd
            }
        }

        animNowMs = now
        previousValue = value
    }

    val hasActiveInlineFx = charSpawnTimes.isNotEmpty() || vanishingGhosts.isNotEmpty() || wordBlooms.isNotEmpty()
    LaunchedEffect(hasActiveInlineFx) {
        if (!hasActiveInlineFx) return@LaunchedEffect
        while (charSpawnTimes.isNotEmpty() || vanishingGhosts.isNotEmpty() || wordBlooms.isNotEmpty()) {
            withFrameNanos {
                val now = SystemClock.uptimeMillis()
                animNowMs = now
                charSpawnTimes.entries.removeAll { now - it.value >= 240L }
                vanishingGhosts.removeAll { now - it.startedAtMs >= 230L }
                wordBlooms.removeAll { now - it.startedAtMs >= 260L }
            }
        }
    }

    val activeAnimFrameKey = if (charSpawnTimes.isEmpty()) 0L else animNowMs
    val inlineWordVisualTransformation = remember(value, activeAnimFrameKey) {
        VisualTransformation { text ->
            if (charSpawnTimes.isEmpty()) {
                TransformedText(text, OffsetMapping.Identity)
            } else {
                val now = animNowMs.takeIf { it > 0L } ?: SystemClock.uptimeMillis()
                val styled = buildAnnotatedString {
                    append(text.text)
                    for ((idx, bornAt) in charSpawnTimes) {
                        if (idx in 0 until text.length) {
                            val rawP = ((now - bornAt) / 240f).coerceIn(0f, 1f)
                            val eased = 1f - (1f - rawP) * (1f - rawP) * (1f - rawP)
                            val charColor = lerp(
                                VanieLavenderBeam.copy(alpha = 0.10f + 0.90f * eased),
                                Color.White,
                                eased
                            )
                            addStyle(
                                style = SpanStyle(
                                    color = charColor,
                                    shadow = if (eased < 0.95f) {
                                        Shadow(
                                            color = VaniePeriwinkleStart.copy(alpha = (1f - eased) * 0.72f),
                                            blurRadius = (1f - eased) * 14f
                                        )
                                    } else null
                                ),
                                start = idx,
                                end = idx + 1
                            )
                        }
                    }
                }
                TransformedText(styled, OffsetMapping.Identity)
            }
        }
    }

    val borderColor by animateColorAsState(
        targetValue = when {
            isVoiceListening -> Color(0xFFFB7185).copy(alpha = 0.86f)
            isVanieSpeaking -> Color(0xFF22D3EE).copy(alpha = 0.86f)
            isContinuousVoiceActive -> VanieLavenderBeam.copy(alpha = 0.78f)
            isKeystrokePulse -> VanieLavenderBeam.copy(alpha = 0.92f)
            isTyping -> VaniePeriwinkleStart.copy(alpha = 0.62f)
            else -> Color.White.copy(alpha = 0.15f)
        },
        animationSpec = tween(220),
        label = "inputBarBorder"
    )

    val cornerRadius by animateDpAsState(
        targetValue = if (voiceWaveActive) 26.dp else 30.dp,
        animationSpec = tween(220),
        label = "capsuleCorner"
    )

    val voiceTransition = rememberInfiniteTransition(label = "voiceSonar")
    val eqPhase by voiceTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "eqPhase"
    )
    val sonarProgress by voiceTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "sonarProgress"
    )
    val idlePromptBreath by voiceTransition.animateFloat(
        initialValue = 0.62f,
        targetValue = 0.94f,
        animationSpec = infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "askVanieBreath"
    )

    val capsuleShape = RoundedCornerShape(cornerRadius)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.38f to VanieVoidBlack.copy(alpha = 0.46f),
                        1.00f to VanieVoidBlack.copy(alpha = 0.82f)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (replyTo != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 5.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF101326).copy(alpha = 0.94f))
                    .border(1.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(16.dp))
                    .padding(start = 11.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(VaniePeriwinkleStart)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 9.dp, end = 6.dp)
                ) {
                    Text(
                        text = "Replying to ${if (replyTo.sender == "user") "you" else "VANIE"}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VaniePeriwinkleSoft,
                        maxLines = 1
                    )
                    Text(
                        text = replyTo.text,
                        fontSize = 11.sp,
                        color = VanieTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                MessageActionButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cancel reply",
                    selected = false,
                    onClick = onCancelReply
                )
            }
        }

        // Single Expanding Dark-Blurred Liquid Glass Capsule (clean, no extra strip above!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 14.dp,
                    shape = capsuleShape,
                    ambientColor = borderColor.copy(alpha = 0.18f),
                    spotColor = borderColor.copy(alpha = 0.12f)
                )
                .clip(capsuleShape)
                .border(
                    width = 1.5.dp,
                    brush = liquidGlassRimBrush(
                        specStart = Color.White.copy(alpha = if (isKeystrokePulse) 0.72f else 0.60f),
                        specMid = Color.Transparent,
                        specEnd = borderColor.copy(alpha = 0.38f)
                    ),
                    shape = capsuleShape
                )
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.82f,
                        stiffness = 380f
                    )
                )
        ) {
            DarkBlurredGlassLayer(
                topTint = Color(0xFF0C1022).copy(alpha = 0.72f),
                bottomTint = VanieInputSurface.copy(alpha = 0.84f),
                glowTint = when {
                    isVoiceListening -> Color(0xFF881337).copy(alpha = 0.28f)
                    isVanieSpeaking -> Color(0xFF0E4A6F).copy(alpha = 0.30f)
                    isContinuousVoiceActive -> VanieVioletCore.copy(alpha = 0.22f)
                    else -> VaniePeriwinkleStart.copy(alpha = 0.16f)
                },
                blurRadius = 14.dp,
                liquidFrostAlpha = 0.04f,
                ambientGlowAlpha = 0.12f
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                // Expanded Top Waveform Area inside the SAME bottom bar
                AnimatedVisibility(
                    visible = voiceWaveActive,
                    enter = fadeIn(tween(220)) + expandVertically(tween(240)),
                    exit = fadeOut(tween(160)) + shrinkVertically(tween(200))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 14.dp, top = 11.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .graphicsLayer {
                                            val pulse = 0.84f + 0.16f * abs(sin(eqPhase))
                                            scaleX = pulse
                                            scaleY = pulse
                                            alpha = pulse
                                        }
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isVoiceListening -> Color(0xFFFB7185)
                                                isVanieSpeaking -> Color(0xFF22D3EE)
                                                else -> VanieLavenderBeam
                                            }
                                        )
                                )
                                if (!isVoiceListening) {
                                    Text(
                                        text = if (isVanieSpeaking) "VANIE Speaking" else "Voice Live",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isVanieSpeaking) Color(0xFF67E8F9) else VaniePeriwinkleSoft,
                                        maxLines = 1
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isVanieSpeaking && !isContinuousVoiceActive) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color.White.copy(alpha = 0.08f))
                                            .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                                            .clickable(onClick = onStopSpeaking)
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Stop,
                                            contentDescription = "Stop speaking",
                                            tint = Color(0xFFBAE6FD),
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = "Stop",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }
                                if (isContinuousVoiceActive) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(0xFFF43F5E).copy(alpha = 0.12f))
                                            .border(0.65.dp, Color(0xFFFB7185).copy(alpha = 0.26f), RoundedCornerShape(999.dp))
                                            .clickable(onClick = onStopVoiceSession)
                                            .padding(horizontal = 7.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Stop,
                                            contentDescription = "Stop live voice chat",
                                            tint = Color(0xFFFDA4AF),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        VanieLiveAudioWaveCanvas(
                            phase = eqPhase,
                            rmsLevel = voiceRmsLevel,
                            isVoiceListening = isVoiceListening,
                            isVanieSpeaking = !isVoiceListening && isVanieSpeaking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        )
                    }
                }

                // Bottom Input + Live Transcription + Mic/Send Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        // Subtle inline word-arrival liquid shimmer layer inside the Ask VANIE box
                        if (wordBlooms.isNotEmpty()) {
                            val now = animNowMs.takeIf { it > 0L } ?: SystemClock.uptimeMillis()
                            Canvas(modifier = Modifier.matchParentSize()) {
                                for (bloom in wordBlooms) {
                                    val p = ((now - bloom.startedAtMs) / 260f).coerceIn(0f, 1f)
                                    val alpha = (1f - p) * 0.22f
                                    if (alpha > 0.01f) {
                                        drawRoundRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(
                                                    VaniePeriwinkleStart.copy(alpha = alpha * 0.5f),
                                                    VanieLavenderBeam.copy(alpha = alpha),
                                                    VaniePeriwinkleStart.copy(alpha = alpha * 0.4f)
                                                ),
                                                startX = bloom.rect.left,
                                                endX = bloom.rect.right
                                            ),
                                            topLeft = Offset(
                                                (bloom.rect.left - 3f).coerceAtLeast(0f),
                                                (bloom.rect.top - 1f).coerceAtLeast(0f)
                                            ),
                                            size = Size(
                                                (bloom.rect.width + 6f).coerceAtLeast(8f),
                                                (bloom.rect.height + 2f).coerceAtLeast(12f)
                                            ),
                                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                                        )
                                    }
                                }
                            }
                        }

                        // Animated input prompt (smooth fade + vertical drift + scale)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = value.isEmpty(),
                            enter = fadeIn(tween(220)) +
                                scaleIn(
                                    initialScale = 0.94f,
                                    transformOrigin = TransformOrigin(0f, 0.5f),
                                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f)
                                ) +
                                slideInVertically(initialOffsetY = { it / 4 }),
                            exit = fadeOut(tween(150)) +
                                scaleOut(
                                    targetScale = 0.95f,
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                ) +
                                slideOutVertically(targetOffsetY = { -it / 4 })
                        ) {
                            AnimatedContent(
                                targetState = when {
                                    isVoiceListening && voicePartialText.isNotBlank() -> voicePartialText
                                    isVoiceListening -> "Listening..."
                                    else -> "Ask VANIE"
                                },
                                transitionSpec = {
                                    (fadeIn(tween(200)) + slideInVertically { it / 4 } + scaleIn(initialScale = 0.96f)) togetherWith
                                        (fadeOut(tween(140)) + slideOutVertically { -it / 4 } + scaleOut(targetScale = 0.96f))
                                },
                                label = "inputPromptAnim"
                            ) { placeholderLabel ->
                                Text(
                                    text = placeholderLabel,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    color = if (isVoiceListening && voicePartialText.isNotBlank()) Color.White
                                    else VanieTextMuted.copy(alpha = idlePromptBreath),
                                    maxLines = if (isVoiceListening) 3 else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 21.sp,
                                color = Color.White
                            ),
                            visualTransformation = inlineWordVisualTransformation,
                            onTextLayout = { layoutResult ->
                                lastTextLayout = layoutResult
                                val pending = pendingWordBloomRange
                                if (pending != null && pending.last < layoutResult.layoutInput.text.length) {
                                    val firstBox = runCatching { layoutResult.getBoundingBox(pending.first) }.getOrNull()
                                    val lastBox = runCatching { layoutResult.getBoundingBox(pending.last) }.getOrNull()
                                    if (firstBox != null && lastBox != null && firstBox.top == lastBox.top) {
                                        wordBlooms.add(
                                            WordBloomHighlight(
                                                id = nextFxId++,
                                                rect = Rect(firstBox.left, firstBox.top, lastBox.right, lastBox.bottom),
                                                startedAtMs = SystemClock.uptimeMillis()
                                            )
                                        )
                                        while (wordBlooms.size > 6) wordBlooms.removeAt(0)
                                    }
                                    pendingWordBloomRange = null
                                }
                            },
                            cursorBrush = SolidColor(VaniePeriwinkleStart),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(onSend = { onSend() }),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Inline vanishing ghost animation for deleted/submitted words inside the Ask VANIE box
                        if (vanishingGhosts.isNotEmpty()) {
                            val now = animNowMs.takeIf { it > 0L } ?: SystemClock.uptimeMillis()
                            val driftPx = with(density) { 8.dp.toPx() }
                            Box(
                                modifier = Modifier.matchParentSize(),
                                contentAlignment = Alignment.TopStart
                            ) {
                                for (ghost in vanishingGhosts) {
                                    val rawP = ((now - ghost.startedAtMs) / 230f).coerceIn(0f, 1f)
                                    val eased = 1f - (1f - rawP) * (1f - rawP)
                                    val ghostAlpha = (1f - eased).coerceIn(0f, 1f)
                                    val ghostScale = 1f - 0.18f * eased
                                    val ghostDy = -driftPx * eased
                                    Text(
                                        text = ghost.text,
                                        fontSize = 15.sp,
                                        lineHeight = 21.sp,
                                        color = VanieSoftLavender.copy(alpha = ghostAlpha),
                                        maxLines = 1,
                                        modifier = Modifier
                                            .offset {
                                                IntOffset(
                                                    ghost.xPx.toInt(),
                                                    (ghost.yPx + ghostDy).toInt()
                                                )
                                            }
                                            .graphicsLayer {
                                                scaleX = ghostScale
                                                scaleY = ghostScale
                                                alpha = ghostAlpha
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                            }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Live Multi-Mode Voice Icon with Dynamic Sonar Rings + Real-Time Equalizer
                    val speakingCadence = if (isVanieSpeaking) {
                        (0.46f + 0.36f * abs(sin(eqPhase * 1.35f)) + voiceRmsLevel * 0.25f).coerceIn(0.32f, 1.0f)
                    } else 0f
                    val liveButtonBoost = when {
                        isVoiceListening -> (0.30f + voiceRmsLevel * 0.70f).coerceIn(0.30f, 1f)
                        isVanieSpeaking -> speakingCadence
                        isContinuousVoiceActive -> (0.28f + 0.16f * abs(sin(eqPhase * 0.7f))).coerceIn(0.24f, 0.48f)
                        else -> 0f
                    }
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVoiceListening || isVanieSpeaking || isContinuousVoiceActive) {
                            val ringColorPrimary = when {
                                isVoiceListening -> Color(0xFFFB7185)
                                isVanieSpeaking -> Color(0xFF22D3EE)
                                else -> VanieLavenderBeam
                            }
                            val ringColorSecondary = when {
                                isVoiceListening -> VanieNeonViolet
                                isVanieSpeaking -> Color(0xFF6366F1)
                                else -> VaniePeriwinkleStart
                            }
                            val ringExpand = 0.28f + liveButtonBoost * 0.28f
                            val ringScale1 = 0.92f + sonarProgress * ringExpand
                            val ringAlpha1 = ((1f - sonarProgress) * (if (isVoiceListening || isVanieSpeaking) 0.74f else 0.42f)).coerceIn(0f, 1f)
                            val ring2Phase = (sonarProgress + 0.5f) % 1f
                            val ringScale2 = 0.92f + ring2Phase * ringExpand
                            val ringAlpha2 = ((1f - ring2Phase) * (if (isVoiceListening || isVanieSpeaking) 0.54f else 0.28f)).coerceIn(0f, 1f)

                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .graphicsLayer {
                                        scaleX = ringScale1
                                        scaleY = ringScale1
                                        alpha = ringAlpha1
                                    }
                                    .border(1.6.dp, ringColorPrimary, CircleShape)
                            )
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .graphicsLayer {
                                        scaleX = ringScale2
                                        scaleY = ringScale2
                                        alpha = ringAlpha2
                                    }
                                    .border(1.5.dp, ringColorSecondary, CircleShape)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    brush = when {
                                        isVoiceListening -> Brush.linearGradient(listOf(Color(0xFFF43F5E), Color(0xFF9333EA)))
                                        isVanieSpeaking -> Brush.linearGradient(listOf(Color(0xFF06B6D4), Color(0xFF6366F1)))
                                        isContinuousVoiceActive -> Brush.linearGradient(listOf(VaniePeriwinkleStart, VanieVioletCore))
                                        else -> Brush.linearGradient(listOf(VanieMicBlueStart, VanieMicBlueEnd))
                                    }
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape)
                                .clickable(onClick = onMicClick),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                isVoiceListening -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        for (barIdx in 0 until 5) {
                                            val symmetry = if (barIdx == 2) 1.0f else if (barIdx == 1 || barIdx == 3) 0.85f else 0.65f
                                            val hFrac = (0.24f + 0.76f * liveButtonBoost * symmetry * abs(sin(eqPhase * 1.1f + barIdx * 0.85f)))
                                                .coerceIn(0.24f, 1f)
                                            Box(
                                                modifier = Modifier
                                                    .width(2.6.dp)
                                                    .height((19f * hFrac).dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color.White)
                                            )
                                        }
                                    }
                                }
                                isVanieSpeaking -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        for (barIdx in 0 until 5) {
                                            val crest = abs(sin(eqPhase * 1.6f - barIdx * 0.72f))
                                            val hFrac = (0.26f + 0.74f * liveButtonBoost * crest).coerceIn(0.24f, 1f)
                                            Box(
                                                modifier = Modifier
                                                    .width(2.6.dp)
                                                    .height((19f * hFrac).dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color(0xFFE0F2FE))
                                            )
                                        }
                                    }
                                }
                                isContinuousVoiceActive -> {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        for (barIdx in 0 until 4) {
                                            val hFrac = (0.30f + 0.55f * abs(sin(eqPhase * 0.8f + barIdx * 0.9f))).coerceIn(0.26f, 0.85f)
                                            Box(
                                                modifier = Modifier
                                                    .width(2.8.dp)
                                                    .height((14f * hFrac).dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(Color.White.copy(alpha = 0.90f))
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = "Voice Input",
                                        tint = Color.White,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }
                        }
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
    }
}

@Composable
private fun VanieLiveAudioWaveCanvas(
    phase: Float,
    rmsLevel: Float,
    isVoiceListening: Boolean,
    isVanieSpeaking: Boolean,
    modifier: Modifier = Modifier
) {
    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
        label = "waveRmsSpring"
    )

    Canvas(modifier = modifier) {
        val midY = size.height * 0.5f
        val maxAmp = size.height * 0.44f
        val tau = (2.0 * PI).toFloat()

        val energy = when {
            isVanieSpeaking -> {
                val cadence = 0.46f + 0.34f * abs(sin(phase * 1.45f)) * (0.70f + 0.30f * cos(phase * 0.75f))
                maxOf(cadence, 0.36f + smoothedRms * 0.60f).coerceIn(0.32f, 0.98f)
            }
            isVoiceListening -> {
                (0.16f + smoothedRms * 0.84f).coerceIn(0.16f, 1.0f)
            }
            else -> {
                (0.24f + 0.14f * abs(sin(phase * 0.85f))).coerceIn(0.20f, 0.42f)
            }
        }

        val primaryColors = when {
            isVanieSpeaking -> listOf(
                Color(0xFF06B6D4).copy(alpha = 0.12f),
                Color(0xFF22D3EE),
                Color(0xFF38BDF8),
                Color(0xFF818CF8),
                Color(0xFF22D3EE),
                Color(0xFF06B6D4).copy(alpha = 0.12f)
            )
            isVoiceListening -> listOf(
                Color(0xFFF43F5E).copy(alpha = 0.12f),
                Color(0xFFFB7185),
                Color(0xFFEC4899),
                VanieNeonViolet,
                Color(0xFFFB7185),
                Color(0xFFF43F5E).copy(alpha = 0.12f)
            )
            else -> listOf(
                VaniePeriwinkleStart.copy(alpha = 0.10f),
                VaniePeriwinkleStart,
                VanieLavenderBeam,
                VaniePeriwinkleStart.copy(alpha = 0.10f)
            )
        }
        val primaryBrush = Brush.horizontalGradient(colors = primaryColors)

        val secondaryColor = when {
            isVanieSpeaking -> Color(0xFF67E8F9).copy(alpha = 0.44f)
            isVoiceListening -> Color(0xFFF9A8D4).copy(alpha = 0.46f)
            else -> VanieLavenderBeam.copy(alpha = 0.34f)
        }
        val haloColor = when {
            isVanieSpeaking -> Color(0xFF22D3EE).copy(alpha = 0.20f)
            isVoiceListening -> Color(0xFFF43F5E).copy(alpha = 0.20f)
            else -> VaniePeriwinkleStart.copy(alpha = 0.14f)
        }
        val fillColor = when {
            isVanieSpeaking -> Color(0xFF0EA5E9).copy(alpha = 0.14f)
            isVoiceListening -> Color(0xFFEC4899).copy(alpha = 0.14f)
            else -> VaniePeriwinkleStart.copy(alpha = 0.08f)
        }

        // Center micro-bars inside the wave create punchy tactile reaction to every syllable
        val barCount = if (isVanieSpeaking) 22 else 28
        val stepW = size.width / (barCount + 1)
        for (idx in 1..barCount) {
            val frac = idx.toFloat() / (barCount + 1)
            val env = sin(PI.toFloat() * frac).let { it * it }
            val harmonic = if (isVanieSpeaking) {
                abs(sin(tau * frac * 2.5f - phase * 1.8f)) * 0.65f +
                    abs(cos(tau * frac * 4.0f + phase * 1.1f)) * 0.35f
            } else {
                abs(sin(tau * frac * 3.2f - phase * 2.1f)) * 0.60f +
                    abs(sin(tau * frac * 6.0f + phase * 1.4f)) * 0.40f
            }
            val barHalfH = (maxAmp * 0.72f * energy * env * (0.30f + 0.70f * harmonic)).coerceAtLeast(1.5f)
            val cx = idx * stepW
            val barColor = if (isVanieSpeaking) {
                Color(0xFF38BDF8).copy(alpha = (0.28f * env * energy + 0.10f).coerceIn(0.10f, 0.45f))
            } else if (isVoiceListening) {
                Color(0xFFFB7185).copy(alpha = (0.30f * env * energy + 0.10f).coerceIn(0.10f, 0.48f))
            } else {
                VaniePeriwinkleSoft.copy(alpha = 0.18f * env)
            }
            drawLine(
                color = barColor,
                start = Offset(cx, midY - barHalfH),
                end = Offset(cx, midY + barHalfH),
                strokeWidth = 2.0.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        val samples = 72
        val waveA = Path()
        val waveB = Path()
        val ribbonFill = Path()
        val waveAPoints = ArrayList<Offset>(samples + 1)
        val waveBPoints = ArrayList<Offset>(samples + 1)
        val lowerPts = ArrayList<Offset>(samples + 1)

        for (i in 0..samples) {
            val frac = i.toFloat() / samples
            val x = size.width * frac
            val envelope = sin(PI.toFloat() * frac).let { it * it }
            val a = if (isVanieSpeaking) {
                sin(tau * frac * 2.2f - phase * 2.0f) * 0.62f +
                    sin(tau * frac * 4.4f + phase * 1.3f) * 0.38f
            } else {
                sin(tau * frac * 2.8f - phase * 2.3f) * 0.64f +
                    sin(tau * frac * 5.6f + phase * 1.1f) * 0.36f
            }
            val b = cos(tau * frac * 3.1f + phase * 1.6f) * 0.58f +
                sin(tau * frac * 1.8f - phase * 2.0f) * 0.42f

            val yA = midY + a * maxAmp * energy * envelope
            val yB = midY + b * maxAmp * (energy * 0.78f) * envelope
            val yMirror = midY - a * maxAmp * energy * envelope * 0.85f
            waveAPoints.add(Offset(x, yA))
            waveBPoints.add(Offset(x, yB))
            lowerPts.add(Offset(x, yMirror))

            if (i == 0) {
                ribbonFill.moveTo(x, yA)
            } else {
                ribbonFill.lineTo(x, yA)
            }
        }

        fun buildSmoothWave(path: Path, points: List<Offset>) {
            path.moveTo(points.first().x, points.first().y)
            for (index in 1 until points.size) {
                val previous = points[index - 1]
                val current = points[index]
                val midpointX = (previous.x + current.x) * 0.5f
                val midpointY = (previous.y + current.y) * 0.5f
                path.quadraticBezierTo(previous.x, previous.y, midpointX, midpointY)
            }
            val last = points.last()
            path.lineTo(last.x, last.y)
        }

        buildSmoothWave(waveA, waveAPoints)
        buildSmoothWave(waveB, waveBPoints)

        for (i in samples downTo 0) {
            val pt = lowerPts[i]
            ribbonFill.lineTo(pt.x, pt.y)
        }
        ribbonFill.close()

        // Baseline hairline
        drawLine(
            color = Color.White.copy(alpha = 0.08f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 0.7.dp.toPx()
        )
        drawPath(path = ribbonFill, color = fillColor)
        drawPath(
            path = waveA,
            color = haloColor,
            style = Stroke(width = 5.4.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = waveB,
            color = secondaryColor,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = waveA,
            brush = primaryBrush,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF020206, widthDp = 390, heightDp = 844)
@Composable
private fun VanieChatEmptyPreview() {
    VANIETheme {
        ChatScreen(
            messages = emptyList(),
            isThinking = false,
            userProfile = VanieUserProfile(name = "Aayush"),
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
            userProfile = VanieUserProfile(name = "Aayush"),
            onSendMessage = {}
        )
    }
}
