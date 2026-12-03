package com.xupertv.plus.tv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Clean native Compose launch splash screen for XUPER TV.
 * Animates smoothly while the local catalog and portal initialize in parallel.
 */
@Composable
internal fun XuperSplashScreen(
    statusMessage: String,
    canFinish: Boolean,
    onFinished: () -> Unit,
) {
    var minElapsed by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val alphaAnim = remember { Animatable(0f) }
    val scaleAnim = remember { Animatable(0.90f) }

    fun finishOnce() {
        if (!finished) {
            finished = true
            onFinished()
        }
    }

    LaunchedEffect(Unit) {
        launch { alphaAnim.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
        launch { scaleAnim.animateTo(1f, tween(550, easing = FastOutSlowInEasing)) }
        delay(1100L)
        minElapsed = true
    }

    LaunchedEffect(minElapsed, canFinish) {
        if (minElapsed && canFinish) {
            finishOnce()
        }
    }

    LaunchedEffect(Unit) {
        delay(4500L)
        finishOnce()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(460.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            XuperColors.Accent.copy(alpha = 0.26f * alphaAnim.value),
                            XuperColors.AccentCyan.copy(alpha = 0.10f * alphaAnim.value),
                            Color.Transparent,
                        )
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.graphicsLayer {
                alpha = alphaAnim.value
                scaleX = scaleAnim.value
                scaleY = scaleAnim.value
            },
        ) {
            XuperBrandMark(compact = false)
            Text(
                text = "TV EN VIVO · PELÍCULAS · SERIES · PARTIDOS",
                color = XuperColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 2.sp,
            )
        }

        if (!canFinish && statusMessage.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x990B0D16))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(
                    statusMessage,
                    color = XuperColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
