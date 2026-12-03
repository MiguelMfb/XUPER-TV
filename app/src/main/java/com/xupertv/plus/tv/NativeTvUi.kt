@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.xupertv.plus.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Root TV Compose entry point (keeps signature expected by NativeTvController and UI tests). */
@Composable
internal fun NativeNookApp(c: NativeTvController) {
    androidx.compose.material3.MaterialTheme(
        colorScheme =
            androidx.compose.material3.darkColorScheme(
                primary = XuperColors.Accent,
                onPrimary = Color.White,
                background = XuperColors.BgDeep,
                surface = XuperColors.Surface,
                onSurface = Color.White,
                onBackground = Color.White,
                onSurfaceVariant = XuperColors.TextSecondary,
                error = XuperColors.Danger,
            )
    ) {
        MaterialTheme(
            colorScheme =
                darkColorScheme(
                    primary = XuperColors.Accent,
                    onPrimary = Color.White,
                    background = XuperColors.BgDeep,
                    surface = XuperColors.Surface,
                    onSurface = Color.White,
                    onBackground = Color.White,
                    error = XuperColors.Danger,
                )
        ) {
            CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides Color.White,
                androidx.tv.material3.LocalContentColor provides Color.White,
            ) {
                val pages = rememberSaveableStateHolder()
                Box(Modifier.fillMaxSize()) {
                    if (c.player == null && !c.previewVisible && !c.multiActive) {
                        Box(Modifier.fillMaxSize().background(XuperBrushes.RootBackdrop))
                    }
                    if (c.player == null) {
                        when (c.route) {
                            "boot" -> LoadingView("Iniciando XUPER TV…")
                            "loading" -> LoadingErrorView(c)
                            "profiles" -> ProfilesView(c)
                            "welcome" -> WelcomeView(c)
                            "detail" -> DetailView(c)
                            else -> pages.SaveableStateProvider("browse") { BrowseView(c) }
                        }
                    } else {
                        PlayerView(c)
                    }

                    if (c.trailerId.isNotEmpty()) {
                        TrailerOverlay(c, true)
                    }

                    if (c.busy) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 70.dp, end = 28.dp)
                                .clip(CircleShape)
                                .background(XuperColors.BgElevated.copy(alpha = 0.94f))
                                .border(1.dp, XuperColors.BorderSubtle, CircleShape)
                                .padding(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = XuperColors.AccentGlow,
                                strokeWidth = 2.5.dp,
                            )
                        }
                    }

                    val message = c.notice
                    if (message.isNotEmpty()) {
                        LaunchedEffect(message) {
                            delay(3400)
                            if (c.notice == message) c.notice = ""
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 26.dp)
                                .widthIn(max = 560.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(XuperColors.BgElevated.copy(alpha = 0.96f))
                                .border(1.5.dp, XuperColors.AccentGlow, RoundedCornerShape(16.dp))
                                .padding(horizontal = 22.dp, vertical = 12.dp)
                        ) {
                            Text(
                                message,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (c.modal.isNotEmpty()) {
                        TvModalHost(c)
                    }

                    if (c.splashIntroActive && c.player == null) {
                        XuperSplashScreen(
                            statusMessage = c.catalogMessage.ifBlank { "Preparando XUPER TV…" },
                            canFinish = c.route != "boot" && c.route != "loading",
                            onFinished = { c.splashIntroActive = false },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingView(message: String) {
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.88f) }
    val barProgress = remember { Animatable(0.15f) }
    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        launch { logoScale.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        launch { barProgress.animateTo(0.92f, tween(1100, easing = FastOutSlowInEasing)) }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(XuperColors.BgDeep),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle electric blue glow behind the brand mark
        Box(
            Modifier
                .size(460.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            XuperColors.Accent.copy(alpha = 0.24f * logoAlpha.value),
                            Color.Transparent,
                        )
                    )
                )
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier =
                Modifier.graphicsLayer {
                    alpha = logoAlpha.value
                    scaleX = logoScale.value
                    scaleY = logoScale.value
                },
        ) {
            XuperBrandMark()
            Box(
                Modifier
                    .width(220.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(barProgress.value)
                        .fillMaxHeight()
                        .background(XuperBrushes.FocusGlow)
                )
            }
            Text(
                message,
                color = XuperColors.TextSecondary,
                fontSize = 13.sp,
                letterSpacing = 0.4.sp,
            )
        }
    }
}

@Composable
private fun LoadingErrorView(c: NativeTvController) {
    if (c.catalogError.isEmpty()) {
        LoadingView(c.catalogMessage.ifBlank { "Preparando biblioteca…" })
        return
    }
    val retryFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { retryFocus.requestFocus() } }
    Box(Modifier.fillMaxSize().padding(48.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(XuperColors.BgElevated)
                    .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(22.dp))
                    .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            XuperBrandMark()
            Text(
                c.catalogError,
                color = XuperColors.Danger,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvAction(
                    "Reintentar",
                    primary = true,
                    modifier = Modifier.focusRequester(retryFocus),
                ) { c.finishStartup(retry = true) }
                TvAction("Usar datos guardados") { c.finishStartup(offline = true) }
            }
        }
    }
}

/** High-contrast 10-foot TV pill button with clear focused, selected, primary and danger states. */
@Composable
private fun TvAction(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    primary: Boolean = false,
    danger: Boolean = false,
    icon: String? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val container =
        when {
            danger -> Color(0xFF3E101E)
            primary -> XuperColors.Accent
            selected -> XuperColors.SelectedTint
            else -> XuperColors.GlassSurface
        }
    val focusedContainer =
        when {
            danger -> XuperColors.Danger
            primary -> Color(0xFF1F5EFF)
            else -> XuperColors.Accent
        }
    val borderCol =
        when {
            danger -> XuperColors.Danger.copy(alpha = 0.72f)
            primary || selected -> XuperColors.AccentGlow
            else -> XuperColors.BorderSubtle
        }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 42.dp).onFocusChanged { focused = it.isFocused },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        shape = ButtonDefaults.shape(RoundedCornerShape(14.dp)),
        colors =
            ButtonDefaults.colors(
                containerColor = container,
                contentColor = XuperColors.TextPrimary,
                focusedContainerColor = focusedContainer,
                focusedContentColor = Color.White,
            ),
        border =
            ButtonDefaults.border(
                border = Border(BorderStroke(1.2.dp, borderCol), shape = RoundedCornerShape(14.dp)),
                focusedBorder =
                    Border(
                        BorderStroke(2.5.dp, XuperColors.AccentGlow),
                        shape = RoundedCornerShape(14.dp),
                    ),
            ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
    ) {
        if (icon != null) {
            XuperIcon(icon, Color.White, size = 16.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            label,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
            fontWeight = if (primary || selected || focused) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

@Composable
private fun TvField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    numeric: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onAction: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, color = XuperColors.TextSecondary, fontSize = 13.sp) },
        singleLine = true,
        visualTransformation =
            if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType =
                    when {
                        secret && numeric -> KeyboardType.NumberPassword
                        numeric -> KeyboardType.Number
                        secret -> KeyboardType.Password
                        else -> KeyboardType.Text
                    },
                imeAction = imeAction,
            ),
        keyboardActions =
            KeyboardActions(
                onDone = { onAction() },
                onSearch = { onAction() },
                onGo = { onAction() },
            ),
        shape = RoundedCornerShape(14.dp),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = XuperColors.AccentGlow,
                unfocusedBorderColor = XuperColors.BorderSubtle,
                focusedTextColor = XuperColors.TextPrimary,
                unfocusedTextColor = XuperColors.TextPrimary,
                focusedContainerColor = XuperColors.Surface,
                unfocusedContainerColor = XuperColors.Surface,
                cursorColor = XuperColors.AccentGlow,
            ),
        modifier = modifier.fillMaxWidth(),
    )
}

/* =========================== TOP NAVIGATION BAR =========================== */

