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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vanie.ai.ui.components.VanieEmblemLogo
import com.vanie.ai.ui.components.VanieNeuralGridBackground
import com.vanie.ai.ui.components.VanieSendIcon
import com.vanie.ai.ui.theme.VANIETheme
import com.vanie.ai.ui.theme.VanieBorderSubtle
import com.vanie.ai.ui.theme.VanieBorderUser
import com.vanie.ai.ui.theme.VanieElectricPurple
import com.vanie.ai.ui.theme.VanieIndigoGlass
import com.vanie.ai.ui.theme.VanieInputSurface
import com.vanie.ai.ui.theme.VanieLavenderBeam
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
import com.vanie.ai.util.VanieHaptics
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

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    isThinking: Boolean,
    onSendMessage: (String) -> Unit
) {
    var textState by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val animatedMessageIds = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(messages.size, isThinking) {
        val totalItems = messages.size + 1 + (if (isThinking) 1 else 0)
        if (totalItems > 1) {
            listState.animateScrollToItem(index = totalItems - 1)
        }
    }

    fun copyToClipboard(text: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        VanieHaptics.performClick(context)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("VANIE Message", text))
        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
    }

    fun submitCurrentText() {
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
        // Full-bleed Image 1 Architectural Grid + Glowing Purple Nodes + Neural Strands
        VanieNeuralGridBackground(modifier = Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // Minimalist Floating Header showing Redesigned VANIE Logo
            VanieTopHeader()

            // Pure Single-Page Chat Message Stream
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "vanie_hero_crest") {
                    VanieHeroCrest()
                }

                items(
                    items = messages,
                    key = { it.id }
                ) { msg ->
                    val isUser = msg.sender == "user"
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(tween(240)) + slideInVertically(
                            initialOffsetY = { it / 4 },
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                        )
                    ) {
                        if (isUser) {
                            UserCapsuleBubble(
                                message = msg,
                                onLongPress = { copyToClipboard(msg.text) }
                            )
                        } else {
                            VanieCapsuleBubble(
                                message = msg,
                                hasAnimated = !msg.animateTyping || animatedMessageIds.containsKey(msg.id),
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

            // Bottom Floating Input Capsule with Image 3 Send Button
            VanieInputCapsule(
                value = textState,
                onValueChange = { next ->
                    if (next.length > textState.length) {
                        VanieHaptics.performModePulse(context)
                    }
                    textState = next
                },
                onSend = { submitCurrentText() }
            )
        }
    }
}

@Composable
private fun VanieTopHeader() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        VanieVoidBlack.copy(alpha = 0.96f),
                        VanieVoidBlack.copy(alpha = 0.78f),
                        Color.Transparent
                    )
                )
            )
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VanieEmblemLogo(
                modifier = Modifier.size(32.dp),
                strokeScale = 4.0f,
                showHalo = true
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "VANIE",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp,
                color = Color.White
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(VanieVioletCore.copy(alpha = 0.16f))
                .border(1.dp, VanieNeonViolet.copy(alpha = 0.38f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "AI",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = VanieLavenderBeam
            )
        }
    }
}

