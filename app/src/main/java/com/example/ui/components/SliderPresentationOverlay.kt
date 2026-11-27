package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CoralDelete
import com.example.ui.theme.EmeraldKeep
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class DemoSwipeOutcome {
    NONE,
    TRASHED_LEFT,
    KEPT_RIGHT
}

@Composable
fun SliderPresentationOverlay(
    isReplay: Boolean,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val scope = rememberCoroutineScope()
    val offsetX = remember { Animatable(0f) }
    var autoLoopEnabled by remember { mutableStateOf(true) }
    var isDragging by remember { mutableStateOf(false) }
    var isActionAnimating by remember { mutableStateOf(false) }
    var lastOutcome by remember { mutableStateOf(DemoSwipeOutcome.NONE) }
    var stageWidthPx by remember { mutableStateOf(720f) }

    val triggerThreshold = (stageWidthPx * 0.28f).coerceAtLeast(80f)

    // Smooth looping preview demonstrating Left (Delete) and Right (Keep) swipes
    LaunchedEffect(autoLoopEnabled, isDragging, isActionAnimating, triggerThreshold) {
        if (!autoLoopEnabled || isDragging || isActionAnimating) return@LaunchedEffect
        val previewShift = triggerThreshold * 0.92f
        delay(450)
        while (autoLoopEnabled && !isDragging && !isActionAnimating) {
            // Left demo: Move to Trash
            offsetX.animateTo(
                targetValue = -previewShift,
                animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
            )
            delay(850)
            offsetX.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            delay(320)

            // Right demo: Keep in Gallery
            offsetX.animateTo(
                targetValue = previewShift,
                animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
            )
            delay(850)
            offsetX.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            delay(500)
        }
    }

    // Resume gentle loop shortly after manual test completes
    LaunchedEffect(lastOutcome, autoLoopEnabled) {
        if (lastOutcome != DemoSwipeOutcome.NONE && !autoLoopEnabled) {
            delay(2800)
            if (!isDragging && !isActionAnimating) {
                lastOutcome = DemoSwipeOutcome.NONE
                autoLoopEnabled = true
            }
        }
    }

    fun triggerInteractiveDemoSwipe(toRight: Boolean) {
        if (isActionAnimating) return
        scope.launch {
            autoLoopEnabled = false
            isActionAnimating = true
            val direction = if (toRight) 1f else -1f
            offsetX.animateTo(
                targetValue = direction * stageWidthPx * 1.15f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
            lastOutcome = if (toRight) DemoSwipeOutcome.KEPT_RIGHT else DemoSwipeOutcome.TRASHED_LEFT
            delay(550)
            offsetX.snapTo(-direction * 24f)
            offsetX.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            isActionAnimating = false
        }
    }

    val dragProgress = (offsetX.value / triggerThreshold).coerceIn(-1f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("slider_presentation_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Swipe,
                                contentDescription = null,
                                tint = EmeraldKeep,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Así funciona el Slider",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Prueba deslizar a la izquierda o derecha",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("slider_intro_skip_button")
                ) {
                    Text("Saltar")
                }
            }

            // Middle Interactive Stage + Direction Summary (Scroll-safe for compact screens)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Live Feedback Banner synced with card tilt or manual swipe result
                val activeStatus = when {
                    dragProgress < -0.15f || lastOutcome == DemoSwipeOutcome.TRASHED_LEFT -> DemoSwipeOutcome.TRASHED_LEFT
                    dragProgress > 0.15f || lastOutcome == DemoSwipeOutcome.KEPT_RIGHT -> DemoSwipeOutcome.KEPT_RIGHT
                    else -> DemoSwipeOutcome.NONE
                }

                Surface(
                    color = when (activeStatus) {
                        DemoSwipeOutcome.TRASHED_LEFT -> CoralDelete.copy(alpha = 0.14f)
                        DemoSwipeOutcome.KEPT_RIGHT -> EmeraldKeep.copy(alpha = 0.14f)
                        DemoSwipeOutcome.NONE -> MaterialTheme.colorScheme.surfaceContainer
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = when (activeStatus) {
                                DemoSwipeOutcome.TRASHED_LEFT -> CoralDelete
                                DemoSwipeOutcome.KEPT_RIGHT -> EmeraldKeep
                                DemoSwipeOutcome.NONE -> MaterialTheme.colorScheme.outlineVariant
                            },
                            shape = RoundedCornerShape(14.dp)
                        )
                        .testTag("slider_intro_feedback_banner")
                ) {
                    AnimatedContent(
                        targetState = activeStatus,
                        label = "slider_demo_status"
                    ) { status ->
                        val (statusIcon, statusText, statusColor) = when (status) {
                            DemoSwipeOutcome.TRASHED_LEFT -> Triple(
                                Icons.Rounded.DeleteOutline,
                                "Izquierda: envía a Papelera (30 días para restaurar)",
                                CoralDelete
                            )
                            DemoSwipeOutcome.KEPT_RIGHT -> Triple(
                                Icons.Rounded.Check,
                                "Derecha: conserva la foto y avanza a la siguiente",
                                EmeraldKeep
                            )
                            DemoSwipeOutcome.NONE -> Triple(
                                Icons.Rounded.Swipe,
                                "Arrastra la tarjeta o pulsa una dirección para probar",
                                MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = statusIcon,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (status == DemoSwipeOutcome.NONE) MaterialTheme.colorScheme.onSurface else statusColor
                            )
                        }
                    }
                }

                // Interactive Swipeable Card Stage
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val density = LocalDensity.current
                    val measuredPx = with(density) { maxWidth.toPx() }
                    LaunchedEffect(measuredPx) {
                        if (measuredPx > 0f) stageWidthPx = measuredPx
                    }

                    // Back Ghost Card for Depth
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    )

                    // Foreground Animated & Draggable Card
                    val rotationDeg = dragProgress * 11f
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp)
                            .offset {
                                IntOffset(
                                    offsetX.value.roundToInt(),
                                    (abs(offsetX.value) * 0.06f).roundToInt()
                                )
                            }
                            .graphicsLayer { rotationZ = rotationDeg }
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 2.dp,
                                color = when {
                                    dragProgress > 0.14f -> EmeraldKeep
                                    dragProgress < -0.14f -> CoralDelete
                                    else -> MaterialTheme.colorScheme.outline
                                },
                                shape = RoundedCornerShape(24.dp)
                            )
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = {
                                        autoLoopEnabled = false
                                        isDragging = true
                                    },
                                    onDragEnd = {
                                        isDragging = false
                                        when {
                                            offsetX.value > triggerThreshold -> triggerInteractiveDemoSwipe(toRight = true)
                                            offsetX.value < -triggerThreshold -> triggerInteractiveDemoSwipe(toRight = false)
                                            else -> {
                                                scope.launch {
                                                    offsetX.animateTo(
                                                        0f,
                                                        spring(
                                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                                            stiffness = Spring.StiffnessMediumLow
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        isDragging = false
                                        scope.launch { offsetX.animateTo(0f, spring()) }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        scope.launch {
                                            offsetX.snapTo(offsetX.value + dragAmount.x)
                                        }
                                    }
                                )
                            }
                            .testTag("slider_intro_demo_card")
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_vault_hero_banner),
                            contentDescription = "Tarjeta de demostración del Slider",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Keep Stamp (Swiping Right)
                        if (dragProgress > 0.08f) {
                            Surface(
                                color = EmeraldKeep.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(16.dp)
                                    .alpha(dragProgress.coerceIn(0f, 1f))
                                    .border(2.dp, EmeraldKeep, RoundedCornerShape(12.dp))
                            ) {
                                Text(
                                    text = "CONSERVAR",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldKeep,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        // Trash Stamp (Swiping Left)
                        if (dragProgress < -0.08f) {
                            Surface(
                                color = CoralDelete.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(16.dp)
                                    .alpha((-dragProgress).coerceIn(0f, 1f))
                                    .border(2.dp, CoralDelete, RoundedCornerShape(12.dp))
                            ) {
                                Text(
                                    text = "ELIMINAR",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = CoralDelete,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }

                        // Sample Card Metadata Footer
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))
                                    )
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ejemplo_vacaciones.jpg",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    color = EmeraldKeep.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "4.20 MB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldKeep,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = Color(0xFFB4B4C2),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "DCIM/Camera · Foto de demostración",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFD0D0DC)
                                )
                            }
                        }
                    }
                }

                // 1-Tap Touch Demo Buttons (Left Trash / Right Keep)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { triggerInteractiveDemoSwipe(toRight = false) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralDelete),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("slider_intro_try_left_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Probar Izq.", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { triggerInteractiveDemoSwipe(toRight = true) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldKeep),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("slider_intro_try_right_button")
                    ) {
                        Text("Probar Der.", maxLines = 1)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }

                // Concise Left vs Right Explanation Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, CoralDelete.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "← Izquierda",
                                style = MaterialTheme.typography.titleSmall,
                                color = CoralDelete,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Mueve a Papelera con 30 días para restaurar.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(1.dp, EmeraldKeep.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Derecha →",
                                style = MaterialTheme.typography.titleSmall,
                                color = EmeraldKeep,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Conserva en tu galería mensual y sigue.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = "Tip: El botón Slider siempre está abajo en tu Galería. También puedes deshacer al instante.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Primary Bottom CTA
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("slider_intro_start_button")
            ) {
                Text(
                    text = if (isReplay) "Entendido" else "Empezar",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