@Composable
private fun TvNav(
    c: NativeTvController,
    modifier: Modifier = Modifier,
    transparent: Boolean = false,
    onMoveDown: (() -> Unit)? = null,
) {
    val entries = remember {
        listOf(
            "home" to "Inicio",
            "sports" to "Partidos",
            "movie" to "Películas",
            "series" to "Series",
            "live" to "TV en vivo",
            "favorites" to "Mi lista",
            "search" to "Buscar",
            "more" to "Más",
        )
    }
    val secondaryTabs = remember { setOf("history", "random", "recordings", "downloads", "settings") }
    val moreButtonFocus = remember { FocusRequester() }
    val requests = remember { List(entries.size) { FocusRequester() } }
    val activeProfile =
        remember(c.prefs) {
            val id = c.prefs.optString("profileId")
            c.prefs.optJSONArray("profiles").objects().find { it.optString("id") == id }
        }
    val profileName = activeProfile?.optString("name").orEmpty().ifBlank { "Principal" }
    val profileAvatar = activeProfile?.optInt("avatar", 0) ?: 0

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(58.dp)
                .background(if (transparent) XuperBrushes.NavBar else XuperBrushes.NavBar)
                .padding(horizontal = 28.dp)
                .testTag("tv-navigation"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        XuperBrandMark(compact = true)
        Spacer(Modifier.width(8.dp))
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            itemsIndexed(entries, key = { _, item -> item.first }) { idx, (key, label) ->
                val isSelected =
                    when {
                        c.route == "detail" -> false
                        key == "more" -> c.tab == "more" || c.tab in secondaryTabs
                        else -> c.tab == key
                    }
                var tabFocused by remember { mutableStateOf(false) }
                val btnMod =
                    (if (key == "more") Modifier.focusRequester(moreButtonFocus)
                    else Modifier.focusRequester(requests[idx]))
                        .onFocusChanged { tabFocused = it.isFocused }
                        .onPreviewKeyEvent { ev ->
                            if (
                                onMoveDown != null &&
                                    ev.type == KeyEventType.KeyDown &&
                                    ev.key == Key.DirectionDown
                            ) {
                                onMoveDown()
                                true
                            } else false
                        }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Button(
                        onClick = {
                            when (key) {
                                "more" -> c.navigate("more")
                                "search" -> c.search("all")
                                else -> c.navigate(key)
                            }
                        },
                        modifier = btnMod.height(34.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        shape = ButtonDefaults.shape(RoundedCornerShape(999.dp)),
                        colors =
                            ButtonDefaults.colors(
                                containerColor =
                                    if (isSelected) XuperColors.GlassSurface.copy(alpha = 0.55f)
                                    else Color.Transparent,
                                contentColor = XuperColors.TextPrimary,
                                focusedContainerColor = XuperColors.Accent,
                                focusedContentColor = Color.White,
                            ),
                        border =
                            ButtonDefaults.border(
                                border = Border.None,
                                focusedBorder =
                                    Border(BorderStroke(2.dp, XuperColors.AccentGlow), shape = RoundedCornerShape(999.dp)),
                            ),
                        scale = ButtonDefaults.scale(focusedScale = 1.05f),
                    ) {
                        val tabTint = if (isSelected || tabFocused) XuperColors.TextPrimary else XuperColors.TextSecondary
                        XuperIcon(key, if (isSelected && !tabFocused) XuperColors.AccentGlow else tabTint, size = 14.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            label,
                            color = tabTint,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected || tabFocused) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    // Discreet luminous Electric Blue active indicator
                    Box(
                        Modifier
                            .width(if (isSelected) 28.dp else 0.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(XuperBrushes.FocusGlow)
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XuperAvatar(profileAvatar, profileName, size = 30.dp)
            Text(
                profileName,
                color = XuperColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/* =========================== MINIMALIST 2-COLUMN "MÁS" HUB =========================== */

private data class MoreHubItem(
    val key: String,
    val icon: String,
    val title: String,
    val detailTitle: String,
    val subtitle: String,
    val cta: String,
    val meta: String = "",
    val highlight: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
private fun MoreHubView(c: NativeTvController) {
    val activeProfile =
        remember(c.prefs) {
            val id = c.prefs.optString("profileId")
            c.prefs.optJSONArray("profiles").objects().find { it.optString("id") == id }
        }
    val profileName = activeProfile?.optString("name").orEmpty().ifBlank { "Principal" }
    val profileAvatar = activeProfile?.optInt("avatar", 0) ?: 0
    val historyCount = remember(c.prefs) { c.history().size }
    val favCount = remember(c.prefs) { c.favorites().size }
    val recCount = c.records.size
    val firstFocus = remember { FocusRequester() }

    val menuItems =
        remember(historyCount, favCount, recCount, profileName) {
            listOf(
                MoreHubItem(
                    key = "history",
                    icon = "history",
                    title = "Continuar viendo",
                    detailTitle = "Continuar viendo",
                    subtitle = "Retoma tus películas y episodios exactamente donde los dejaste.",
                    cta = "Abrir historial",
                    meta = if (historyCount > 0) "$historyCount títulos en curso" else "Sin títulos empezados",
                    onClick = { c.navigate("history") },
                ),
                MoreHubItem(
                    key = "favorites",
                    icon = "favorites",
                    title = "Mi lista",
                    detailTitle = "Mi lista personal",
                    subtitle = "Accede rápido a tus canales, películas y series guardados.",
                    cta = "Ver Mi lista",
                    meta = "$favCount títulos guardados",
                    onClick = { c.navigate("favorites") },
                ),
                MoreHubItem(
                    key = "multi",
                    icon = "live",
                    title = "Multipantalla",
                    detailTitle = "Multipantalla (2 canales en vivo)",
                    subtitle = "Mira dos canales en vivo lado a lado en grande sin superposición y cambia el audio con un toque.",
                    cta = "Abrir Multipantalla",
                    meta = "Hasta 2 canales simultáneos",
                    onClick = { c.openMultiScreen() },
                ),
                MoreHubItem(
                    key = "random",
                    icon = "random",
                    title = "Series al azar",
                    detailTitle = "Series al azar",
                    subtitle = "Elige tus series favoritas y reproduce un episodio aleatorio al instante.",
                    cta = "Ir a Series al azar",
                    meta = "Exclusivo para series",
                    onClick = { c.navigate("random") },
                ),
                MoreHubItem(
                    key = "recordings",
                    icon = "recordings",
                    title = "Grabaciones",
                    detailTitle = "Grabaciones de TV en vivo",
                    subtitle = "Reproduce o elimina las grabaciones MP4 guardadas en este televisor.",
                    cta = "Ver grabaciones",
                    meta = "$recCount grabaciones locales",
                    onClick = { c.navigate("recordings") },
                ),
                MoreHubItem(
                    key = "downloads",
                    icon = "downloads",
                    title = "Descargas",
                    detailTitle = "Descargas sin conexión",
                    subtitle = "Consulta el progreso de tus películas y capítulos descargados.",
                    cta = "Ver descargas",
                    meta = "Almacenamiento local",
                    onClick = { c.navigate("downloads") },
                ),
                MoreHubItem(
                    key = "profiles",
                    icon = "profiles",
                    title = "Perfiles",
                    detailTitle = "Perfiles y control de acceso",
                    subtitle = "Cambia de perfil activo, personaliza avatares o protege el acceso con PIN.",
                    cta = "Administrar perfiles",
                    meta = "Perfil activo: $profileName",
                    onClick = {
                        c.task {
                            c.stopPreview()
                            c.route = "profiles"
                        }
                    },
                ),
                MoreHubItem(
                    key = "settings",
                    icon = "settings",
                    title = "Ajustes",
                    detailTitle = "Ajustes del sistema",
                    subtitle = "Motor de vídeo, búfer, subtítulos, control parental, red y recarga de biblioteca.",
                    cta = "Abrir ajustes",
                    meta = "XUPER TV Android TV",
                    onClick = { c.navigate("settings") },
                ),
            )
        }

    var focusedKey by remember { mutableStateOf(menuItems.first().key) }
    val activeItem = menuItems.find { it.key == focusedKey } ?: menuItems.first()

    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { firstFocus.requestFocus() }
    }

    Row(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp, vertical = 18.dp)
                .testTag("tv-more-hub"),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        // LEFT COLUMN: Clean Apple TV / Netflix vertical menu
        Column(
            modifier =
                Modifier
                    .width(310.dp)
                    .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                XuperAvatar(profileAvatar, profileName, size = 40.dp)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(profileName, color = XuperColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("XUPER TV v${BuildConfig.VERSION_NAME}", color = XuperColors.TextMuted, fontSize = 11.sp)
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                itemsIndexed(menuItems, key = { _, item -> item.key }) { idx, item ->
                    var isFocused by remember { mutableStateOf(false) }
                    val isCurrent = focusedKey == item.key
                    Button(
                        onClick = item.onClick,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .let { if (idx == 0) it.focusRequester(firstFocus) else it }
                                .onFocusChanged {
                                    isFocused = it.isFocused
                                    if (it.isFocused) focusedKey = item.key
                                },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                        colors =
                            ButtonDefaults.colors(
                                containerColor =
                                    when {
                                        item.highlight -> XuperColors.SelectedTint
                                        isCurrent -> Color.White.copy(alpha = 0.08f)
                                        else -> Color.Transparent
                                    },
                                contentColor = Color.White,
                                focusedContainerColor = XuperColors.Accent,
                                focusedContentColor = Color.White,
                            ),
                        border =
                            ButtonDefaults.border(
                                border = Border.None,
                                focusedBorder = Border(BorderStroke(2.dp, XuperColors.AccentGlow), shape = RoundedCornerShape(12.dp)),
                            ),
                        scale = ButtonDefaults.scale(focusedScale = 1.02f),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            XuperIcon(
                                item.icon,
                                if (isFocused || item.highlight) Color.White else XuperColors.TextSecondary,
                                size = 18.dp,
                            )
                            Text(
                                item.title,
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = if (isFocused || isCurrent) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (item.highlight) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White))
                            }
                        }
                    }
                }
            }
        }

        // RIGHT COLUMN: Spacious minimalist context preview stage
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(XuperBrushes.DialogSurface)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
                    .padding(40.dp),
        ) {
            Column(
                modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.88f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(XuperColors.Accent.copy(alpha = 0.18f))
                        .border(1.dp, XuperColors.Accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    XuperIcon(activeItem.icon, XuperColors.AccentGlow, size = 26.dp)
                }
                if (activeItem.meta.isNotBlank()) {
                    Text(
                        activeItem.meta.uppercase(Locale.ROOT),
                        color = XuperColors.AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                    )
                }
                Text(
                    activeItem.detailTitle,
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 36.sp,
                )
                Text(
                    activeItem.subtitle,
                    color = XuperColors.TextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvAction(activeItem.cta, primary = true) { activeItem.onClick() }
                    if (activeItem.key == "settings") {
                        TvAction("Recargar biblioteca") { c.reloadLibrary() }
                    }
                }
            }
        }
    }
}

/* =========================== 2-CHANNEL MULTISCREEN VIEW (TV) =========================== */

@Composable
private fun MultiScreenView(c: NativeTvController) {
    var pickingSlot by remember { mutableStateOf<Int?>(null) }
    var pickerQuery by remember { mutableStateOf("") }
    val audioBtn0Focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        c.ensureCatalog("live")
        withFrameNanos {}
        c.multiSlot0?.let { c.tuneMultiSlot(0, it) }
        c.multiSlot1?.let { c.tuneMultiSlot(1, it) }
        runCatching { audioBtn0Focus.requestFocus() }
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("tv-multiscreen"),
    ) {
        // TOP HUGE DUAL-SCREEN VIDEO STAGE (Max 2 channels side-by-side, zero overlap!)
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(0 to c.multiSlot0, 1 to c.multiSlot1).forEach { (slotIdx, item) ->
                val isAudible = c.multiAudioSlot == slotIdx
                val slotState = if (slotIdx == 0) c.multiSlot0State else c.multiSlot1State
                var slotFocused by remember { mutableStateOf(false) }

                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (slotState == "playing") Color.Transparent else Color(0xFF0A0A0D))
                            .border(
                                width = if (slotFocused) 3.dp else if (isAudible) 2.5.dp else 1.2.dp,
                                color =
                                    when {
                                        slotFocused -> Color.White
                                        isAudible -> XuperColors.Accent
                                        else -> Color.White.copy(alpha = 0.20f)
                                    },
                                shape = RoundedCornerShape(14.dp),
                            )
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                val rectJson =
                                    json(
                                        "x" to b.left.toInt(),
                                        "y" to b.top.toInt(),
                                        "width" to b.width.toInt(),
                                        "height" to b.height.toInt(),
                                        "viewportWidth" to c.host.root.width.coerceAtLeast(1),
                                        "viewportHeight" to c.host.root.height.coerceAtLeast(1),
                                    )
                                c.updateMultiSlotRect(slotIdx, rectJson)
                            }
                            .onFocusChanged { slotFocused = it.isFocused }
                            .clickable {
                                if (item == null) pickingSlot = slotIdx
                                else if (!isAudible) c.selectMultiAudio(slotIdx)
                                else pickingSlot = slotIdx
                            }
                            .focusable(),
                ) {
                    if (slotState != "playing") {
                        Column(
                            Modifier.align(Alignment.Center).padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (item == null) {
                                Text("Pantalla ${slotIdx + 1}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("Pulsa OK para elegir un canal en vivo", color = XuperColors.TextSecondary, fontSize = 13.sp)
                            } else if (slotState == "error") {
                                Text("No se pudo abrir ${item.name}", color = XuperColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                TvAction("Reintentar", primary = true) { c.tuneMultiSlot(slotIdx, item) }
                            } else {
                                CircularProgressIndicator(Modifier.size(22.dp), color = XuperColors.Accent, strokeWidth = 2.5.dp)
                                Text("Sintonizando ${item.name}…", color = Color.White, fontSize = 13.sp)
                            }
                        }
                    }

                    // Minimalist top status pill (never covers center video)
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .background(XuperBrushes.HudTop)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (isAudible) XuperColors.Accent else Color(0xCC1C1C26))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    if (isAudible) "PANTALLA ${slotIdx + 1} · AUDIO ACTIVO" else "PANTALLA ${slotIdx + 1} · SILENCIO",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                            if (item != null) {
                                Text(
                                    item.name,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (slotFocused) {
                            Text(
                                if (isAudible) "OK: Cambiar canal" else "OK: Activar audio",
                                color = XuperColors.AccentCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        // BOTTOM CLEAN CONTROL DOCK (Easy 1-click Audio Switch & Channel Selection)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xF00A0A0D))
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TvAction(
                "Audio: Pantalla 1",
                selected = c.multiAudioSlot == 0,
                primary = c.multiAudioSlot == 0,
                modifier = Modifier.focusRequester(audioBtn0Focus),
            ) { c.selectMultiAudio(0) }
            TvAction(
                "Audio: Pantalla 2",
                selected = c.multiAudioSlot == 1,
                primary = c.multiAudioSlot == 1,
            ) { c.selectMultiAudio(1) }
            Spacer(Modifier.width(6.dp))
            TvAction("Canal 1") { pickerQuery = ""; pickingSlot = 0 }
            TvAction("Canal 2") { pickerQuery = ""; pickingSlot = 1 }
            TvAction("Intercambiar") { c.swapMultiSlots() }
            Spacer(Modifier.weight(1f))
            val activeChan = if (c.multiAudioSlot == 0) c.multiSlot0 else c.multiSlot1
            if (activeChan != null) {
                TvAction("Ver en grande") {
                    c.multiActive = false
                    c.play(activeChan)
                }
            }
            TvAction("Salir", danger = true) { c.exitMultiScreen("live") }
        }
    }

    // Channel Picker Dialog for Slot 1 or Slot 2
    pickingSlot?.let { targetSlot ->
        val pickerFocus = remember { FocusRequester() }
        val needle = remember(pickerQuery) { normalized(pickerQuery.trim()) }
        val channels =
            remember(c.catalogs["live"], c.prefs, needle) {
                c.allowed("live")
                    .asSequence()
                    .filter { needle.isEmpty() || it.searchName.contains(needle) }
                    .take(80)
                    .toList()
            }
        LaunchedEffect(targetSlot) {
            delay(50)
            runCatching { pickerFocus.requestFocus() }
        }
        Dialog(onDismissRequest = { pickingSlot = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                modifier =
                    Modifier
                        .width(600.dp)
                        .heightIn(max = 430.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(XuperBrushes.DialogSurface)
                        .border(1.2.dp, XuperColors.BorderStrong, RoundedCornerShape(20.dp))
                        .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Elegir canal para Pantalla ${targetSlot + 1}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    TvAction("Cerrar") { pickingSlot = null }
                }
                TvField("Buscar canal en vivo", pickerQuery, { pickerQuery = it }, modifier = Modifier.focusRequester(pickerFocus))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(channels, key = { it.key }) { ch ->
                        val isSelected = (targetSlot == 0 && c.multiSlot0?.id == ch.id) || (targetSlot == 1 && c.multiSlot1?.id == ch.id)
                        TvAction(
                            ch.name,
                            selected = isSelected,
                            primary = isSelected,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            pickingSlot = null
                            c.tuneMultiSlot(targetSlot, ch)
                        }
                    }
                }
            }
        }
    }
}

/* =========================== BROWSE CONTAINER =========================== */

@Composable
private fun BrowseView(c: NativeTvController) {
    val pages = rememberSaveableStateHolder()
    val alpha = remember(c.tab) { Animatable(0.88f) }
    LaunchedEffect(c.tab) { alpha.animateTo(1f, tween(140)) }
    if (c.tab == "multi") {
        MultiScreenView(c)
        return
    }
    val isHome = c.tab == "home" || c.tab.isBlank()
    if (isHome) {
        // Full-bleed cinematic Home renders TvNav inside its own non-overlapping Column over the backdrop
        // so the top menu NEVER covers the hero banner and TV D-Pad Up/Down navigation works seamlessly.
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha.value }
        ) {
            pages.SaveableStateProvider("home") {
                HomeView(c)
            }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            TvNav(c)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer { this.alpha = alpha.value }
            ) {
                pages.SaveableStateProvider(c.tab) {
                    when (c.tab) {
                        "sports" -> TvSportsScreen(c)
                        "live" -> NativeLiveScreen(c, true)
                        "movie", "series" -> CatalogView(c, c.tab, searchMode = false)
                        "search" -> GlobalSearchView(c)
                        "more" -> MoreHubView(c)
                        "favorites" -> PersonalView(c, resume = false)
                        "history" -> PersonalView(c, resume = true)
                        "random" -> RandomView(c)
                        "recordings" -> RecordingsView(c)
                        "downloads" -> DownloadsView(c)
                        "settings" -> SettingsView(c)
                        else -> HomeView(c)
                    }
                }
            }
        }
    }
}

/* =========================== SHARED NETFLIX-STYLE TV CARDS & SHELVES =========================== */

@Composable
private fun TvTile(
    c: NativeTvController,
    item: TvItem,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    fillWidth: Boolean = false,
    resumeCard: Boolean = false,
    cleanPoster: Boolean = false,
    onFocused: (() -> Unit)? = null,
    onClick: () -> Unit = { c.open(item) },
) {
    val isLive = item.kind == "live"
    val progress =
        if (item.duration > 0.0 && item.position > 0.0)
            (item.position / item.duration).toFloat().coerceIn(0f, 1f)
        else 0f
    val ratingBadge =
        remember(item.rating) {
            item.rating.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }
        }
    val subtitleText =
        remember(item.key, item.year, item.episode, item.season, item.number, item.quality, item.countryCode) {
            when {
                item.episode -> "T${item.season} · E${item.number}"
                isLive -> "${xuperFlag(item.countryCode)} ${item.quality.ifBlank { "EN VIVO" }}"
                item.year > 0 -> item.year.toString()
                item.kind == "series" -> "Serie"
                else -> "Película"
            }
        }
    var focused by remember { mutableStateOf(false) }
    val cardModifier =
        (when {
            fillWidth -> modifier.fillMaxWidth()
            resumeCard -> modifier.width(216.dp)
            isLive -> modifier.width(176.dp)
            else -> modifier.width(142.dp)
        }).semantics { contentDescription = item.name }.onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) {
                c.returningFocus[c.tab] = item.key
                onFocused?.invoke()
            }
        }

    Card(
        onClick = onClick,
        modifier = cardModifier,
        shape = CardDefaults.shape(RoundedCornerShape(if (isLive) 14.dp else 12.dp)),
        colors =
            CardDefaults.colors(
                containerColor = if (selected) XuperColors.SelectedTint else XuperColors.BgElevated,
                focusedContainerColor = XuperColors.SurfaceBright,
                contentColor = XuperColors.TextPrimary,
                focusedContentColor = Color.White,
            ),
        border =
            CardDefaults.border(
                border =
                    if (selected) Border(BorderStroke(2.dp, XuperColors.Accent), shape = RoundedCornerShape(if (isLive) 14.dp else 12.dp))
                    else Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), shape = RoundedCornerShape(if (isLive) 14.dp else 12.dp)),
                focusedBorder =
                    Border(BorderStroke(3.dp, XuperColors.AccentGlow), shape = RoundedCornerShape(if (isLive) 14.dp else 12.dp)),
            ),
        scale = CardDefaults.scale(focusedScale = 1.06f),
    ) {
        when {
            isLive -> {
                // Broadcast Live TV Card
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(92.dp)) {
                        XuperArt(
                            url = item.poster,
                            fallbackLabel = item.name,
                            scale = ContentScale.Fit,
                            maxWidthPx = 240,
                            maxHeightPx = 150,
                            logoMode = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Row(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(XuperColors.LiveRed)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
                            Text("EN VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.name, color = XuperColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitleText, color = XuperColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            resumeCard -> {
                // Cinematic 16:9 Continue Watching card with electric-blue progress bar
                Box(Modifier.fillMaxWidth().height(126.dp)) {
                    XuperArt(
                        url = item.poster,
                        fallbackLabel = item.name,
                        scale = ContentScale.Crop,
                        maxWidthPx = 380,
                        maxHeightPx = 220,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(Modifier.fillMaxSize().background(XuperBrushes.PosterScrim))
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (focused) XuperColors.Accent else Color(0xBB0B0D16))
                            .border(1.5.dp, if (focused) XuperColors.AccentGlow else Color.White.copy(alpha = 0.8f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("▶", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(item.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitleText, color = XuperColors.TextSecondary, fontSize = 11.sp, maxLines = 1)
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(Color.White.copy(alpha = 0.22f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceAtLeast(0.06f))
                                .fillMaxHeight()
                                .background(XuperBrushes.FocusGlow)
                        )
                    }
                }
            }
            else -> {
                // Full-Bleed Tall 2:3 Cinematic Poster Card (pure original artwork colors)
                val pureArt = cleanPoster && item.poster.isNotBlank()
                Box(
                    Modifier
                        .fillMaxWidth()
                        .let { if (fillWidth) it.aspectRatio(0.67f) else it.height(210.dp) }
                ) {
                    XuperArt(
                        url = item.poster,
                        fallbackLabel = item.name,
                        scale = ContentScale.Crop,
                        maxWidthPx = 320,
                        maxHeightPx = 480,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (!pureArt) {
                        Box(Modifier.fillMaxSize().background(XuperBrushes.PosterScrim))
                        if (ratingBadge != null) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xCC0B0D16))
                                    .border(0.8.dp, XuperColors.AccentCyan.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("★ $ratingBadge", color = XuperColors.AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        Column(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                item.name,
                                color = XuperColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 16.sp,
                            )
                            Text(
                                subtitleText,
                                color = if (focused) Color.White.copy(alpha = 0.9f) else XuperColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                    if (selected) {
                        Box(
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(XuperColors.Accent)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("✓", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvShelf(
    c: NativeTvController,
    title: String,
    items: List<TvItem>,
    resume: Boolean = false,
    ranked: Boolean = false,
    cleanPoster: Boolean = false,
    allowFocusRestore: Boolean = true,
    onItemFocused: ((TvItem) -> Unit)? = null,
) {
    val uniqueItems = remember(items) { items.distinctBy { it.key } }
    if (uniqueItems.isEmpty()) return
    val row = rememberLazyListState()
    val restoreKey =
        remember(c.tab, allowFocusRestore) {
            if (allowFocusRestore) c.returningFocus[c.tab] else null
        }
    val focus = remember { FocusRequester() }
    LaunchedEffect(restoreKey, uniqueItems.size) {
        val target = restoreKey ?: return@LaunchedEffect
        val idx = uniqueItems.indexOfFirst { it.key == target }
        if (idx >= 0 && c.returningFocus[c.tab] == target) {
            c.returningFocus.remove(c.tab)
            row.scrollToItem(idx)
            withFrameNanos {}
            runCatching { focus.requestFocus() }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(3.dp).height(18.dp).clip(RoundedCornerShape(2.dp)).background(XuperBrushes.FocusGlow))
            Text(
                title,
                color = XuperColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.2.sp,
            )
        }
        LazyRow(
            state = row,
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (ranked) 18.dp else 14.dp),
        ) {
            itemsIndexed(uniqueItems, key = { _, it -> it.key }) { idx, item ->
                val mod = if (item.key == restoreKey) Modifier.focusRequester(focus) else Modifier
                if (ranked && idx < 10) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                        Text(
                            "${idx + 1}",
                            color = XuperColors.AccentGlow.copy(alpha = 0.26f),
                            fontSize = 68.sp,
                            fontWeight = FontWeight.Black,
                            lineHeight = 68.sp,
                        )
                        TvTile(
                            c,
                            item,
                            modifier = mod,
                            cleanPoster = cleanPoster,
                            onFocused = { onItemFocused?.invoke(item) },
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TvTile(
                            c,
                            item,
                            modifier = mod,
                            resumeCard = resume,
                            cleanPoster = cleanPoster,
                            onFocused = { onItemFocused?.invoke(item) },
                        )
                        if (resume) {
                            TvAction("Quitar", modifier = Modifier.width(216.dp)) { c.hide(item) }
                        }
                    }
                }
            }
        }
    }
}

/* =========================== CINEMATIC XUPER TV HOME VIEW =========================== */

@Composable
private fun HomeView(c: NativeTvController) {
    val context = LocalContext.current
    val recommendations = c.homeItems
    val historyItems = remember(c.prefs) { c.history() }
    val favMovies = remember(c.prefs) { c.favorites("movie") }
    val favSeries = remember(c.prefs) { c.favorites("series") }
    val favLive = remember(c.prefs) { c.favorites("live") }
    val myListCombined = remember(favMovies, favSeries) { (favMovies + favSeries).distinctBy { it.key } }
    val movieSuggestions = remember(recommendations) { recommendations.filter { it.kind == "movie" } }
    val seriesSuggestions = remember(recommendations) { recommendations.filter { it.kind == "series" } }
    val liveSample = remember(c.catalogs["live"], c.prefs) { c.allowed("live").take(14) }
    val smartShelves = c.apiHomeShelves
    val trendingSeed = remember(smartShelves, recommendations, favMovies, favSeries) {
        (smartShelves.values.flatten() + recommendations + favMovies + favSeries)
            .filter { it.kind != "live" }
            .distinctBy { it.key }
            .take(12)
    }

    var focusedItem by remember { mutableStateOf<TvItem?>(null) }
    val heroItem =
        focusedItem
            ?: trendingSeed.firstOrNull()
            ?: historyItems.firstOrNull()
            ?: movieSuggestions.firstOrNull()
            ?: seriesSuggestions.firstOrNull()
            ?: liveSample.firstOrNull()

    // Debounced 250ms TMDB hero metadata fetch when navigating across Home shelves
    LaunchedEffect(heroItem?.key) {
        val target = heroItem ?: return@LaunchedEffect
        if (target.kind == "live") return@LaunchedEffect
        delay(250)
        c.hero(target)
    }

    // Lightweight Coil prefetch of neighboring hero backdrops/posters to eliminate flicker
    LaunchedEffect(heroItem?.key, trendingSeed) {
        val loader = Coil.imageLoader(context)
        val idx = trendingSeed.indexOfFirst { it.key == heroItem?.key }.coerceAtLeast(0)
        val neighbors =
            listOfNotNull(
                trendingSeed.getOrNull(idx + 1),
                trendingSeed.getOrNull(idx + 2),
                trendingSeed.getOrNull(idx - 1),
            )
        neighbors.forEach { n ->
            val metaUrl = c.heroMetadata[n.key]?.optString("backdrop").orEmpty().ifBlank { n.poster }
            if (metaUrl.isNotBlank()) {
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(metaUrl)
                        .size(960, 540)
                        .build()
                )
            }
        }
    }

    val homeListState = rememberLazyListState()
    val homeScope = rememberCoroutineScope()
    val initialHomeFocus = remember { FocusRequester() }
    val hasHero = heroItem != null
    LaunchedEffect(c.splashIntroActive, hasHero) {
        if (!c.splashIntroActive && hasHero && c.returningFocus["home"] == null) {
            withFrameNanos {}
            delay(60)
            runCatching { initialHomeFocus.requestFocus() }
        }
    }

    // Track first shelf that matches returningFocus so multiple shelves never fight for focus.
    val restoreTarget = c.returningFocus["home"]
    val restoreOwner =
        remember(restoreTarget, historyItems, myListCombined, favLive, movieSuggestions, seriesSuggestions, liveSample) {
            when {
                restoreTarget == null -> ""
                historyItems.any { it.key == restoreTarget } -> "history"
                myListCombined.any { it.key == restoreTarget } -> "mylist"
                movieSuggestions.any { it.key == restoreTarget } -> "rec-movie"
                seriesSuggestions.any { it.key == restoreTarget } -> "rec-series"
                favLive.any { it.key == restoreTarget } -> "fav-live"
                liveSample.any { it.key == restoreTarget } -> "live-sample"
                else -> ""
            }
        }

    val heroMeta = heroItem?.let { c.heroMetadata[it.key] }
    val backdropUrl =
        heroMeta?.optString("backdrop").orEmpty()
            .ifBlank { heroItem?.poster.orEmpty() }

    Box(Modifier.fillMaxSize().background(XuperColors.BgDeep)) {
        // FULL-BLEED DYNAMIC CINEMATIC TMDB BACKDROP (extends edge-to-edge behind transparent nav & hero)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.82f)
                    .align(Alignment.TopCenter)
        ) {
            if (backdropUrl.isNotBlank()) {
                Crossfade(
                    targetState = backdropUrl,
                    animationSpec = tween(420),
                    label = "xuper-home-backdrop",
                ) { targetUrl ->
                    XuperArt(
                        url = targetUrl,
                        fallbackLabel = "",
                        scale = ContentScale.Crop,
                        maxWidthPx = 1280,
                        maxHeightPx = 720,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            // Left-to-right OLED black scrim (leaves right 48% visually open for characters & art)
            Box(Modifier.fillMaxSize().background(XuperBrushes.HeroHorizontal))
            // Seamless bottom vertical merge into OLED #000000 catalog rows
            Box(Modifier.fillMaxSize().background(XuperBrushes.HeroVertical))
        }

        // CLEAN NON-OVERLAPPING COLUMN: Transparent Top Nav ABOVE the Hero + Carousels!
        // Zero hidden banner under the menu, 100% reliable Android TV D-Pad Up/Down focus traversal.
        Column(Modifier.fillMaxSize()) {
            TvNav(
                c,
                transparent = true,
                onMoveDown =
                    if (hasHero) {
                        {
                            homeScope.launch {
                                if (homeListState.firstVisibleItemIndex > 1) {
                                    homeListState.animateScrollToItem(0)
                                    withFrameNanos {}
                                }
                                runCatching { initialHomeFocus.requestFocus() }
                            }
                        }
                    } else null,
            )
            LazyColumn(
                state = homeListState,
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("tv-home"),
                contentPadding = PaddingValues(top = 4.dp, bottom = 36.dp),
            ) {
            item(key = "home-heading") { HomeHeading(c) }
            if (heroItem != null) {
                item(key = "home-hero") {
                    HomeDynamicHero(c, heroItem, heroMeta, initialHomeFocus)
                }
            }
            if (historyItems.isNotEmpty()) {
                item(key = "shelf-history") {
                    TvShelf(
                        c,
                        "Continuar viendo",
                        historyItems,
                        resume = true,
                        allowFocusRestore = restoreOwner == "history",
                        onItemFocused = { focusedItem = it },
                    )
                }
            }
            if (smartShelves.isNotEmpty()) {
                smartShelves.forEach { (shelfTitle, shelfItems) ->
                    if (shelfItems.isNotEmpty()) {
                        val isTopTen = shelfTitle.startsWith("Estrenos") || shelfTitle.startsWith("Tendencias")
                        item(key = "shelf-smart-$shelfTitle") {
                            TvShelf(
                                c,
                                shelfTitle,
                                shelfItems,
                                ranked = isTopTen,
                                cleanPoster = true,
                                allowFocusRestore = false,
                                onItemFocused = { focusedItem = it },
                            )
                        }
                    }
                }
            } else {
                if (trendingSeed.isNotEmpty()) {
                    item(key = "shelf-trending") {
                        TvShelf(
                            c,
                            "Tendencias",
                            trendingSeed,
                            ranked = true,
                            cleanPoster = true,
                            allowFocusRestore = false,
                            onItemFocused = { focusedItem = it },
                        )
                    }
                }
                if (movieSuggestions.isNotEmpty()) {
                    item(key = "shelf-rec-movie") {
                        TvShelf(
                            c,
                            "Películas populares",
                            movieSuggestions,
                            cleanPoster = true,
                            allowFocusRestore = restoreOwner == "rec-movie",
                            onItemFocused = { focusedItem = it },
                        )
                    }
                }
                if (seriesSuggestions.isNotEmpty()) {
                    item(key = "shelf-rec-series") {
                        TvShelf(
                            c,
                            "Series populares",
                            seriesSuggestions,
                            cleanPoster = true,
                            allowFocusRestore = restoreOwner == "rec-series",
                            onItemFocused = { focusedItem = it },
                        )
                    }
                }
            }
            if (myListCombined.isNotEmpty()) {
                item(key = "shelf-mylist") {
                    TvShelf(
                        c,
                        "Mi lista",
                        myListCombined,
                        cleanPoster = true,
                        allowFocusRestore = restoreOwner == "mylist",
                        onItemFocused = { focusedItem = it },
                    )
                }
            }
            if (recommendations.isNotEmpty() && smartShelves.isNotEmpty()) {
                item(key = "shelf-recommended") {
                    TvShelf(
                        c,
                        "Recomendados para ti",
                        recommendations,
                        cleanPoster = true,
                        allowFocusRestore = restoreOwner == "rec-movie" || restoreOwner == "rec-series",
                        onItemFocused = { focusedItem = it },
                    )
                }
            }
            if (favLive.isNotEmpty()) {
                item(key = "shelf-fav-live") {
                    TvShelf(
                        c,
                        "Tus canales favoritos",
                        favLive,
                        allowFocusRestore = restoreOwner == "fav-live",
                        onItemFocused = { focusedItem = it },
                    )
                }
            }
            if (liveSample.isNotEmpty()) {
                item(key = "shelf-live-sample") {
                    TvShelf(
                        c,
                        "TV en vivo ahora",
                        liveSample,
                        allowFocusRestore = restoreOwner == "live-sample",
                        onItemFocused = { focusedItem = it },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun HomeHeading(c: NativeTvController) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30000)
            now = System.currentTimeMillis()
        }
    }
    val clockText = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)) }
    val dateText = remember(now) { SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(now)) }
    val signalCount = c.liveSignalCount.takeIf { it > 0 } ?: c.catalogs["live"]?.size ?: 0
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Tu universo",
                color = XuperColors.AccentGlow,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp,
            )
            Text(
                if (signalCount > 0) "· $signalCount señales en vivo"
                else "· Cine, series y TV en vivo",
                color = XuperColors.TextSecondary,
                fontSize = 12.sp,
            )
        }
        Text(
            "$dateText · $clockText",
            color = XuperColors.TextSecondary.copy(alpha = 0.85f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Dynamic left-aligned Hero panel integrated directly over the full-bleed TMDB backdrop. */
@Composable
private fun HomeDynamicHero(
    c: NativeTvController,
    item: TvItem,
    heroMeta: JSONObject?,
    initialFocus: FocusRequester,
) {
    val isFav = c.favorite(item)
    val heroTrailer = heroMeta?.optJSONArray("trailers").objects().firstOrNull()?.optString("url").orEmpty()
    val heroLogoUrl = heroMeta?.optString("logo").orEmpty().trim()
    val heroYear =
        heroMeta?.optString("year")?.take(4)?.takeIf { it.isNotBlank() && it != "0" }
            ?: item.year.takeIf { it > 0 }?.toString()
    val heroRating =
        heroMeta?.optDouble("rating", 0.0)?.takeIf { it > 0.0 }
            ?: item.rating.takeIf { it > 0.0 }
    val heroDuration = heroMeta?.optInt("duration", 0)?.takeIf { it > 0 }
    val heroGenre = heroMeta?.optString("genre").orEmpty().trim()
    val heroTitle = heroMeta?.optString("title").orEmpty().ifBlank { item.name }
    val heroPlot = heroMeta?.optString("plot").orEmpty().trim()

    Column(
        modifier =
            Modifier
                .fillMaxWidth(0.56f)
                .padding(start = 32.dp, top = 8.dp, bottom = 8.dp, end = 16.dp)
                .heightIn(min = 176.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Eyebrow metadata row: Electric Blue type pill + Luminous Gold rating + Year · Duration · Genres
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(XuperColors.Accent)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    when (item.kind) {
                        "series" -> "XUPER TV · SERIE"
                        "live" -> "XUPER TV · EN VIVO"
                        else -> "XUPER TV · PELÍCULA"
                    },
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                )
            }
            if (heroRating != null) {
                Text(
                    "★ ${String.format(Locale.US, "%.1f", heroRating)}",
                    color = XuperColors.AccentCyan,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            val metaTail =
                listOfNotNull(
                    heroYear,
                    heroDuration?.let { "$it min" },
                    heroGenre.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
            if (metaTail.isNotBlank()) {
                Text(
                    metaTail,
                    color = XuperColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Official TMDB Transparent Logo when available, otherwise bold crisp Title
        if (heroLogoUrl.isNotBlank()) {
            var logoFailed by remember(heroLogoUrl) { mutableStateOf(false) }
            if (!logoFailed) {
                AsyncImage(
                    model =
                        ImageRequest.Builder(LocalContext.current)
                            .data(heroLogoUrl)
                            .crossfade(true)
                            .build(),
                    contentDescription = heroTitle,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.CenterStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.heightIn(max = 56.dp).widthIn(max = 300.dp),
                )
            } else {
                Text(
                    heroTitle,
                    color = XuperColors.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 32.sp,
                )
            }
        } else {
            Text(
                heroTitle,
                color = XuperColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 32.sp,
            )
        }

        if (heroPlot.isNotBlank()) {
            Text(
                heroPlot,
                color = XuperColors.TextPrimary.copy(alpha = 0.84f),
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp,
            )
        }

        // Primary CTA Row (Reproducir · Mi lista · Más información)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 6.dp),
        ) {
            TvAction(
                "Reproducir",
                primary = true,
                modifier = Modifier.focusRequester(initialFocus),
            ) {
                if (item.kind == "movie" || item.kind == "live") c.play(item) else c.open(item)
            }
            TvAction(if (isFav) "En Mi lista" else "+ Mi lista", selected = isFav) {
                c.toggleFavorite(item)
            }
            TvAction("Más información") { c.open(item) }
            if (heroTrailer.isNotBlank()) {
                TvAction("Tráiler") { c.trailer(heroTrailer) }
            }
        }
    }
}

/* =========================== GLOBAL SEARCH VIEW (TV) =========================== */

@Composable
private fun GlobalSearchView(c: NativeTvController) {
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val searchInputFocus = remember { FocusRequester() }
    var draft by rememberSaveable { mutableStateOf(c.searchQuery) }
    var query by rememberSaveable { mutableStateOf(c.searchQuery) }
    var results by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var localCache by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var portalCache by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var localLoading by remember { mutableStateOf(false) }
    var portalLoading by remember { mutableStateOf(false) }
    var portalHasMore by remember { mutableStateOf(false) }
    var portalPage by remember { mutableIntStateOf(1) }
    var portalSourceCount by remember { mutableIntStateOf(0) }
    var searchToken by remember { mutableIntStateOf(0) }

    val quickQueries = remember {
        listOf("Los Simpson", "South Park", "Dragon Ball", "Breaking Bad", "Avengers", "Spider-Man", "Naruto", "ESPN")
    }

    LaunchedEffect(Unit) {
        c.ensureCatalog("movie")
        c.ensureCatalog("series")
        c.ensureCatalog("live")
    }

    LaunchedEffect(draft) {
        c.searchQuery = draft
        delay(220)
        query = draft.trim()
    }

    LaunchedEffect(query, c.searchKind, c.catalogs, c.prefs) {
        val myToken = ++searchToken
        portalPage = 1
        portalHasMore = false
        portalSourceCount = 0
        if (query.isEmpty()) {
            results = emptyList()
            localCache = emptyList()
            portalCache = emptyList()
            localLoading = false
            portalLoading = false
            return@LaunchedEffect
        }
        // Stage 1: Instant local search across Movies + Series + Live TV
        localLoading = true
        val localFound = c.localGlobalSearch(query, c.searchKind)
        if (myToken != searchToken) return@LaunchedEffect
        localCache = localFound
        portalCache = emptyList()
        results = localFound
        localLoading = false

        // Stage 2: Full XUPER Portal cloud search (v3/searchByName) for ALL movies & series
        if (c.searchKind != "live") {
            portalLoading = true
            val page1 = c.portalGlobalSearch(query, c.searchKind, page = 1)
            if (myToken != searchToken) return@LaunchedEffect
            portalCache = page1.items
            portalHasMore = page1.hasMore
            portalSourceCount = if (page1.fromPortal) page1.items.size else 0
            results = c.mergeGlobalSearchResults(query, localFound, page1.items)
            portalLoading = false
        }
    }

    fun loadMorePortal() {
        if (portalLoading || !portalHasMore || query.isEmpty()) return
        val myToken = searchToken
        val nextPage = portalPage + 1
        portalLoading = true
        scope.launch {
            val extra = c.portalGlobalSearch(query, c.searchKind, page = nextPage)
            if (myToken == searchToken) {
                portalPage = nextPage
                portalHasMore = extra.hasMore
                val combinedPortal = (portalCache + extra.items).distinctBy { it.key }
                portalCache = combinedPortal
                portalSourceCount = combinedPortal.size
                results = c.mergeGlobalSearchResults(query, localCache, combinedPortal)
                portalLoading = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 10.dp).testTag("tv-global-search"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row: Title + Global Filter Pills + Search Box
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(3.dp).height(20.dp).clip(RoundedCornerShape(2.dp)).background(XuperColors.Accent))
                Text("Búsqueda global", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "Todo", "movie" to "Películas", "series" to "Series", "live" to "TV en vivo").forEach { (k, lbl) ->
                    TvAction(lbl, selected = c.searchKind == k, primary = c.searchKind == k) {
                        c.searchKind = k
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Películas, series, canales…", color = XuperColors.TextMuted, fontSize = 13.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { query = draft.trim() }),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.White,
                        unfocusedBorderColor = XuperColors.BorderSubtle,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = XuperColors.Surface,
                        unfocusedContainerColor = XuperColors.Surface,
                    ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.width(276.dp).height(50.dp).focusRequester(searchInputFocus).testTag("tv-search-query"),
            )
            if (draft.isNotEmpty()) {
                TvAction("Limpiar") { draft = ""; query = "" }
            }
        }

        // Status / Count strip
        if (query.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (localLoading || portalLoading) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = XuperColors.Accent, strokeWidth = 2.dp)
                }
                val summary =
                    when {
                        localLoading -> "Buscando \"$query\" en tu biblioteca y en el catálogo global XUPER TV…"
                        portalLoading -> "${results.size} locales · consultando todo el catálogo global XUPER TV…"
                        portalSourceCount > 0 -> "${results.size} resultados globales para \"$query\" (catálogo completo XUPER TV)"
                        else -> "${results.size} resultados para \"$query\""
                    }
                Text(summary, color = XuperColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (query.isEmpty()) {
            // Instant 1-click suggestions on TV remote
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(XuperColors.BgElevated)
                    .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    "Busca en todo el catálogo XUPER TV (miles de series, películas y canales en vivo)",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Búsquedas populares · pulsa OK para buscar al instante",
                    color = XuperColors.TextSecondary,
                    fontSize = 12.sp,
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(quickQueries, key = { it }) { q ->
                        TvAction(q, icon = "search") {
                            draft = q
                            query = q
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(146.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(results, key = { it.key }) { item ->
                    Box {
                        TvTile(
                            c = c,
                            item = item,
                            modifier = Modifier.testTag("catalog-tile"),
                            fillWidth = true,
                        )
                        if (c.searchKind == "all" && item.kind != "live") {
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(7.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(if (item.kind == "series") XuperColors.Accent else Color(0xCC0A0A0D))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(5.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    if (item.kind == "series") "SERIE" else "PELÍCULA",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Black,
                                )
                            }
                        }
                    }
                }
                if (portalHasMore && !portalLoading) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "search-more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            TvAction("Cargar más resultados del portal", primary = true) { loadMorePortal() }
                        }
                    }
                }
                if (!localLoading && !portalLoading && results.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "search-empty") {
                        Text(
                            "No encontramos resultados para \"$query\". Prueba con otro título o selecciona \"Todo\".",
                            color = XuperColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                }
            }
        }
    }
}

/* =========================== CATALOG & SEARCH VIEW =========================== */

@Composable
private fun CatalogView(c: NativeTvController, kind: String, searchMode: Boolean) {
    val gridState = rememberLazyGridState()
    val targetFocus = remember { FocusRequester() }
    val restoreKey = remember(kind, searchMode) { if (searchMode) null else c.returningFocus[kind] }

    var draft by rememberSaveable(kind, searchMode) { mutableStateOf(if (searchMode) c.searchQuery else "") }
    var query by rememberSaveable(kind, searchMode) { mutableStateOf(if (searchMode) c.searchQuery else "") }
    var category by rememberSaveable(kind, searchMode) { mutableStateOf("") }
    var year by rememberSaveable(kind, searchMode) { mutableIntStateOf(0) }
    var rating by rememberSaveable(kind, searchMode) { mutableIntStateOf(0) }
    var genre by rememberSaveable(kind, searchMode) { mutableStateOf("") }
    var order by rememberSaveable(kind, searchMode) { mutableStateOf("catalog") }
    var showFilters by remember { mutableStateOf(false) }
    val filters = remember(year, rating, genre, order) { DiscoveryFilters(year, rating, genre, order) }

    val raw = c.catalogs[kind]
    val policyStamp = remember(c.prefs) { c.prefs.optJSONObject("parental")?.toString().orEmpty() }
    val options by
        produceState(JSONObject(), kind, raw) {
            value = runCatching { c.discoveryOptions(kind) }.getOrDefault(JSONObject())
        }

    var itemsList by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pageFailure by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(true) }
    var offset by remember { mutableIntStateOf(0) }
    var catPortalLoading by remember { mutableStateOf(false) }
    var catPortalHasMore by remember { mutableStateOf(false) }
    var catPortalPage by remember { mutableIntStateOf(1) }
    val pageScope = rememberCoroutineScope()
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var catExpandJob by remember { mutableStateOf<Job?>(null) }
    var requestToken by remember { mutableIntStateOf(0) }

    val categoryList = remember(c.categories[kind]) { c.categories[kind].orEmpty().distinctBy { it.optString("category_id") } }
    val activeCategoryName =
        remember(category, categoryList) {
            if (category.isEmpty()) "Todas"
            else categoryList.find { it.optString("category_id") == category }?.optString("category_name").orEmpty().ifBlank { "Categoría" }
        }

    fun mergeCatalogUnique(base: List<TvItem>, extra: List<TvItem>): List<TvItem> {
        val seenKeys = HashSet<String>(base.size + extra.size)
        val seenSeries = HashSet<String>(base.size + extra.size)
        val out = ArrayList<TvItem>(base.size + extra.size)
        for (it in base + extra) {
            if (!seenKeys.add(it.key)) continue
            if (it.kind == "series") {
                val cleanKey = SeriesSeasonGrouping.parse(it.name).key
                if (cleanKey.isNotEmpty() && !seenSeries.add(cleanKey)) continue
            }
            out.add(it)
        }
        return out
    }

    fun expandCategoryPortal(pageToLoad: Int) {
        if (kind == "live" || searchMode || query.isNotEmpty() || catPortalLoading) return
        val myToken = requestToken
        val expandLabel =
            when {
                category.isNotEmpty() -> activeCategoryName
                genre.isNotEmpty() -> genre
                year > 0 -> year.toString()
                else -> "Todas"
            }
        catPortalLoading = true
        catExpandJob?.cancel()
        catExpandJob =
            pageScope.launch {
                try {
                    val expanded = c.expandCategory(kind, category, expandLabel, page = pageToLoad)
                    if (myToken != requestToken) return@launch
                    if (expanded.items.isNotEmpty()) {
                        itemsList = mergeCatalogUnique(itemsList, expanded.items)
                    }
                    catPortalPage = pageToLoad
                    catPortalHasMore = expanded.hasMore
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    if (myToken == requestToken) catPortalLoading = false
                }
            }
    }

    fun fetchPage(reset: Boolean) {
        if (reset) {
            activeJob?.cancel()
            catExpandJob?.cancel()
            requestToken++
            itemsList = emptyList()
            offset = 0
            more = true
            pageFailure = false
            loading = false
            catPortalLoading = false
            catPortalHasMore = false
            catPortalPage = 0
        }
        if (loading || (!reset && !more)) return
        val myToken = requestToken
        loading = true
        activeJob =
            pageScope.launch {
                try {
                    val page = c.catalogPage(kind, category, query, if (reset) 0 else offset, filters = filters)
                    if (myToken != requestToken) return@launch
                    itemsList = if (reset) mergeCatalogUnique(emptyList(), page.items) else mergeCatalogUnique(itemsList, page.items)
                    offset = page.nextOffset
                    more = page.more
                    pageFailure = false
                    // Unlock full XUPER portal pagination for both specific categories and "Todas".
                    if (reset && !searchMode && kind != "live" && query.isEmpty()) {
                        if (category.isNotEmpty() || genre.isNotEmpty() || year > 0 || !page.more) {
                            expandCategoryPortal(1)
                        } else {
                            catPortalPage = 0
                            catPortalHasMore = true
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (myToken == requestToken) {
                        pageFailure = true
                        more = false
                    }
                } finally {
                    if (myToken == requestToken) loading = false
                }
            }
    }

    LaunchedEffect(kind) { c.ensureCatalog(kind) }
    LaunchedEffect(draft) {
        delay(220)
        query = draft
        if (searchMode) c.searchQuery = draft
    }
    LaunchedEffect(kind, raw, policyStamp, query, category, filters) {
        fetchPage(reset = true)
    }
    LaunchedEffect(gridState, kind, query, category, filters) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (last >= 0 && itemsList.isNotEmpty() && last >= itemsList.size - 16) {
                    if (more && !loading) {
                        fetchPage(reset = false)
                    } else if (!more && !loading && !searchMode && kind != "live" && query.isEmpty() && catPortalHasMore && !catPortalLoading) {
                        expandCategoryPortal(catPortalPage + 1)
                    }
                }
            }
    }

    var focusRestored by remember(restoreKey) { mutableStateOf(false) }
    LaunchedEffect(restoreKey, itemsList.size) {
        val target = restoreKey ?: return@LaunchedEffect
        if (focusRestored) return@LaunchedEffect
        val idx = itemsList.indexOfFirst { it.key == target }
        if (idx >= 0) {
            focusRestored = true
            gridState.scrollToItem(idx)
            withFrameNanos {}
            if (runCatching { targetFocus.requestFocus() }.isSuccess) {
                c.returningFocus.remove(kind)
            }
        }
    }

    val sortLabel =
        when (order) {
            "year" -> "Recientes"
            "rating" -> "Mejor nota"
            "name" -> "A–Z"
            else -> "Catálogo"
        }
    val hasFilters = category.isNotEmpty() || year > 0 || rating > 0 || genre.isNotEmpty() || order != "catalog"
    var spotlightItem by remember(kind, searchMode) { mutableStateOf<TvItem?>(null) }
    val activeSpotlight = spotlightItem ?: itemsList.firstOrNull()

    // Gently enrich only the currently highlighted spotlight item after a 380ms pause (zero API abuse).
    LaunchedEffect(activeSpotlight?.key, searchMode) {
        val target = activeSpotlight ?: return@LaunchedEffect
        if (searchMode || target.kind == "live") return@LaunchedEffect
        delay(380)
        c.hero(target)
    }

    if (searchMode) {
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Buscar", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("movie" to "Películas", "series" to "Series", "live" to "TV en vivo").forEach { (k, lbl) ->
                        TvAction(lbl, selected = c.searchKind == k) {
                            c.searchKind = k
                            category = ""
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Buscar por título…", color = XuperColors.TextMuted, fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { query = draft }),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = XuperColors.BorderSubtle,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = XuperColors.Surface,
                            unfocusedContainerColor = XuperColors.Surface,
                        ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.width(280.dp).height(50.dp).testTag("tv-search-query"),
                )
                if (draft.isNotEmpty()) {
                    TvAction("Limpiar") { draft = ""; query = "" }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(146.dp),
                state = gridState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(itemsList, key = { it.key }) { item ->
                    val mod =
                        Modifier
                            .testTag("catalog-tile")
                            .let { if (item.key == restoreKey) it.focusRequester(targetFocus) else it }
                    TvTile(c, item, modifier = mod, fillWidth = true)
                }
                if (loading) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "cat-s-loading") {
                        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = XuperColors.Accent, strokeWidth = 2.5.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Buscando títulos…", color = XuperColors.TextSecondary)
                        }
                    }
                }
                if (!loading && !pageFailure && itemsList.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "cat-s-empty") {
                        Text(
                            if (query.isNotBlank()) "No encontramos resultados para \"$query\"."
                            else "Escribe un título para buscar en el catálogo.",
                            color = XuperColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                }
            }
        }
    } else {
        // =================== NETFLIX TV MOVIES & SERIES LAYOUT (CATEGORIES ON THE RIGHT) ===================
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 24.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // MAIN LEFT STAGE: Dynamic Cinema Spotlight + Full-Bleed 2:3 Poster Grid
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Dynamic Netflix Spotlight Backdrop for the focused Movie/Series
                if (activeSpotlight != null) {
                    val spotMeta = c.heroMetadata[activeSpotlight.key]
                    val spotBackdrop = spotMeta?.optString("backdrop").orEmpty().ifBlank { activeSpotlight.poster }
                    val spotYear =
                        spotMeta?.optString("year")?.take(4)?.takeIf { it.isNotBlank() && it != "0" }
                            ?: activeSpotlight.year.takeIf { it > 0 }?.toString()
                    val spotRating =
                        spotMeta?.optDouble("rating", 0.0)?.takeIf { it > 0.0 }
                            ?: activeSpotlight.rating.takeIf { it > 0.0 }
                    val spotGenre = spotMeta?.optString("genre").orEmpty()
                    val spotPlot = spotMeta?.optString("plot").orEmpty().trim()

                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(162.dp)
                                .clearAndSetSemantics {}
                                .clip(RoundedCornerShape(18.dp))
                                .background(XuperColors.BgElevated)
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                    ) {
                        Crossfade(
                            targetState = spotBackdrop,
                            animationSpec = tween(320),
                            label = "catalog-spotlight",
                        ) { url ->
                            XuperArt(
                                url = url,
                                fallbackLabel = activeSpotlight.name,
                                scale = ContentScale.Crop,
                                maxWidthPx = 960,
                                maxHeightPx = 440,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(Modifier.fillMaxSize().background(XuperBrushes.HeroHorizontal))
                        Box(Modifier.fillMaxSize().background(XuperBrushes.HeroVertical))
                        Column(
                            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth(0.78f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(XuperColors.Accent)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        if (kind == "series") "SERIES · $activeCategoryName".uppercase(Locale.ROOT)
                                        else "PELÍCULAS · $activeCategoryName".uppercase(Locale.ROOT),
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        letterSpacing = 0.8.sp,
                                        maxLines = 1,
                                    )
                                }
                                if (spotRating != null) {
                                    Text("★ ${String.format(Locale.US, "%.1f", spotRating)}", color = XuperColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                val tail = listOfNotNull(spotYear, spotGenre.takeIf { it.isNotBlank() }).joinToString(" · ")
                                if (tail.isNotBlank()) {
                                    Text(tail, color = XuperColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Text(
                                spotMeta?.optString("title").orEmpty().ifBlank { activeSpotlight.name },
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                spotPlot.ifBlank { "Pulsa OK sobre cualquier póster para abrir su ficha, ver tráiler y reproducir." },
                                color = XuperColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 16.sp,
                            )
                        }
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xBB0A0A0D))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Categorías a la derecha ▶", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                val statusMsg = c.catalogStates[kind]
                val failMsg = c.catalogFailures[kind]
                if (!statusMsg.isNullOrBlank()) {
                    Text(statusMsg, color = XuperColors.TextSecondary, fontSize = 12.sp)
                } else if (!failMsg.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(failMsg, color = XuperColors.Danger, fontSize = 13.sp)
                        TvAction("Reintentar") { c.ensureCatalog(kind, retry = true) }
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(138.dp),
                    state = gridState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(itemsList, key = { it.key }) { item ->
                        val mod =
                            Modifier
                                .testTag("catalog-tile")
                                .let { if (item.key == restoreKey) it.focusRequester(targetFocus) else it }
                        TvTile(
                            c = c,
                            item = item,
                            modifier = mod,
                            fillWidth = true,
                            onFocused = { spotlightItem = item },
                        )
                    }
                    if (loading || catPortalLoading) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "cat-loading") {
                            Row(
                                Modifier.fillMaxWidth().padding(18.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = XuperColors.Accent, strokeWidth = 2.5.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (catPortalLoading && itemsList.isNotEmpty()) "Cargando más títulos de $activeCategoryName…"
                                    else "Cargando títulos…",
                                    color = XuperColors.TextSecondary,
                                )
                            }
                        }
                    }
                    if (catPortalHasMore && !catPortalLoading && !loading && !more && !searchMode && kind != "live" && query.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "cat-portal-more") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                TvAction(
                                    if (category.isEmpty()) "Cargar más del catálogo completo" else "Cargar más de $activeCategoryName",
                                    primary = true,
                                ) {
                                    expandCategoryPortal(catPortalPage + 1)
                                }
                            }
                        }
                    }
                    if (pageFailure) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "cat-error") {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("No se pudo cargar esta página.", color = XuperColors.Danger)
                                TvAction("Reintentar") { fetchPage(reset = itemsList.isEmpty()) }
                            }
                        }
                    }
                    if (!loading && !pageFailure && itemsList.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "cat-empty") {
                            Text(
                                "No hay títulos disponibles en esta categoría.",
                                color = XuperColors.TextSecondary,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }
                }
            }

            // RIGHT-SIDE NETFLIX CATEGORY SIDEBAR ("Categorías a la derecha")
            LazyColumn(
                modifier =
                    Modifier
                        .width(216.dp)
                        .fillMaxHeight()
                        .testTag("tv-categories-right-rail")
                        .clip(RoundedCornerShape(18.dp))
                        .background(XuperColors.BgElevated)
                        .border(1.2.dp, XuperColors.BorderSubtle, RoundedCornerShape(18.dp))
                        .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "cat-rail-head") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(Modifier.width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(XuperColors.Accent))
                        Text(
                            if (kind == "series") "SERIES" else "PELÍCULAS",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp,
                        )
                    }
                }
                item(key = "cat-rail-search") {
                    TvAction("Buscar", icon = "search", modifier = Modifier.fillMaxWidth()) { c.search("all") }
                }
                item(key = "cat-rail-sort") {
                    TvAction("Orden: $sortLabel", selected = order != "catalog", modifier = Modifier.fillMaxWidth()) { showFilters = true }
                }
                if (hasFilters) {
                    item(key = "cat-rail-clear") {
                        TvAction("Limpiar filtros", danger = true, modifier = Modifier.fillMaxWidth()) {
                            category = ""
                            year = 0
                            rating = 0
                            genre = ""
                            order = "catalog"
                        }
                    }
                }
                item(key = "cat-rail-div") {
                    Column(Modifier.padding(top = 4.dp, bottom = 2.dp)) {
                        HorizontalDivider(color = XuperColors.BorderSubtle)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "CATEGORÍAS",
                            color = XuperColors.TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                item(key = "cat-rail-all") {
                    TvAction("Todas", selected = category.isEmpty(), primary = category.isEmpty(), modifier = Modifier.fillMaxWidth()) {
                        category = ""
                    }
                }
                items(categoryList, key = { "cat-right-${it.optString("category_id")}" }) { cat ->
                    val cid = cat.optString("category_id")
                    val isSelected = category == cid
                    TvAction(
                        label = cat.optString("category_name"),
                        selected = isSelected,
                        primary = isSelected,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        category = if (isSelected) "" else cid
                    }
                }
            }
        }
    }

    if (showFilters) {
        TvFilterSheet(
            categories = categoryList,
            options = options,
            currentCategory = category,
            currentFilters = filters,
            onDismiss = { showFilters = false },
            onApply = { nextCat, nextFilters ->
                category = nextCat
                year = nextFilters.year
                rating = nextFilters.minRating
                genre = nextFilters.genre
                order = nextFilters.sort
                showFilters = false
            },
        )
    }
}

@Composable
private fun TvFilterSheet(
    categories: List<JSONObject>,
    options: JSONObject,
    currentCategory: String,
    currentFilters: DiscoveryFilters,
    onDismiss: () -> Unit,
    onApply: (String, DiscoveryFilters) -> Unit,
) {
    var chosenCategory by remember { mutableStateOf(currentCategory) }
    var chosenYear by remember { mutableIntStateOf(currentFilters.year) }
    var chosenRating by remember { mutableIntStateOf(currentFilters.minRating) }
    var chosenGenre by remember { mutableStateOf(currentFilters.genre) }
    var chosenSort by remember { mutableStateOf(currentFilters.sort) }
    val firstFocus = remember { FocusRequester() }
    val years = remember(options) {
        val arr = options.optJSONArray("years") ?: JSONArray()
        (0 until arr.length()).map { arr.optInt(it) }.filter { it > 0 }.distinct()
    }
    val genres = remember(options) {
        val arr = options.optJSONArray("genres") ?: JSONArray()
        (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.distinct()
    }
    val uniqueCategories = remember(categories) { categories.distinctBy { it.optString("category_id") } }
    val sortOptions = remember {
        listOf("catalog" to "Catálogo", "year" to "Más recientes", "rating" to "Mejor valoradas", "name" to "A–Z")
    }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier =
                Modifier
                    .width(680.dp)
                    .heightIn(max = 430.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(XuperBrushes.DialogSurface)
                    .border(1.5.dp, XuperColors.BorderStrong, RoundedCornerShape(22.dp))
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Filtrar y ordenar", color = XuperColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvAction("Limpiar") {
                        chosenCategory = ""
                        chosenYear = 0
                        chosenRating = 0
                        chosenGenre = ""
                        chosenSort = "catalog"
                    }
                    TvAction("Cancelar") { onDismiss() }
                    TvAction("Aplicar", primary = true) {
                        onApply(chosenCategory, DiscoveryFilters(chosenYear, chosenRating, chosenGenre, chosenSort))
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "filter-sort") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ordenar por", color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(sortOptions, key = { _, pair -> pair.first }) { idx, (key, label) ->
                                TvAction(
                                    label,
                                    selected = chosenSort == key,
                                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                ) { chosenSort = key }
                            }
                        }
                    }
                }
                if (uniqueCategories.isNotEmpty()) {
                    item(key = "filter-cats") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Categoría", color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "cat-all") { TvAction("Todas", selected = chosenCategory.isEmpty()) { chosenCategory = "" } }
                                items(uniqueCategories, key = { it.optString("category_id") }) { cat ->
                                    val id = cat.optString("category_id")
                                    TvAction(cat.optString("category_name"), selected = chosenCategory == id) {
                                        chosenCategory = if (chosenCategory == id) "" else id
                                    }
                                }
                            }
                        }
                    }
                }
                if (years.isNotEmpty()) {
                    item(key = "filter-years") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Año", color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "year-all") { TvAction("Todos", selected = chosenYear == 0) { chosenYear = 0 } }
                                items(years.take(25), key = { it }) { y ->
                                    TvAction(y.toString(), selected = chosenYear == y) { chosenYear = if (chosenYear == y) 0 else y }
                                }
                            }
                        }
                    }
                }
                item(key = "filter-rating") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Valoración mínima", color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(0, 6, 7, 8, 9), key = { it }) { r ->
                                TvAction(if (r == 0) "Cualquiera" else "★ $r+", selected = chosenRating == r) { chosenRating = r }
                            }
                        }
                    }
                }
                if (genres.isNotEmpty()) {
                    item(key = "filter-genres") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Género", color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item(key = "genre-all") { TvAction("Todos", selected = chosenGenre.isEmpty()) { chosenGenre = "" } }
                                items(genres, key = { it }) { g ->
                                    TvAction(g, selected = chosenGenre == g) { chosenGenre = if (chosenGenre == g) "" else g }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* =========================== PERSONAL, RANDOM, PROFILES, WELCOME =========================== */

@Composable
private fun PersonalView(c: NativeTvController, resume: Boolean) {
    val historyItems = remember(c.prefs) { c.history() }
    val favLive = remember(c.prefs) { c.favorites("live") }
    val favMovie = remember(c.prefs) { c.favorites("movie") }
    val favSeries = remember(c.prefs) { c.favorites("series") }
    val isEmpty = if (resume) historyItems.isEmpty() else (favLive.isEmpty() && favMovie.isEmpty() && favSeries.isEmpty())

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = 36.dp),
    ) {
        item(key = "personal-head") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (resume) "Continuar viendo" else "Mi lista",
                    color = XuperColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                TvAction(if (resume) "Ver Mi lista" else "Ver Historial") {
                    c.navigate(if (resume) "favorites" else "history")
                }
            }
        }
        if (resume) {
            if (historyItems.isNotEmpty()) {
                item(key = "p-history") { TvShelf(c, "Reproducidos recientemente", historyItems, resume = true) }
            }
        } else {
            if (favLive.isNotEmpty()) item(key = "p-live") { TvShelf(c, "Canales guardados", favLive, allowFocusRestore = true) }
            if (favMovie.isNotEmpty()) item(key = "p-movie") { TvShelf(c, "Películas guardadas", favMovie, allowFocusRestore = favLive.isEmpty()) }
            if (favSeries.isNotEmpty()) item(key = "p-series") { TvShelf(c, "Series guardadas", favSeries, allowFocusRestore = favLive.isEmpty() && favMovie.isEmpty()) }
        }
        if (isEmpty) {
            item(key = "p-empty") {
                Column(
                    Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        if (resume) "Aún no tienes películas ni episodios empezados."
                        else "Guarda canales, películas o series usando \"+ Mi lista\".",
                        color = XuperColors.TextSecondary,
                        fontSize = 15.sp,
                    )
                    TvAction("Explorar inicio", primary = true) { c.navigate("home") }
                }
            }
        }
    }
}