@Composable
private fun VanieHeroCrest() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VanieEmblemLogo(
            modifier = Modifier.size(64.dp),
            strokeScale = 3.5f,
            showHalo = true,
            pulseGlow = true
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Neural Intelligence.",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            letterSpacing = (-0.2).sp,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "Engineered for You.",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = VanieNeonViolet,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * VANIE AI Message Capsule (Image 2 style):
 * Dark obsidian glass capsule with redesigned VANIE Logo on the left,
 * glowing white-violet vertical laser slit divider + sparkles,
 * and volumetric purple light cone illuminating the AI response on the right.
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

    LaunchedEffect(message.id, message.text) {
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
                .background(VanieObsidian.copy(alpha = 0.90f))
                .drawWithCache {
                    val beamX = 52.dp.toPx()
                    val centerY = size.height / 2f
                    val glowSpan = 22.dp.toPx()
                    val coneRadius = (size.width - beamX).coerceAtLeast(120.dp.toPx()) * 0.95f

                    onDrawBehind {
                        // Volumetric purple light cone radiating rightward from the vertical laser slit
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
                                        VanieNeonViolet.copy(alpha = 0.42f),
                                        VanieVioletCore.copy(alpha = 0.22f),
                                        VanieElectricPurple.copy(alpha = 0.07f),
                                        Color.Transparent
                                    ),
                                    center = Offset(beamX, centerY),
                                    radius = coneRadius
                                ),
                                radius = coneRadius,
                                center = Offset(beamX, centerY)
                            )
                        }

                        // Soft wide vertical aura around the laser slit
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    VanieNeonViolet.copy(alpha = 0.34f),
                                    Color.White.copy(alpha = 0.30f),
                                    VanieNeonViolet.copy(alpha = 0.42f),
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

                        // Subtle micro-sparkles near the laser beam (Image 2 signature detail)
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
                            VanieBorderSubtle,
                            VanieNeonViolet.copy(alpha = 0.56f),
                            VanieBorderSubtle.copy(alpha = 0.40f)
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
            // Left Compartment: Redesigned VANIE Logo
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

            // Right Compartment: Message illuminated by volumetric violet beam
            Column(
                modifier = Modifier
                    .padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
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
 * User Message Capsule (Mirrored Image 2 style):
 * Right-aligned midnight-indigo glass capsule with periwinkle volumetric light cone,
 * vertical glowing white-periwinkle laser beam slit, and clean YOU badge on the right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UserCapsuleBubble(
    message: ChatMessage,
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
                .background(VanieIndigoGlass.copy(alpha = 0.92f))
                .drawWithCache {
                    val badgeW = 48.dp.toPx()
                    val beamX = size.width - badgeW
                    val centerY = size.height / 2f
                    val glowSpan = 20.dp.toPx()
                    val coneRadius = beamX.coerceAtLeast(110.dp.toPx()) * 0.95f

                    onDrawBehind {
                        // Volumetric periwinkle-indigo light cone radiating leftward from beam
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

                        // Soft horizontal glow around vertical beam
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

                        // Crisp glowing vertical white-periwinkle laser beam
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
                            VanieBorderUser.copy(alpha = 0.42f),
                            VaniePeriwinkleStart.copy(alpha = 0.58f),
                            VanieBorderUser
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
            // Left Compartment: User Message Text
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

            // Right Compartment: Minimal YOU Badge
            Box(
                modifier = Modifier
                    .width(46.dp)
                    .fillMaxHeight()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "YOU",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.0.sp,
                    color = VaniePeriwinkleSoft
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
                .background(VanieObsidian.copy(alpha = 0.90f))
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
                .border(1.dp, VanieBorderSubtle, capsuleShape)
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

@Composable
private fun VanieInputCapsule(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit
) {
    val canSend = value.isNotBlank()
    val borderColor by animateColorAsState(
        targetValue = if (canSend) VanieNeonViolet.copy(alpha = 0.72f) else VanieBorderSubtle,
        animationSpec = tween(220),
        label = "inputBorder"
    )
    val sendScale by animateFloatAsState(
        targetValue = if (canSend) 1.0f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "sendScale"
    )

    val capsuleShape = RoundedCornerShape(30.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        VanieVoidBlack.copy(alpha = 0.90f),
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
                .background(VanieInputSurface.copy(alpha = 0.95f))
                .drawWithCache {
                    val glowCenter = Offset(size.width - 28.dp.toPx(), size.height / 2f)
                    onDrawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    VanieVioletCore.copy(alpha = if (canSend) 0.34f else 0.16f),
                                    Color.Transparent
                                ),
                                center = glowCenter,
                                radius = 78.dp.toPx()
                            ),
                            radius = 78.dp.toPx(),
                            center = glowCenter
                        )
                    }
                }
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
                        text = "Ask VANIE anything...",
                        fontSize = 15.sp,
                        color = VanieTextMuted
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
                    cursorBrush = SolidColor(VanieNeonViolet),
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

            // Image 3 Send Button
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .scale(sendScale)
                    .clip(CircleShape)
                    .background(
                        brush = if (canSend) {
                            Brush.linearGradient(
                                colors = listOf(VanieNeonViolet, VanieVioletCore)
                            )
                        } else {
                            Brush.linearGradient(
                                colors = listOf(Color(0xFF171428), Color(0xFF110F1E))
                            )
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (canSend) VanieSoftLavender.copy(alpha = 0.45f) else VanieBorderSubtle,
                        shape = CircleShape
                    )
                    .clickable(enabled = canSend) { onSend() },
                contentAlignment = Alignment.Center
            ) {
                VanieSendIcon(
                    modifier = Modifier
                        .size(22.dp)
                        .offset(x = 1.dp),
                    tint = if (canSend) Color.White else Color.White.copy(alpha = 0.42f)
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050508, widthDp = 390, heightDp = 844)
@Composable
private fun VanieChatScreenPreview() {
    VANIETheme {
        ChatScreen(
            messages = listOf(
                ChatMessage(
                    id = "1",
                    sender = "vanie",
                    text = "Hello! Main VANIE hoon. Aap mujhse kuch bhi puchh sakte hain."
                ),
                ChatMessage(
                    id = "2",
                    sender = "user",
                    text = "Explain quantum computing in two crisp lines."
                ),
                ChatMessage(
                    id = "3",
                    sender = "vanie",
                    text = "Quantum computers use qubits in superposition of 0 and 1 simultaneously, letting entanglement solve complex optimization and simulation problems rapidly."
                )
            ),
            isThinking = true,
            onSendMessage = {}
        )
    }
}
