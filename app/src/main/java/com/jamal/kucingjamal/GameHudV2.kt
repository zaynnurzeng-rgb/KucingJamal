package com.jamal.kucingjamal

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun loadTomUiPng(context: Context, fileName: String): ImageBitmap? = runCatching {
    context.assets.open("tom/ui/$fileName").use { stream ->
        BitmapFactory.decodeStream(stream)?.asImageBitmap()
    }
}.getOrNull()

@Composable
fun FloatingTopHud(
    mood: Int,
    hunger: Int,
    memoryCount: Int,
    onOpenMemory: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val moodIconFile = when {
        mood >= 65 -> "full_star_happy.png"
        mood >= 30 -> "full_star_neutral.png"
        else -> "full_star_sad.png"
    }
    val moodBmp = remember(moodIconFile) { loadTomUiPng(context, moodIconFile) }
    val foodBmp = remember { loadTomUiPng(context, "cake.png") }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Kapsul Status Mood & Kenyang melayang di kiri atas
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .shadow(6.dp, RoundedCornerShape(50))
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.88f))
                .border(2.dp, GamePalette.CreamDark, RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            MiniPngStatGauge(
                bitmap = moodBmp,
                value = mood,
                barColor = GamePalette.Red,
                contentDesc = "Mood"
            )
            MiniPngStatGauge(
                bitmap = foodBmp,
                value = hunger,
                barColor = GamePalette.Orange,
                contentDesc = "Kenyang"
            )
        }

        // Tombol Utilitas melayang di kanan atas (Memori & Option)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                GameVectorCircleButton(
                    icon = Icons.Filled.Psychology,
                    bgColor = if (memoryCount > 0) GamePalette.Purple else GamePalette.Teal,
                    shadowColor = if (memoryCount > 0) GamePalette.PurpleShadow else GamePalette.TealShadow,
                    contentDescription = "Memori Jamal",
                    size = 42.dp,
                    iconSize = 20.dp,
                    onClick = onOpenMemory
                )
                if (memoryCount > 0) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 2.dp, y = (-2).dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(GamePalette.Orange)
                            .border(1.5.dp, Color.White, CircleShape)
                    ) {
                        Text(
                            text = memoryCount.coerceAtMost(99).toString(),
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
            GameVectorCircleButton(
                icon = Icons.Filled.Settings,
                bgColor = GamePalette.Teal,
                shadowColor = GamePalette.TealShadow,
                contentDescription = "Option",
                size = 42.dp,
                iconSize = 20.dp,
                onClick = onOpenSettings
            )
        }
    }
}

@Composable
private fun MiniPngStatGauge(
    bitmap: ImageBitmap?,
    value: Int,
    barColor: Color,
    contentDesc: String
) {
    val safeVal = value.coerceIn(0, 100)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDesc,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(5.dp))
        }
        Column {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(GamePalette.TrackBg)
                    .border(1.dp, GamePalette.CreamDark, RoundedCornerShape(50))
                    .padding(1.5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(safeVal / 100f)
                        .clip(RoundedCornerShape(50))
                        .background(barColor)
                )
            }
            Text(
                text = "$safeVal%",
                color = GamePalette.TextBrown,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 10.sp
            )
        }
    }
}

@Composable
fun JamalPopUpSpeechBubble(
    visible: Boolean,
    text: String,
    isBusy: Boolean,
    isSpeaking: Boolean,
    onBubbleClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onDismissPopup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val stopBmp = remember { loadTomUiPng(context, "button_rec_stop.png") }
    val closeBmp = remember { loadTomUiPng(context, "button_close_normal.png") }

    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(
            initialScale = 0.72f,
            transformOrigin = TransformOrigin(0.5f, 1.0f),
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        ) + fadeIn(tween(160)),
        exit = scaleOut(
            targetScale = 0.80f,
            transformOrigin = TransformOrigin(0.5f, 1.0f),
            animationSpec = tween(180)
        ) + fadeOut(tween(160)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = 190.dp, max = 330.dp)
                    .shadow(10.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(GamePalette.TealShadow)
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White.copy(alpha = 0.97f))
                    .border(2.5.dp, GamePalette.Teal, RoundedCornerShape(24.dp))
                    .clickable { onBubbleClick() }
                    .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            color = GamePalette.Teal,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = text,
                        color = GamePalette.TextBrown,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 18.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSpeaking && stopBmp != null) {
                        Image(
                            bitmap = stopBmp,
                            contentDescription = "Stop Bicara",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { onStopSpeaking() }
                        )
                    } else if (!isBusy && closeBmp != null) {
                        Image(
                            bitmap = closeBmp,
                            contentDescription = "Tutup Pop-up",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable { onDismissPopup() }
                        )
                    }
                }
            }

            // Ekor balon komik menunjuk tepat ke arah kepala Jamal
            Canvas(
                modifier = Modifier
                    .width(24.dp)
                    .height(12.dp)
                    .offset(y = (-2).dp)
            ) {
                val fillPath = Path().apply {
                    moveTo(2f, 0f)
                    lineTo(size.width / 2f, size.height)
                    lineTo(size.width - 2f, 0f)
                    close()
                }
                drawPath(fillPath, color = Color.White.copy(alpha = 0.97f))

                val borderPath = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width / 2f, size.height)
                    lineTo(size.width, 0f)
                }
                drawPath(
                    path = borderPath,
                    color = GamePalette.Teal,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f)
                )
            }
        }
    }
}