@Composable
private fun RandomView(c: NativeTvController) {
    LaunchedEffect(Unit) {
        c.ensureCatalog("series")
    }
    val favoriteSeries = remember(c.prefs) { c.favorites("series") }
    val allSeriesPool = remember(c.prefs, c.catalogs["series"]) { c.randomSeriesPool() }
    val activeSelection = remember(c.prefs, c.catalogs["series"], c.randomSelectionEdited, c.randomSeriesIds) {
        c.randomSeries()
    }
    val selectedIds = remember(activeSelection) { activeSelection.map { it.id }.toSet() }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { firstFocus.requestFocus() }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 32.dp).testTag("tv-random-view"),
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(key = "rand-hero") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(214.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(XuperColors.BgElevated)
                    .border(1.2.dp, XuperColors.BorderStrong.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            ) {
                XuperArt(
                    url = "file:///android_asset/ui/assets/hub/random.webp",
                    scale = ContentScale.Crop,
                    maxWidthPx = 960,
                    maxHeightPx = 420,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroHorizontal))
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroVertical))
                Column(
                    Modifier.align(Alignment.CenterStart).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("SERIES AL AZAR", color = XuperColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.3.sp)
                    Text("Reproduce un episodio aleatorio al instante", color = XuperColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text(
                        if (favoriteSeries.isNotEmpty())
                            "Mezclando ${selectedIds.size} series elegidas (todas sus temporadas incluidas)."
                        else
                            "Elige tus series abajo o pulsa reproducir para lanzar un capítulo al azar del catálogo.",
                        color = XuperColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvAction(
                            "Reproducir capítulo al azar",
                            primary = true,
                            icon = "random",
                            modifier = Modifier.focusRequester(firstFocus),
                        ) { c.random("series") }
                        TvAction(
                            if (c.randomMix) "Aleatorio continuo: Activado" else "Aleatorio continuo: Desactivado",
                            selected = c.randomMix,
                            icon = "shuffle_auto",
                        ) {
                            c.randomMix = !c.randomMix
                            c.notice = if (c.randomMix) "Modo aleatorio continuo activado" else "Modo aleatorio continuo desactivado"
                        }
                        if (allSeriesPool.isNotEmpty()) {
                            TvAction(
                                if (selectedIds.size == allSeriesPool.size) "Restaurar selección" else "Incluir todas",
                            ) {
                                if (selectedIds.size == allSeriesPool.size) {
                                    c.randomSelectionEdited = false
                                    c.randomSeriesIds = emptySet()
                                } else {
                                    c.randomSelectionEdited = true
                                    c.randomSeriesIds = allSeriesPool.map { it.id }.toSet()
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "rand-series-title") {
            Text(
                "Series disponibles para mezclar (${selectedIds.size} seleccionadas de ${allSeriesPool.size})",
                color = XuperColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (allSeriesPool.isEmpty()) {
            item(key = "rand-empty") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = XuperColors.AccentGlow, strokeWidth = 2.5.dp)
                    Text(
                        "Cargando catálogo de series…",
                        color = XuperColors.TextSecondary,
                    )
                }
            }
        } else {
            item(key = "rand-series-row") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(allSeriesPool, key = { it.key }) { series ->
                        val included = series.id in selectedIds
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TvTile(c, series, selected = included) { c.toggleRandomSeries(series) }
                            TvAction(
                                if (included) "En la mezcla" else "+ Incluir",
                                selected = included,
                                modifier = Modifier.width(142.dp),
                            ) { c.toggleRandomSeries(series) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilesView(c: NativeTvController) {
    val profiles = remember(c.prefs) { c.prefs.optJSONArray("profiles").objects() }
    val activeId = c.prefs.optString("profileId")
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        XuperBrandMark()
        Text("¿Quién está viendo?", color = XuperColors.TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.Top,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        ) {
            itemsIndexed(profiles, key = { _, p -> p.optString("id") }) { idx, profile ->
                val id = profile.optString("id")
                val name = profile.optString("name", "Perfil")
                val avatar = profile.optInt("avatar", 0)
                val hasPin = profile.optBoolean("hasPin")
                val isCurrent = id == activeId
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Card(
                        onClick = {
                            if (hasPin) {
                                c.modalData = profile
                                c.modal = "profile-select"
                            } else {
                                c.selectProfile(profile)
                            }
                        },
                        modifier =
                            (if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                .width(156.dp)
                                .height(166.dp),
                        shape = CardDefaults.shape(RoundedCornerShape(20.dp)),
                        colors =
                            CardDefaults.colors(
                                containerColor = if (isCurrent) XuperColors.Accent.copy(alpha = 0.22f) else XuperColors.Surface,
                                focusedContainerColor = XuperColors.SurfaceBright,
                            ),
                        border =
                            CardDefaults.border(
                                border = Border(BorderStroke(1.5.dp, if (isCurrent) XuperColors.Accent else XuperColors.BorderSubtle), shape = RoundedCornerShape(20.dp)),
                                focusedBorder = Border(BorderStroke(2.5.dp, XuperColors.AccentGlow), shape = RoundedCornerShape(20.dp)),
                            ),
                        scale = CardDefaults.scale(focusedScale = 1.05f),
                    ) {
                        Column(
                            Modifier.fillMaxSize().padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            XuperAvatar(avatar, name, size = 78.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                name,
                                color = XuperColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (hasPin) {
                                Text("Protegido con PIN", color = XuperColors.AccentGlow, fontSize = 11.sp)
                            }
                        }
                    }
                    TvAction("Editar", modifier = Modifier.width(156.dp)) {
                        c.modalData = profile
                        c.modal = "profile-edit"
                    }
                }
            }
            if (profiles.size < 5) {
                item(key = "add-profile") {
                    Card(
                        onClick = {
                            c.modalData = JSONObject()
                            c.modal = "profile-create"
                        },
                        modifier = Modifier.width(156.dp).height(166.dp),
                        shape = CardDefaults.shape(RoundedCornerShape(20.dp)),
                        colors = CardDefaults.colors(containerColor = XuperColors.Surface, focusedContainerColor = XuperColors.SurfaceBright),
                        border =
                            CardDefaults.border(
                                border = Border(BorderStroke(1.dp, XuperColors.BorderSubtle), shape = RoundedCornerShape(20.dp)),
                                focusedBorder = Border(BorderStroke(2.5.dp, XuperColors.AccentGlow), shape = RoundedCornerShape(20.dp)),
                            ),
                        scale = CardDefaults.scale(focusedScale = 1.05f),
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("+", color = XuperColors.AccentGlow, fontSize = 36.sp, fontWeight = FontWeight.Light)
                            Text("Crear perfil", color = XuperColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (c.prefs.optBoolean("profileUnlocked", true)) {
                TvAction("Volver al inicio") { c.navigate("home") }
            }
            TvAction("Recargar biblioteca") { c.reloadLibrary() }
        }
    }
}

@Composable
private fun WelcomeView(c: NativeTvController) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var selectedKeys by rememberSaveable { mutableStateOf(c.favorites().map { it.key }) }
    val kind = listOf("series", "live", "movie")[step]
    val title = listOf("series", "canales", "películas")[step]
    val catalogItems = remember(kind, c.catalogs, c.prefs) { c.allowed(kind).take(120) }
    val selectedSet = remember(selectedKeys) { selectedKeys.toSet() }
    val countForKind = remember(selectedKeys, kind) { selectedKeys.count { it.startsWith("$kind:") } }
    val continueFocus = remember { FocusRequester() }
    LaunchedEffect(step) { runCatching { continueFocus.requestFocus() } }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Controls placed ABOVE the grid so D-pad users are NEVER trapped below hundreds of tiles.
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Paso ${step + 1} de 3 · Elige tus $title",
                    color = XuperColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Seleccionados en este paso: $countForKind / 3",
                    color = XuperColors.AccentGlow,
                    fontSize = 13.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step > 0) TvAction("‹ Atrás") { step-- }
                TvAction("Saltar") { c.navigate("home") }
                TvAction(
                    if (step < 2) "Continuar ›" else "Finalizar",
                    primary = true,
                    modifier = Modifier.focusRequester(continueFocus),
                ) {
                    if (step < 2) {
                        step++
                    } else {
                        c.task {
                            val allMap =
                                (c.favorites() + c.allowed("live") + c.allowed("movie") + c.allowed("series"))
                                    .associateBy { it.key }
                            val chosen = selectedKeys.mapNotNull { allMap[it]?.data() }
                            c.save(
                                json(
                                    "favorites" to JSONArray(chosen),
                                    "onboarding" to json("status" to "completed", "step" to 3),
                                )
                            )
                            c.navigate("home")
                        }
                    }
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(172.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            items(catalogItems, key = { it.key }) { item ->
                val isSelected = item.key in selectedSet
                TvTile(c, item, selected = isSelected, fillWidth = true) {
                    selectedKeys =
                        if (isSelected) selectedKeys - item.key
                        else if (countForKind < 3) selectedKeys + item.key
                        else {
                            c.notice = "Ya elegiste 3 $title. Quita uno para cambiar."
                            selectedKeys
                        }
                }
            }
        }
    }
}

/* =========================== DETAIL VIEW =========================== */

@Composable
private fun DetailView(c: NativeTvController) {
    val item = c.detail ?: return
    val meta = c.metadata
    val firstFocus = remember(item.key) { FocusRequester() }
    val isFav = c.favorite(item)
    val seasons = remember(c.episodes) { c.episodes.map { it.season }.distinct().sorted() }
    val seasonCounts = remember(c.episodes) { c.episodes.groupingBy { it.season }.eachCount() }
    val seasonEpisodes = remember(c.episodes, c.season) { c.episodes.filter { it.season == c.season } }
    val historyMatch = remember(c.prefs, item.key) { c.history().find { it.seriesId == item.id || it.key == item.key } }
    val playTarget =
        if (item.kind == "series") historyMatch ?: c.episodes.firstOrNull()
        else item

    var lastPreviewRect by remember { mutableStateOf("") }
    LaunchedEffect(item.key) {
        delay(80)
        runCatching { firstFocus.requestFocus() }
    }

    val yearStr =
        meta.optString("year").take(4).takeIf { it.isNotBlank() && it != "0" }
            ?: meta.optString("releasedate").take(4).takeIf { it.isNotBlank() && it != "0" }
            ?: item.year.takeIf { it > 0 }?.toString()
    val ratingVal =
        meta.optDouble("rating", 0.0).takeIf { it > 0.0 }
            ?: item.rating.takeIf { it > 0.0 }
    val ratingStr = ratingVal?.let { String.format(Locale.US, "%.1f", it) }
    val durationMin = meta.optInt("duration", 0).takeIf { it > 0 }
    val genreStr =
        meta.optString("genre").takeIf { it.isNotBlank() }
            ?: meta.optJSONArray("genres")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }.joinToString(" · ")
            }?.takeIf { it.isNotBlank() }
    val tagline = meta.optString("tagline").trim()
    val director = meta.optString("director").trim()
    val plot = meta.optString("plot").trim()
    val castArray = meta.optJSONArray("cast").objects()
    val castStr = if (castArray.isEmpty()) meta.optString("cast").trim() else ""
    val trailers = meta.optJSONArray("trailers").objects().filter { it.optString("url").isNotBlank() }.take(3)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 36.dp),
    ) {
        item(key = "detail-hero") {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(356.dp)
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            val rectJson =
                                json(
                                    "x" to b.left.toInt(),
                                    "y" to b.top.toInt(),
                                    "width" to b.width.toInt(),
                                    "height" to b.height.toInt(),
                                    "viewportWidth" to c.host.root.width.coerceAtLeast(1),
                                    "viewportHeight" to c.host.root.height.coerceAtLeast(1),
                                )
                            c.previewRect = rectJson
                            val serialized = rectJson.toString()
                            if (c.previewSession > 0 && serialized != lastPreviewRect) {
                                lastPreviewRect = serialized
                                c.task { c.call("preview-layout", json("rect" to rectJson)) }
                            }
                        }
            ) {
                if (!c.previewVisible) {
                    val detailBackdrop =
                        meta.optString("backdrop")
                            .ifBlank { meta.optString("movie_image") }
                            .ifBlank { meta.optString("poster") }
                            .ifBlank { item.poster }
                    Crossfade(
                        targetState = detailBackdrop,
                        animationSpec = tween(380),
                        label = "detail-backdrop",
                    ) { targetUrl ->
                        XuperArt(
                            url = targetUrl,
                            fallbackLabel = item.name,
                            scale = ContentScale.Crop,
                            maxWidthPx = 1280,
                            maxHeightPx = 640,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroHorizontal))
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroVertical))

                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvAction("‹ Volver") { c.back() }
                    XuperBrandMark(compact = true)
                }

                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 32.dp, vertical = 22.dp)
                        .fillMaxWidth(0.82f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(XuperColors.Accent)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                if (item.kind == "series") "XUPER TV · SERIE" else "XUPER TV · PELÍCULA",
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.sp,
                            )
                        }
                        if (ratingStr != null) {
                            Text("★ $ratingStr", color = XuperColors.AccentCyan, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        val tailFacts = listOfNotNull(yearStr, durationMin?.let { "$it min" }, genreStr).joinToString(" · ")
                        if (tailFacts.isNotBlank()) {
                            Text(tailFacts, color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(
                        meta.optString("title").ifBlank { item.name },
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (tagline.isNotBlank()) {
                        Text("«$tagline»", color = XuperColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 6.dp),
                    ) {
                        item(key = "det-play") {
                            val playLabel =
                                when {
                                    c.detailLoading && playTarget == null -> "Cargando…"
                                    historyMatch != null && !historyMatch.completed && historyMatch.position > 5 ->
                                        if (historyMatch.episode) "▶ Continuar T${historyMatch.season}·E${historyMatch.number}"
                                        else "▶ Reanudar"
                                    else -> "▶ Reproducir"
                                }
                            TvAction(
                                playLabel,
                                primary = true,
                                modifier = Modifier.focusRequester(firstFocus),
                            ) {
                                if (playTarget != null) c.play(playTarget)
                                else if (c.detailLoading) c.notice = "Cargando episodios…"
                                else c.open(item)
                            }
                        }
                        if (item.kind == "series") {
                            item(key = "det-random") {
                                TvAction("Capítulo al azar", icon = "random") {
                                    c.playRandomEpisodeOfSeries(item)
                                }
                            }
                            item(key = "det-mix") {
                                TvAction(
                                    if (c.seriesMix) "Aleatorio: Activado" else "Aleatorio: Desactivado",
                                    selected = c.seriesMix,
                                    icon = "shuffle_auto",
                                ) {
                                    c.seriesMix = !c.seriesMix
                                    c.notice = if (c.seriesMix) "Modo aleatorio activado para esta serie" else "Modo aleatorio desactivado"
                                }
                            }
                        }
                        if (c.detailError.isNotEmpty()) {
                            item(key = "det-retry") { TvAction("Reintentar ficha") { c.open(item) } }
                        }
                        if (historyMatch != null && historyMatch.position > 5 && playTarget != null) {
                            item(key = "det-start") { TvAction("Desde el inicio") { c.play(playTarget, fromStart = true) } }
                        }
                        itemsIndexed(trailers, key = { idx, t -> "det-tr-$idx-${t.optString("key")}" }) { idx, t ->
                            val label = if (idx == 0) "▶ Ver tráiler" else "▶ Tráiler ${idx + 1}"
                            TvAction(label) { c.trailer(t.optString("url")) }
                        }
                        item(key = "det-fav") {
                            TvAction(if (isFav) "En Mi lista" else "+ Mi lista", selected = isFav) {
                                c.toggleFavorite(item)
                            }
                        }
                        if (item.kind == "movie") {
                            item(key = "det-dl") { TvAction("Descargar", icon = "downloads") { c.probeDownload(item) } }
                        }
                    }
                }
            }
        }

        if (plot.isNotBlank() || director.isNotBlank() || castStr.isNotBlank()) {
            item(key = "detail-synopsis") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(XuperColors.BgDeep)
                        .padding(horizontal = 32.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (plot.isNotBlank()) {
                        Text("Sinopsis", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(plot, color = XuperColors.TextSecondary, fontSize = 14.sp, lineHeight = 21.sp)
                    }
                    if (director.isNotBlank()) {
                        Text("Dirección: $director", color = XuperColors.AccentGlow, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    if (castStr.isNotBlank()) {
                        Text("Reparto: $castStr", color = XuperColors.TextSecondary, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        if (castArray.isNotEmpty()) {
            item(key = "detail-cast") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(XuperColors.BgDeep)
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Reparto (${castArray.size})",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(castArray.take(20), key = { idx, p -> "cast-$idx-${p.optString("name")}" }) { _, person ->
                            Column(
                                modifier =
                                    Modifier
                                        .width(112.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(XuperColors.Surface)
                                        .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(14.dp)),
                            ) {
                                XuperArt(
                                    url = person.optString("photo"),
                                    fallbackLabel = person.optString("name"),
                                    scale = ContentScale.Crop,
                                    maxWidthPx = 220,
                                    maxHeightPx = 280,
                                    modifier = Modifier.fillMaxWidth().height(126.dp),
                                )
                                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        person.optString("name"),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        lineHeight = 14.sp,
                                    )
                                    val role = person.optString("character")
                                    if (role.isNotBlank()) {
                                        Text(
                                            role,
                                            color = XuperColors.TextSecondary,
                                            fontSize = 10.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            lineHeight = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (item.kind == "series") {
            item(key = "detail-seasons") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(XuperColors.BgDeep)
                        .padding(horizontal = 32.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        if (c.detailLoading && c.episodes.isEmpty()) "Cargando temporadas…"
                        else "Temporadas (${seasons.size}) · ${c.episodes.size} episodios",
                        color = XuperColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (seasons.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(seasons, key = { it }) { s ->
                                TvAction("Temporada $s (${seasonCounts[s] ?: 0})", selected = c.season == s) {
                                    c.season = s
                                }
                            }
                        }
                    }
                }
            }

            items(seasonEpisodes, key = { it.key }) { ep ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(XuperColors.BgDeep)
                        .padding(horizontal = 32.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Card(
                        onClick = { c.play(ep) },
                        modifier = Modifier.weight(1f),
                        shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
                        colors = CardDefaults.colors(containerColor = XuperColors.Surface, focusedContainerColor = XuperColors.SurfaceBright),
                        border =
                            CardDefaults.border(
                                border = Border(BorderStroke(1.dp, XuperColors.BorderSubtle), shape = RoundedCornerShape(14.dp)),
                                focusedBorder = Border(BorderStroke(2.5.dp, Color.White), shape = RoundedCornerShape(14.dp)),
                            ),
                        scale = CardDefaults.scale(focusedScale = 1.02f),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            XuperArt(
                                url = ep.poster,
                                fallbackLabel = "E${ep.number}",
                                scale = ContentScale.Crop,
                                maxWidthPx = 240,
                                maxHeightPx = 150,
                                modifier = Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(10.dp)),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "T${ep.season} · E${ep.number} — ${ep.name}",
                                    color = XuperColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text("Pulsa OK para reproducir", color = XuperColors.TextMuted, fontSize = 12.sp)
                            }
                        }
                    }
                    TvAction("Descargar", icon = "downloads") { c.probeDownload(ep) }
                }
            }
        }
    }
}

/* =========================== FULLSCREEN XUPER TV CINEMA PLAYER HUD =========================== */

@Composable
private fun TvPlayerIconButton(
    icon: String,
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    selected: Boolean = false,
    gold: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    onFocused: ((String) -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val container =
        when {
            primary -> XuperColors.Accent
            selected -> XuperColors.SelectedTint
            gold -> Color(0xCC2A1E08)
            else -> XuperColors.GlassSurface
        }
    val focusedContainer =
        when {
            gold -> XuperColors.Secondary
            primary -> Color(0xFF1F5EFF)
            else -> XuperColors.Accent
        }
    val iconTint =
        when {
            focused && gold -> Color.Black
            focused || primary -> Color.White
            gold -> XuperColors.AccentCyan
            selected -> XuperColors.AccentGlow
            else -> XuperColors.TextPrimary
        }
    val borderCol =
        when {
            gold -> XuperColors.Secondary.copy(alpha = 0.72f)
            primary || selected -> XuperColors.AccentGlow
            else -> XuperColors.BorderSubtle
        }
    Button(
        onClick = onClick,
        modifier =
            modifier
                .size(size)
                .semantics { contentDescription = label }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused?.invoke(label)
                },
        contentPadding = PaddingValues(0.dp),
        shape = ButtonDefaults.shape(CircleShape),
        colors =
            ButtonDefaults.colors(
                containerColor = container,
                contentColor = iconTint,
                focusedContainerColor = focusedContainer,
                focusedContentColor = if (gold) Color.Black else Color.White,
            ),
        border =
            ButtonDefaults.border(
                border = Border(BorderStroke(1.2.dp, borderCol), shape = CircleShape),
                focusedBorder =
                    Border(
                        BorderStroke(2.6.dp, if (gold) XuperColors.AccentCyan else XuperColors.AccentGlow),
                        shape = CircleShape,
                    ),
            ),
        scale = ButtonDefaults.scale(focusedScale = 1.12f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            XuperIcon(icon, iconTint, size = if (primary) 24.dp else 20.dp)
        }
    }
}

@Composable
private fun PlayerView(c: NativeTvController) {
    val item = c.player ?: return
    val p = c.playback
    val state = c.playbackState
    val isLive = item.kind == "live"
    val firstFocus = remember(item.key) { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val isFav = c.favorite(item)
    val nextEpisode =
        remember(item.key, c.episodes) {
            if (item.episode) RandomEpisodePolicy.sequential(item, c.episodes) else null
        }
    var focusedControlLabel by remember(item.key) { mutableStateOf("") }

    LaunchedEffect(c.chrome, state) {
        if (state == "error") runCatching { retryFocus.requestFocus() }
        else if (c.chrome) runCatching { firstFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize()) {
        if (state == "connecting" || state == "buffering") {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(XuperColors.GlassSurface)
                    .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = XuperColors.AccentGlow, strokeWidth = 2.5.dp)
                    Text(
                        if (state == "connecting") "Conectando señal…" else "Cargando búfer…",
                        color = XuperColors.TextPrimary,
                        fontSize = 14.sp,
                    )
                }
            }
        }

        if (state == "error") {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 480.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(XuperColors.BgElevated.copy(alpha = 0.96f))
                    .border(1.5.dp, XuperColors.Danger.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("No se pudo reproducir", color = XuperColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(
                    p.optString("error").ifBlank { "Comprueba la conexión o prueba otra señal." },
                    color = XuperColors.TextSecondary,
                    fontSize = 14.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvAction("Reintentar", primary = true, modifier = Modifier.focusRequester(retryFocus)) { c.play(item) }
                    if (isLive && c.signals.size > 1) {
                        val curIdx = c.signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                        val alt = c.signals[(curIdx + 1) % c.signals.size]
                        TvAction("Otra señal") { c.play(alt) }
                        if (item.sourceType == "sports") {
                            TvAction("Elegir señal") { c.modal = "sports-signals" }
                        }
                    }
                    TvAction("Cerrar") { c.task { c.stop() } }
                }
            }
        }

        // Always keep next-episode countdown visible even when HUD auto-hides!
        if (c.nextSeconds > 0) {
            Row(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(XuperColors.BgElevated.copy(alpha = 0.94f))
                    .border(1.5.dp, XuperColors.AccentGlow, RoundedCornerShape(16.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Siguiente episodio en ${c.nextSeconds}s",
                    color = XuperColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                TvPlayerIconButton(
                    icon = "close",
                    label = "Cancelar",
                    size = 38.dp,
                ) {
                    c.nextJob?.cancel()
                    c.nextSeconds = 0
                }
            }
        }

        // Quick visual feedback toast for blind D-pad seek/pause (-15s / +15s / Pausado).
        val seekMsg = c.seekToast
        if (seekMsg.isNotEmpty()) {
            LaunchedEffect(seekMsg) {
                delay(900)
                if (c.seekToast == seekMsg) c.seekToast = ""
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(XuperColors.GlassSurface)
                    .border(1.dp, XuperColors.AccentGlow, RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Text(seekMsg, color = XuperColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        val isSports = item.sourceType == "sports"
        // Translucent Side Channel Drawer over playing Live TV (opened via Left arrow or Guide icon).
        if (c.liveDrawerOpen && isLive && !isSports) {
            TvLiveSideDrawer(c, current = item)
        }

        // Premium XUPER TV Icon-Only Cinema Player HUD with smooth fade
        AnimatedVisibility(
            visible = c.chrome && !c.liveDrawerOpen && state != "error",
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Top cinema gradient bar (icon back + title + icon favorite)
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(XuperBrushes.HudTop)
                        .padding(horizontal = 36.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    TvPlayerIconButton(
                        icon = "back",
                        label = "Volver",
                        onFocused = { focusedControlLabel = it },
                    ) { c.task { c.stop() } }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (isLive) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(XuperColors.LiveRed)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("EN VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                }
                            }
                            Text(
                                item.name,
                                color = XuperColors.TextPrimary,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val tech =
                            listOfNotNull(
                                if (item.episode) "Temporada ${item.season} · Episodio ${item.number}" else if (isLive) "Transmisión en directo" else "Película",
                                p.optInt("height").takeIf { it > 0 }?.let { "${it}p" },
                            ).joinToString(" · ")
                        Text(tech, color = XuperColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    if (item.kind != "recording" && !isSports) {
                        TvPlayerIconButton(
                            icon = if (isFav) "favorite_filled" else "favorites",
                            label = if (isFav) "En Mi lista" else "Añadir a Mi lista",
                            selected = isFav,
                            onFocused = { focusedControlLabel = it },
                        ) { c.toggleFavorite(item) }
                    }
                }

                // Bottom Cinema Gradient Bar — 100% Pure Native Vector Icons (zero text clutter, zero emojis)
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(XuperBrushes.HudBottom)
                        .padding(horizontal = 36.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!isLive) {
                        TvPlayerProgressBar(c)
                    }

                    // Discreet dynamic caption for the currently focused icon
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!isLive) {
                                item(key = "ctrl-rw") {
                                    TvPlayerIconButton(
                                        icon = "rewind",
                                        label = "Retroceder 15 s",
                                        onFocused = { focusedControlLabel = it },
                                    ) {
                                        val pos = c.playbackPosition.takeIf { it.isFinite() } ?: 0.0
                                        c.control("seek", (pos - 15.0).coerceAtLeast(0.0))
                                    }
                                }
                                item(key = "ctrl-play") {
                                    TvPlayerIconButton(
                                        icon = if (state == "paused") "play" else "pause",
                                        label = if (state == "paused") "Reanudar" else "Pausar",
                                        primary = true,
                                        size = 56.dp,
                                        modifier = Modifier.focusRequester(firstFocus),
                                        onFocused = { focusedControlLabel = it },
                                    ) { c.control("pause", state != "paused") }
                                }
                                item(key = "ctrl-ff") {
                                    TvPlayerIconButton(
                                        icon = "forward",
                                        label = "Adelantar 15 s",
                                        onFocused = { focusedControlLabel = it },
                                    ) {
                                        val pos = c.playbackPosition.takeIf { it.isFinite() } ?: 0.0
                                        val dur = c.playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                                        c.control("seek", (pos + 15.0).coerceAtMost(dur))
                                    }
                                }
                                // Series controls: Next Episode + Instant Random Episode + Continuous Random Mode Toggle + Episodes List
                                if (nextEpisode != null || (item.episode && c.episodeMix)) {
                                    item(key = "ctrl-next") {
                                        TvPlayerIconButton(
                                            icon = "next",
                                            label = if (c.episodeMix) "Siguiente episodio (al azar)" else "Siguiente episodio",
                                            onFocused = { focusedControlLabel = it },
                                        ) {
                                            if (c.episodeMix) {
                                                if (c.randomSession) c.random("series", continueSession = true)
                                                else c.playRandomEpisodeOfSeries()
                                            } else if (nextEpisode != null) {
                                                c.play(nextEpisode, fromRandom = false)
                                            }
                                        }
                                    }
                                }
                                if (item.episode) {
                                    item(key = "ctrl-random-ep") {
                                        TvPlayerIconButton(
                                            icon = "random",
                                            label = "Capítulo al azar",
                                            gold = true,
                                            onFocused = { focusedControlLabel = it },
                                        ) {
                                            c.playRandomEpisodeOfSeries()
                                        }
                                    }
                                    item(key = "ctrl-random-toggle") {
                                        TvPlayerIconButton(
                                            icon = "shuffle_auto",
                                            label = if (c.episodeMix) "Modo aleatorio: Activado" else "Modo aleatorio: Desactivado",
                                            selected = c.episodeMix,
                                            onFocused = { focusedControlLabel = it },
                                        ) {
                                            c.toggleRandomMix()
                                        }
                                    }
                                }
                                if (item.episode && c.episodes.isNotEmpty()) {
                                    item(key = "ctrl-episodes") {
                                        TvPlayerIconButton(
                                            icon = "episodes",
                                            label = "Episodios",
                                            onFocused = { focusedControlLabel = it },
                                        ) {
                                            c.modal = "episodes"
                                            c.activity()
                                        }
                                    }
                                }
                            } else if (isSports) {
                                if (c.signals.size > 1) {
                                    item(key = "ctrl-sports-signals") {
                                        val curIdx = c.signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        TvPlayerIconButton(
                                            icon = "signal",
                                            label = "Elegir señal (${curIdx + 1}/${c.signals.size})",
                                            primary = true,
                                            size = 54.dp,
                                            modifier = Modifier.focusRequester(firstFocus),
                                            onFocused = { focusedControlLabel = it },
                                        ) {
                                            c.modal = "sports-signals"
                                            c.activity()
                                        }
                                    }
                                    item(key = "ctrl-signal-cycle") {
                                        val curIdx = c.signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        val nextSig = c.signals[(curIdx + 1) % c.signals.size]
                                        TvPlayerIconButton(
                                            icon = "next",
                                            label = "Siguiente señal",
                                            onFocused = { focusedControlLabel = it },
                                        ) { if (nextSig.id != item.id) c.play(nextSig) }
                                    }
                                }
                            } else {
                                item(key = "ctrl-channels") {
                                    TvPlayerIconButton(
                                        icon = "guide",
                                        label = "Guía de canales",
                                        primary = true,
                                        size = 54.dp,
                                        modifier = Modifier.focusRequester(firstFocus),
                                        onFocused = { focusedControlLabel = it },
                                    ) {
                                        c.chrome = false
                                        c.liveDrawerOpen = true
                                    }
                                }
                                item(key = "ctrl-multi") {
                                    TvPlayerIconButton(
                                        icon = "multi",
                                        label = "Multipantalla",
                                        onFocused = { focusedControlLabel = it },
                                    ) { c.openMultiScreen(item) }
                                }
                                if (p.optBoolean("dvr")) {
                                    item(key = "ctrl-golive") {
                                        TvPlayerIconButton(
                                            icon = "golive",
                                            label = "Ir al directo",
                                            onFocused = { focusedControlLabel = it },
                                        ) { c.control("go-live") }
                                    }
                                }
                                if (c.signals.size > 1) {
                                    item(key = "ctrl-signal-cycle") {
                                        val curIdx = c.signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                        val nextSig = c.signals[(curIdx + 1) % c.signals.size]
                                        TvPlayerIconButton(
                                            icon = "signal",
                                            label = "Cambiar señal (${curIdx + 1}/${c.signals.size})",
                                            onFocused = { focusedControlLabel = it },
                                        ) { if (nextSig.id != item.id) c.play(nextSig) }
                                    }
                                }
                            }

                            item(key = "ctrl-audio") {
                                TvPlayerIconButton(
                                    icon = "audio",
                                    label = "Audio",
                                    modifier = if (isSports && c.signals.size <= 1) Modifier.focusRequester(firstFocus) else Modifier,
                                    onFocused = { focusedControlLabel = it },
                                ) {
                                    c.modal = "audio"
                                    c.activity()
                                }
                            }
                            if (!isLive) {
                                item(key = "ctrl-subs") {
                                    TvPlayerIconButton(
                                        icon = "subtitle",
                                        label = "Subtítulos",
                                        onFocused = { focusedControlLabel = it },
                                    ) {
                                        c.modal = "subtitle"
                                        c.activity()
                                    }
                                }
                            }
                            // Recording is ONLY available for Live TV — never on VOD movies/series or sports streams
                            if (isLive && !isSports) {
                                item(key = "ctrl-record") {
                                    TvPlayerIconButton(
                                        icon = "recordings",
                                        label = "Grabar",
                                        onFocused = { focusedControlLabel = it },
                                    ) {
                                        c.modal = "record"
                                        c.activity()
                                    }
                                }
                            }
                        }

                        if (focusedControlLabel.isNotBlank()) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(XuperColors.GlassSurface)
                                    .border(1.dp, XuperColors.AccentGlow.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    focusedControlLabel,
                                    color = XuperColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Translucent left-side channel drawer for instant zapping while watching Live TV. */
@Composable
private fun TvLiveSideDrawer(c: NativeTvController, current: TvItem) {
    val channels = remember(c.catalogs["live"], c.prefs) { c.allowed("live") }
    val listState = rememberLazyListState()
    val activeFocus = remember { FocusRequester() }
    val currentIndex = remember(channels, current.id) { channels.indexOfFirst { it.id == current.id }.coerceAtLeast(0) }

    LaunchedEffect(currentIndex) {
        if (channels.isNotEmpty()) {
            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
            withFrameNanos {}
            runCatching { activeFocus.requestFocus() }
        }
    }

    Column(
        modifier =
            Modifier
                .fillMaxHeight()
                .width(340.dp)
                .background(Color(0xF00A0A0D))
                .border(BorderStroke(1.dp, XuperColors.BorderSubtle))
                .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(XuperColors.LiveRed))
                Text("Canales en vivo", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            TvAction("Cerrar") { c.liveDrawerOpen = false }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(channels, key = { _, ch -> ch.key }) { idx, ch ->
                val isPlaying = ch.id == current.id
                TvAction(
                    label = "${(idx + 1).toString().padStart(2, '0')} · ${ch.name}",
                    selected = isPlaying,
                    primary = isPlaying,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .let { if (idx == currentIndex) it.focusRequester(activeFocus) else it },
                ) {
                    c.liveDrawerOpen = false
                    if (!isPlaying) c.play(ch)
                }
            }
        }
    }
}

/** Netflix-style D-pad scrubbable timeline with glowing white thumb and remaining time. */
@Composable
private fun TvPlayerProgressBar(c: NativeTvController) {
    val pos = c.playbackPosition.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
    val dur = c.playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    val frac = if (dur > 0.0) (pos / dur).toFloat().coerceIn(0f, 1f) else 0f
    val remaining = (dur - pos).coerceAtLeast(0.0)
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && dur > 0.0) {
                        when (ev.key) {
                            Key.DirectionLeft -> {
                                c.control("seek", (pos - 15.0).coerceAtLeast(0.0))
                                true
                            }
                            Key.DirectionRight -> {
                                c.control("seek", (pos + 15.0).coerceAtMost(dur))
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .focusable()
                .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.CenterStart) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (focused) 7.dp else 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.26f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(frac)
                        .fillMaxHeight()
                        .background(XuperBrushes.FocusGlow)
                )
            }
            if (dur > 0.0) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (frac > 0.005f) Spacer(Modifier.weight(frac.coerceAtMost(0.995f)))
                    Box(
                        Modifier
                            .size(if (focused) 16.dp else 11.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(2.dp, XuperColors.AccentGlow, CircleShape)
                    )
                    if (frac < 0.995f) Spacer(Modifier.weight((1f - frac).coerceAtLeast(0.005f)))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(xuperClock(pos), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (focused) {
                Text("Izquierda / Derecha para retroceder o adelantar 15 s", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Text("-${xuperClock(remaining)}", color = XuperColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/* =========================== RECORDINGS, DOWNLOADS & SETTINGS =========================== */

@Composable
private fun RecordingsView(c: NativeTvController) {
    LaunchedEffect(Unit) { runCatching { c.reloadRecords() } }
    val folderPath = remember { runCatching { c.host.recordingLibrary.folder().name }.getOrDefault("Grabaciones") }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        contentPadding = PaddingValues(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "rec-head") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Grabaciones", color = XuperColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("Carpeta local: $folderPath", color = XuperColors.TextSecondary, fontSize = 12.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (c.host.recorder?.running == true) {
                        TvAction("Detener grabación", danger = true) { c.task { c.call("record-stop"); c.reloadRecords() } }
                    }
                    TvAction("Actualizar") { c.task { c.reloadRecords() } }
                }
            }
        }
        if (c.records.isEmpty()) {
            item(key = "rec-empty") {
                Column(Modifier.padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Aún no tienes grabaciones guardadas en este perfil.", color = XuperColors.TextSecondary)
                    TvAction("Ir a TV en vivo", primary = true) { c.navigate("live") }
                }
            }
        } else {
            items(c.records, key = { it.optString("id") }) { job ->
                val stateLabel = xuperRecordingState(job.optString("state"))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(XuperColors.Surface)
                        .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(job.optString("name", "Grabación"), color = XuperColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(stateLabel, color = XuperColors.AccentGlow, fontSize = 12.sp)
                    }
                    if (job.optString("state") == "available") {
                        TvAction("▶ Ver", primary = true) { c.recording("open", job) }
                    }
                    TvAction("Eliminar", danger = true) {
                        c.modalData = job
                        c.modal = "record-delete"
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadsView(c: NativeTvController) {
    LaunchedEffect(Unit) {
        c.task { c.download = c.call("download-status") as JSONObject }
    }
    val d = c.download
    val running = d.optBoolean("running")
    val progress = d.optInt("progress", 0).coerceIn(0, 100)
    val name = d.optString("name").ifBlank { "No hay descargas recientes" }
    val mb = d.optLong("bytes", 0L) / (1024.0 * 1024.0)
    val err = d.optString("error").takeIf { it.isNotBlank() && it != "null" }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Descargas", color = XuperColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(XuperColors.Surface)
                .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(18.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(name, color = XuperColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (running || progress > 0) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                    color = XuperColors.AccentGlow,
                    trackColor = Color.White.copy(alpha = 0.14f),
                )
                Text(
                    "$progress% · ${String.format(Locale.US, "%.1f", mb)} MB · ${xuperRecordingState(d.optString("state"))}",
                    color = XuperColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
            if (err != null) {
                Text(err, color = XuperColors.Danger, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (running) {
                    TvAction("Cancelar descarga", danger = true) {
                        c.task { c.download = c.call("download-cancel") as JSONObject }
                    }
                }
                TvAction("Actualizar estado") {
                    c.task { c.download = c.call("download-status") as JSONObject }
                }
                TvAction("Explorar películas") { c.navigate("movie") }
            }
        }
    }
}

@Composable
private fun SettingsView(c: NativeTvController) {
    val autoplay = c.prefs.optBoolean("autoplay", true)
    val subsOff = c.prefs.optBoolean("subtitlesOff", true)
    val renderCompat = c.prefs.optString("renderMode") == "compatible"
    val bufferSec = (c.prefs.optInt("bufferMs", 10000) / 1000).coerceIn(2, 30)
    val parental = c.prefs.optJSONObject("parental") ?: JSONObject()
    val parentalOn = parental.optBoolean("enabled")
    val profiles = remember(c.prefs) { c.prefs.optJSONArray("profiles").objects() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 32.dp).testTag("tv-settings"),
        contentPadding = PaddingValues(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "set-head") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Ajustes", color = XuperColors.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("XUPER TV ${BuildConfig.VERSION_NAME} · Biblioteca local sin cuenta", color = XuperColors.TextSecondary, fontSize = 13.sp)
            }
        }

        item(key = "set-playback") {
            SettingsSectionCard("Reproducción", "Ajusta motor de vídeo, búfer, subtítulos y reproducción continua.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvAction(if (autoplay) "Autoplay: Activado" else "Autoplay: Desactivado", selected = autoplay) {
                        c.setting("autoplay", !autoplay)
                    }
                    TvAction(if (subsOff) "Subtítulos: Apagados" else "Subtítulos: Automáticos", selected = !subsOff) {
                        c.setting("subtitlesOff", !subsOff)
                    }
                    TvAction(if (renderCompat) "Motor: VLC compatible" else "Motor: Media3 nativo", selected = !renderCompat) {
                        c.setting("renderMode", if (renderCompat) "smooth" else "compatible")
                    }
                    TvAction("Búfer: ${bufferSec}s") { c.modal = "buffer" }
                }
            }
        }

        item(key = "set-profiles") {
            SettingsSectionCard("Perfiles (${profiles.size}/5)", "Cada perfil conserva su propia lista, historial y ajustes.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvAction("Cambiar perfil", icon = "profiles") { c.route = "profiles" }
                    TvAction("Nuevo perfil") { c.modalData = JSONObject(); c.modal = "profile-create" }
                    profiles.forEach { p ->
                        TvAction("PIN · ${p.optString("name")}") {
                            c.modalData = p
                            c.modal = "profile-pin"
                        }
                    }
                }
            }
        }

        item(key = "set-parental") {
            SettingsSectionCard(
                "Control parental · ${if (parentalOn) "Activado" else "Desactivado"}",
                "Protege categorías o canales con un PIN de 4 dígitos.",
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvAction(if (parentalOn) "Desactivar / configurar" else "Activar control parental", selected = parentalOn) {
                        c.modal = "parental-enabled"
                    }
                    TvAction("Cambiar PIN parental") { c.modal = "parental-pin" }
                    TvAction("Bloquear categorías") { c.modal = "parental-categories" }
                    TvAction("Bloquear canales") { c.modal = "parental-channels" }
                }
            }
        }

        item(key = "set-catalog") {
            SettingsSectionCard("Catálogo y red", "Actualiza tu biblioteca local o comprueba la conexión con el servidor XUPER TV.") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvAction("Recargar biblioteca", primary = true) { c.reloadLibrary() }
                    TvAction("Probar conexión") { c.testNetwork() }
                    TvAction("Licencias y créditos") { c.modal = "licenses" }
                }
            }
        }

        item(key = "set-about") {
            SettingsSectionCard("Acerca de XUPER TV", "Versión ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE}) · Modo Android TV.") {
                Text(
                    "Los favoritos, el historial y los perfiles se guardan localmente en este dispositivo.",
                    color = XuperColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(XuperColors.Surface)
            .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(18.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = XuperColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = XuperColors.TextSecondary, fontSize = 13.sp)
        content()
    }
}

/* =========================== ALL 22 LOCALIZED TV MODALS =========================== */

@Composable
private fun TvModalHost(c: NativeTvController) {
    val modal = c.modal
    val modalKey = remember(modal, c.modalData) { "$modal:${c.modalData}" }
    var text by remember(modalKey) { mutableStateOf(c.modalData.optString("query")) }
    var pin by remember(modalKey) { mutableStateOf("") }
    var newPin by remember(modalKey) { mutableStateOf("") }
    var name by remember(modalKey) { mutableStateOf(c.modalData.optString("name")) }
    var avatar by remember(modalKey) { mutableIntStateOf(c.modalData.optInt("avatar", 0).coerceIn(0, 9)) }
    var confirmDelete by remember(modalKey) { mutableStateOf(false) }
    var minutes by remember(modalKey) { mutableStateOf(c.modalData.optInt("minutes", 30).toString()) }
    var quality by remember(modalKey) { mutableStateOf("original") }
    var size by remember(modalKey) { mutableStateOf("") }
    val firstFocus = remember(modalKey) { FocusRequester() }
    LaunchedEffect(modalKey) {
        delay(60)
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = { c.modal = "" },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier =
                Modifier
                    .width(660.dp)
                    .heightIn(min = 180.dp, max = 440.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(XuperBrushes.DialogSurface)
                    .border(1.5.dp, XuperColors.BorderStrong, RoundedCornerShape(22.dp))
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    xuperModalTitle(modal),
                    color = XuperColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                TvAction("Cerrar") { c.modal = "" }
            }
            HorizontalDivider(color = XuperColors.BorderSubtle)

            when (modal) {
                "network" -> {
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(c.diagnostics, color = XuperColors.TextSecondary, fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvAction("Probar de nuevo", primary = true, modifier = Modifier.focusRequester(firstFocus)) { c.testNetwork() }
                            TvAction("Calidad HD (720p)") { c.task { c.call("native-quality", json("maxHeight" to 720)); c.notice = "Calidad máxima: 720p" } }
                            TvAction("Calidad automática") { c.task { c.call("native-quality", json("maxHeight" to Int.MAX_VALUE)); c.notice = "Calidad automática restaurada" } }
                        }
                    }
                }

                "profile-select", "unlock" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            if (modal == "unlock") "Introduce el PIN parental de 4 dígitos para desbloquear."
                            else "Introduce el PIN de ${c.modalData.optString("name", "este perfil")}.",
                            color = XuperColors.TextSecondary,
                            fontSize = 14.sp,
                        )
                        TvField(
                            "PIN (4 dígitos)",
                            pin,
                            { if (it.length <= 8) pin = it.filter(Char::isDigit) },
                            secret = true,
                            numeric = true,
                            modifier = Modifier.focusRequester(firstFocus),
                            onAction = {
                                if (modal == "unlock") c.unlock(pin) else c.selectProfile(c.modalData, pin)
                            },
                        )
                        TvAction("Confirmar", primary = true) {
                            if (modal == "unlock") c.unlock(pin) else c.selectProfile(c.modalData, pin)
                        }
                    }
                }

                "profile-create", "profile-edit" -> {
                    val isEdit = modal == "profile-edit"
                    val hasPin = c.modalData.optBoolean("hasPin")
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TvField("Nombre del perfil", name, { if (it.length <= 32) name = it }, modifier = Modifier.focusRequester(firstFocus))
                        Text("Elige un avatar", color = XuperColors.TextSecondary, fontSize = 13.sp)
                        XuperAvatarPicker(selected = avatar, onSelect = { avatar = it })
                        if (isEdit && hasPin) {
                            TvField("PIN actual del perfil", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvAction("Guardar", primary = true) {
                                c.profileAction(
                                    action = if (isEdit) "update" else "create",
                                    id = c.modalData.optString("id"),
                                    name = name,
                                    avatar = avatar,
                                    pin = pin,
                                )
                            }
                            if (isEdit) {
                                if (!confirmDelete) {
                                    TvAction("Eliminar perfil", danger = true) { confirmDelete = true }
                                } else {
                                    TvAction("Confirmar eliminación", danger = true) {
                                        c.profileAction("delete", id = c.modalData.optString("id"), pin = pin)
                                    }
                                }
                            }
                        }
                    }
                }

                "profile-pin", "parental-pin" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Usa 4 dígitos numéricos. Deja el nuevo PIN vacío para quitarlo.",
                            color = XuperColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                        TvField("PIN actual (si existe)", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true, modifier = Modifier.focusRequester(firstFocus))
                        TvField("Nuevo PIN", newPin, { if (it.length <= 6) newPin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                        TvAction("Guardar PIN", primary = true) {
                            c.pin(
                                action = if (modal == "parental-pin") "parental" else "profile",
                                old = pin,
                                next = newPin,
                                targetProfileId = c.modalData.optString("id"),
                            )
                        }
                    }
                }

                "parental-enabled" -> {
                    val parentalOn = c.prefs.optJSONObject("parental")?.optBoolean("enabled") == true
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Estado actual: ${if (parentalOn) "Activado" else "Desactivado"}.",
                            color = XuperColors.AccentGlow,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TvField("PIN parental", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true, modifier = Modifier.focusRequester(firstFocus))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvAction("Activar", primary = !parentalOn, selected = parentalOn) { c.parentalEnabled(true, pin) }
                            TvAction("Desactivar", primary = parentalOn, selected = !parentalOn) { c.parentalEnabled(false, pin) }
                        }
                    }
                }

                "parental-categories" -> {
                    val blockedCats = c.prefs.optJSONObject("parental")?.optJSONObject("blockedCategories") ?: JSONObject()
                    val allCats =
                        remember(c.categories) {
                            listOf("live" to "TV en vivo", "movie" to "Películas", "series" to "Series").flatMap { (k, kLabel) ->
                                c.categories[k].orEmpty().map { Triple(k, kLabel, it) }
                            }
                        }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvField("PIN parental para modificar", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true, modifier = Modifier.focusRequester(firstFocus))
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(allCats, key = { "${it.first}:${it.third.optString("category_id")}" }) { (kindKey, kindLabel, cat) ->
                                val cid = cat.optString("category_id")
                                val arr = blockedCats.optJSONArray(kindKey)
                                val isBlocked = arr != null && (0 until arr.length()).any { arr.optString(it) == cid }
                                TvAction(
                                    "$kindLabel · ${cat.optString("category_name")} · ${if (isBlocked) "Bloqueada" else "Permitida"}",
                                    selected = isBlocked,
                                    danger = isBlocked,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { c.parentalBlock(null, kindKey, cid, pin) }
                            }
                        }
                    }
                }

                "parental-channels" -> {
                    val blockedIds =
                        remember(c.prefs) {
                            val arr = c.prefs.optJSONObject("parental")?.optJSONArray("blockedChannels")
                            if (arr == null) emptySet() else (0 until arr.length()).map { arr.optString(it) }.toSet()
                        }
                    val needle = remember(text) { normalized(text.trim()) }
                    val channels =
                        remember(c.catalogs["live"], needle) {
                            c.catalogs["live"].orEmpty()
                                .asSequence()
                                .filter { needle.isEmpty() || it.searchName.contains(needle) }
                                .take(80)
                                .toList()
                        }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvField("Buscar canal", text, { text = it }, modifier = Modifier.weight(1f).focusRequester(firstFocus))
                            TvField("PIN parental", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true, modifier = Modifier.width(180.dp))
                        }
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(channels, key = { it.key }) { ch ->
                                val isBlocked = ch.id in blockedIds
                                TvAction(
                                    "${ch.name} · ${if (isBlocked) "Bloqueado" else "Permitido"}",
                                    selected = isBlocked,
                                    danger = isBlocked,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { c.parentalBlock(ch, pin = pin) }
                            }
                        }
                    }
                }

                "channels" -> {
                    val needle = remember(text) { normalized(text.trim()) }
                    val channels =
                        remember(c.catalogs["live"], c.prefs, needle) {
                            c.allowed("live")
                                .asSequence()
                                .filter { needle.isEmpty() || it.searchName.contains(needle) }
                                .take(80)
                                .toList()
                        }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvField("Buscar canal en vivo", text, { text = it }, modifier = Modifier.focusRequester(firstFocus))
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(channels, key = { it.key }) { ch ->
                                TvAction(
                                    ch.name,
                                    selected = c.player?.id == ch.id,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    c.modal = ""
                                    c.play(ch)
                                }
                            }
                        }
                    }
                }

                "episodes" -> {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(c.episodes, key = { _, ep -> ep.key }) { idx, ep ->
                            TvAction(
                                "T${ep.season} · E${ep.number} — ${ep.name}",
                                selected = c.player?.key == ep.key,
                                modifier = (if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier).fillMaxWidth(),
                            ) {
                                c.modal = ""
                                c.play(ep)
                            }
                        }
                    }
                }

                "audio", "subtitle" -> {
                    val isSub = modal == "subtitle"
                    val tracks =
                        remember(c.playback, isSub) {
                            c.playback.optJSONArray(if (isSub) "subtitleTracks" else "audioTracks").objects()
                        }
                    val currentId = c.playback.optInt(if (isSub) "subtitleTrack" else "audioTrack", -1)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isSub) {
                            item(key = "sub-off") {
                                TvAction(
                                    "Desactivar subtítulos",
                                    selected = currentId < 0,
                                    modifier = Modifier.fillMaxWidth().focusRequester(firstFocus),
                                ) {
                                    c.control("subtitle", -1)
                                    c.modal = ""
                                }
                            }
                        }
                        if (tracks.isEmpty()) {
                            item(key = "tracks-empty") {
                                Text(
                                    if (isSub) "Este contenido no incluye pistas de subtítulos."
                                    else "Solo hay una pista de audio disponible.",
                                    color = XuperColors.TextSecondary,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                )
                            }
                        } else {
                            itemsIndexed(tracks, key = { idx, t -> "${t.optInt("id", idx)}-$idx" }) { idx, t ->
                                val id = t.optInt("id", idx)
                                TvAction(
                                    t.optString("name", "Pista ${idx + 1}"),
                                    selected = id == currentId,
                                    modifier = (if (!isSub && idx == 0) Modifier.focusRequester(firstFocus) else Modifier).fillMaxWidth(),
                                ) {
                                    c.control(if (isSub) "subtitle" else "audio", id)
                                    c.modal = ""
                                }
                            }
                        }
                    }
                }

                "buffer" -> {
                    val currentMs = c.prefs.optInt("bufferMs", 10000)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Un búfer mayor evita cortes en redes lentas pero aumenta el tiempo inicial.", color = XuperColors.TextSecondary, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(5, 10, 15, 20, 30).forEachIndexed { idx, sec ->
                                val ms = sec * 1000
                                TvAction(
                                    "${sec} s",
                                    selected = currentMs == ms,
                                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                ) {
                                    c.setting("bufferMs", ms)
                                    c.modal = ""
                                }
                            }
                        }
                    }
                }

                "download-probe" -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = XuperColors.AccentGlow, strokeWidth = 2.5.dp)
                        Text("Analizando duración y tamaño del vídeo…", color = XuperColors.TextSecondary)
                    }
                }

                "download" -> {
                    val source = c.modalData.optJSONObject("source") ?: JSONObject()
                    val estimated = remember(source, quality, size) {
                        runCatching { DownloadPolicy.plan(source, quality, size.toDoubleOrNull() ?: 0.0) }.getOrDefault(JSONObject())
                    }
                    val estMb = estimated.optLong("estimatedBytes", 0L) / (1024.0 * 1024.0)
                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Destino: carpeta local XUPER-TV/Downloads", color = XuperColors.TextSecondary, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("original" to "Original", "1080" to "1080p", "720" to "720p", "480" to "480p").forEachIndexed { idx, (k, lbl) ->
                                TvAction(lbl, selected = quality == k, modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier) { quality = k }
                            }
                        }
                        TvField("Tamaño objetivo en MB (opcional)", size, { size = it.filter { ch -> ch.isDigit() || ch == '.' } }, numeric = true)
                        if (estMb > 0.0) {
                            Text("Tamaño estimado: ${String.format(Locale.US, "%.0f", estMb)} MB", color = XuperColors.AccentGlow, fontSize = 13.sp)
                        }
                        TvAction("Iniciar descarga", primary = true) {
                            c.startDownload(quality, size.toDoubleOrNull() ?: 0.0)
                        }
                    }
                }

                "record" -> {
                    val isRec = c.host.recorder?.running == true
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvField("Duración en minutos (1–240)", minutes, { minutes = it.filter(Char::isDigit) }, numeric = true, modifier = Modifier.focusRequester(firstFocus))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!isRec) {
                                TvAction("Iniciar grabación", primary = true) {
                                    c.record((minutes.toIntOrNull() ?: 30).coerceIn(1, 240))
                                }
                            } else {
                                TvAction("Detener grabación", danger = true) {
                                    c.task { c.call("record-stop"); c.modal = "" }
                                }
                            }
                        }
                    }
                }

                "sports-signals" -> {
                    val activeId = c.player?.id.orEmpty()
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(c.signals, key = { idx, sig -> "${sig.id}-$idx" }) { idx, sig ->
                            val isCurrent = sig.id == activeId
                            val label = sig.originalName.ifBlank { sig.category.ifBlank { "Señal ${idx + 1}" } }
                            val suffix = if (sig.quality.contains("DRM")) " · DRM" else ""
                            TvAction(
                                "${idx + 1}. $label$suffix",
                                selected = isCurrent,
                                primary = isCurrent,
                                modifier = Modifier.fillMaxWidth().let { if (idx == 0) it.focusRequester(firstFocus) else it },
                            ) {
                                c.modal = ""
                                c.play(sig)
                            }
                        }
                    }
                }

                "record-delete" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("¿Eliminar \"${c.modalData.optString("name", "esta grabación")}\" del dispositivo?", color = XuperColors.TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvAction("Eliminar", danger = true, modifier = Modifier.focusRequester(firstFocus)) {
                                c.recording("delete", c.modalData)
                                c.modal = ""
                            }
                            TvAction("Cancelar") { c.modal = "" }
                        }
                    }
                }

                "licenses" -> {
                    val creditLines = remember {
                        listOf(
                            "XUPER TV Android · Versión ${BuildConfig.VERSION_NAME}",
                            "Interfaz nativa Kotlin + Jetpack Compose for TV.",
                            "Núcleo de normalización e indexación en Rust (JNI).",
                            "Reproducción multimedia mediante AndroidX Media3 / ExoPlayer y libVLC.",
                            "Procesamiento de descargas y grabaciones locales mediante FFmpegKit.",
                            "Todos los perfiles, favoritos e historial permanecen en el dispositivo.",
                        )
                    }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(creditLines, key = { idx, _ -> idx }) { idx, line ->
                            TvAction(
                                line,
                                modifier = (if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier).fillMaxWidth(),
                            ) {}
                        }
                    }
                }

                else -> {
                    Text(
                        "Esta opción no está disponible en esta edición.",
                        color = XuperColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}
