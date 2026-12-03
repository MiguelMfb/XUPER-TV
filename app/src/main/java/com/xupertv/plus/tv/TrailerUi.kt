package com.xupertv.plus.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.*
import androidx.compose.ui.zIndex

@OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
@Composable
internal fun TrailerOverlay(c: NativeTvController, television: Boolean) {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val id = c.trailerId
    val requests = remember { List(4) { FocusRequester() } }
    val first = requests[0]
    var focused by remember { mutableIntStateOf(0) }
    var browser by remember(id) { mutableStateOf<TrailerSurface?>(null) }
    BackHandler { c.trailerId = "" }
    Box(
        Modifier.fillMaxSize()
            .zIndex(100f)
            .testTag("trailer-overlay")
            .background(Color.Black)
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (
                    television &&
                        event.type == KeyEventType.KeyDown &&
                        event.key in
                            listOf(
                                Key.DirectionLeft,
                                Key.DirectionRight,
                                Key.DirectionUp,
                                Key.DirectionDown,
                            )
                ) {
                    val next =
                        when (event.key) {
                            Key.DirectionLeft -> (focused - 1).coerceAtLeast(0)
                            Key.DirectionRight -> (focused + 1).coerceAtMost(3)
                            else -> focused
                        }
                    runCatching { requests[next].requestFocus() }
                    true
                } else false
            }
    ) {
        key(id) {
            AndroidView(
                modifier = Modifier.fillMaxSize().focusProperties { canFocus = false },
                factory = { context -> TrailerSurface(context, id).also { browser = it } },
                onRelease = { it.dispose() },
            )
        }
        FlowRow(
            Modifier.align(Alignment.TopStart)
                .padding(16.dp)
                .background(Color(0xD90A0A0D), RoundedCornerShape(28.dp))
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrailerControl(
                "Volver",
                television,
                Modifier.focusRequester(requests[0]).onFocusChanged {
                    if (it.isFocused) focused = 0
                },
            ) {
                c.trailerId = ""
            }
            TrailerControl(
                "Pausa / reproducir",
                television,
                Modifier.focusRequester(requests[1]).onFocusChanged {
                    if (it.isFocused) focused = 1
                },
            ) {
                browser?.command("toggle()")
            }
            TrailerControl(
                "−10 s",
                television,
                Modifier.focusRequester(requests[2]).onFocusChanged {
                    if (it.isFocused) focused = 2
                },
            ) {
                browser?.command("seek(-10)")
            }
            TrailerControl(
                "+10 s",
                television,
                Modifier.focusRequester(requests[3]).onFocusChanged {
                    if (it.isFocused) focused = 3
                },
            ) {
                browser?.command("seek(10)")
            }
        }
        LaunchedEffect(id) {
            if (television) {
                withFrameNanos {}
                kotlinx.coroutines.delay(150)
                runCatching { first.requestFocus() }
            }
        }
        DisposableEffect(lifecycle) {
            val observer =
                androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                        browser?.pause()
                    } else if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME)
                        browser?.resume()
                }
            lifecycle.addObserver(observer)
            onDispose { lifecycle.removeObserver(observer) }
        }
    }
}

@Composable
private fun TrailerControl(
    label: String,
    television: Boolean,
    modifier: Modifier = Modifier,
    action: () -> Unit,
) {
    if (!television) {
        OutlinedButton(
            onClick = action,
            modifier = modifier,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.2.dp, XuperColors.BorderStrong),
            colors =
                ButtonDefaults.outlinedButtonColors(
                    containerColor = XuperColors.Surface,
                    contentColor = Color.White,
                ),
        ) {
            Text(label, color = Color.White)
        }
        return
    }
    androidx.tv.material3.Button(
        onClick = action,
        modifier = modifier,
        shape = androidx.tv.material3.ButtonDefaults.shape(RoundedCornerShape(22.dp)),
        border =
            androidx.tv.material3.ButtonDefaults.border(
                border = androidx.tv.material3.Border(BorderStroke(1.2.dp, XuperColors.BorderSubtle)),
                focusedBorder =
                    androidx.tv.material3.Border(BorderStroke(2.5.dp, Color.White)),
            ),
        colors =
            androidx.tv.material3.ButtonDefaults.colors(
                containerColor = XuperColors.Surface,
                contentColor = Color.White,
                focusedContainerColor = XuperColors.Accent,
                focusedContentColor = Color.White,
            ),
        scale = androidx.tv.material3.ButtonDefaults.scale(focusedScale = 1.04f),
    ) {
        Text(label, color = Color.White)
    }
}