data class PngActionItem(
    val pngFile: String,
    val label: String,
    val bgColor: Color,
    val shadowColor: Color,
    val onClick: () -> Unit
)

@Composable
fun PngActionStrip(
    actions: List<PngActionItem>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.24f))
            .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        actions.forEach { item ->
            val bmp = remember(item.pngFile) { loadTomUiPng(context, item.pngFile) }
            if (bmp != null) {
                GameImageCircleButton(
                    bitmap = bmp,
                    bgColor = item.bgColor,
                    shadowColor = item.shadowColor,
                    contentDescription = item.label,
                    size = 44.dp,
                    onClick = item.onClick
                )
            }
        }
    }
}

@Composable
fun TalkingBottomDock(
    isListening: Boolean,
    isMimicRecording: Boolean,
    onFotoPrClick: () -> Unit,
    onTirukanClick: () -> Unit,
    onMicClick: () -> Unit,
    onChatClick: () -> Unit,
    onQuizClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fotoBmp = remember { loadTomUiPng(context, "recorder_menu_button_icon_gallery_large.png") }
    val replayBmp = remember { loadTomUiPng(context, "replay.png") }
    val stopBmp = remember { loadTomUiPng(context, "button_rec_stop.png") }
    val mailBmp = remember { loadTomUiPng(context, "recorder_menu_button_icon_mail.png") }
    val starBmp = remember { loadTomUiPng(context, "full_star.png") }

    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micScale"
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .height(98.dp)
    ) {
        // Tray Dock Melayang di bagian bawah
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(68.dp)
                .shadow(10.dp, RoundedCornerShape(34.dp))
                .clip(RoundedCornerShape(34.dp))
                .background(GamePalette.CreamDark)
                .padding(bottom = 4.dp)
                .clip(RoundedCornerShape(34.dp))
                .background(GamePalette.Cream.copy(alpha = 0.96f))
                .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(34.dp))
                .padding(horizontal = 8.dp)
        ) {
            // Sisi Kiri Dock: Foto PR & Tirukan
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                DockPngSlot(
                    bitmap = fotoBmp,
                    label = "Foto PR",
                    bgColor = GamePalette.Blue,
                    shadowColor = GamePalette.BlueShadow,
                    onClick = onFotoPrClick
                )
                DockPngSlot(
                    bitmap = if (isMimicRecording) stopBmp else replayBmp,
                    label = if (isMimicRecording) "Stop" else "Tirukan",
                    bgColor = if (isMimicRecording) GamePalette.Red else GamePalette.Purple,
                    shadowColor = if (isMimicRecording) GamePalette.RedShadow else GamePalette.PurpleShadow,
                    onClick = onTirukanClick
                )
            }

            // Ruang kosong di tengah untuk tombol Mikrofon yang menonjol
            Spacer(Modifier.width(88.dp))

            // Sisi Kanan Dock: Chat & Kuis
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                DockPngSlot(
                    bitmap = mailBmp,
                    label = "Chat",
                    bgColor = GamePalette.Orange,
                    shadowColor = GamePalette.OrangeShadow,
                    onClick = onChatClick
                )
                DockPngSlot(
                    bitmap = starBmp,
                    label = "Kuis",
                    bgColor = Color(0xFFFFB300),
                    shadowColor = Color(0xFFC68400),
                    onClick = onQuizClick
                )
            }
        }

        // Tombol Mikrofon Besar Menonjol di Tengah Bawah khas game Talking
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(84.dp)
            ) {
                if (isListening) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .graphicsLayer {
                                scaleX = pulseScale
                                scaleY = pulseScale
                                alpha = pulseAlpha
                            }
                            .clip(CircleShape)
                            .background(GamePalette.Red)
                    )
                }

                val micTop = if (isListening) Color(0xFFFF6B5B) else Color(0xFF8BE23E)
                val micBot = if (isListening) GamePalette.Red else GamePalette.GreenBtn
                val micShadow = if (isListening) GamePalette.RedShadow else GamePalette.GreenBtnShadow

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp)
                        .shadow(12.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(micShadow)
                        .padding(bottom = 5.dp)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(micTop, micBot)))
                        .clickable { onMicClick() }
                ) {
                    // Kilau glossy atas khas tombol game 3D
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 5.dp)
                            .width(36.dp)
                            .height(14.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.30f))
                    )
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Ngobrol",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            Text(
                text = if (isListening) "Dengerin..." else "Ngobrol",
                color = GamePalette.TextBrown,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.offset(y = (-4).dp)
            )
        }
    }
}

@Composable
private fun DockPngSlot(
    bitmap: ImageBitmap?,
    label: String,
    bgColor: Color,
    shadowColor: Color,
    buttonSize: Dp = 42.dp,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(buttonSize)
                .clip(CircleShape)
                .background(shadowColor)
                .padding(bottom = 3.dp)
                .clip(CircleShape)
                .background(bgColor)
                .border(2.dp, Color.White.copy(alpha = 0.8f), CircleShape)
                .padding(6.dp)
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = GamePalette.TextBrown,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}
