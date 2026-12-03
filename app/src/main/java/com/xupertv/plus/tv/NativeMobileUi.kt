@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.xupertv.plus.tv

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val mobileColorScheme =
    darkColorScheme(
        primary = XuperColors.Accent,
        onPrimary = Color.White,
        background = XuperColors.BgDeep,
        surface = XuperColors.Surface,
        onSurface = XuperColors.TextPrimary,
        onSurfaceVariant = XuperColors.TextSecondary,
        error = XuperColors.Danger,
    )

/** Root Mobile/Tablet Compose entry point (called by NativeTvController when !host.television). */
@Composable
internal fun NativeMobileApp(c: NativeTvController) {
    MaterialTheme(colorScheme = mobileColorScheme) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
        val pages = rememberSaveableStateHolder()
        val showPlayerOverlay = c.player != null && !c.miniPlayer
        Box(Modifier.fillMaxSize()) {
            if (c.splashIntroActive && c.player == null) {
                XuperSplashScreen(
                    statusMessage = "Preparando XUPER TV…",
                    canFinish = c.route != "boot",
                    onFinished = { c.splashIntroActive = false },
                )
            } else {
            if (!showPlayerOverlay && !c.previewVisible) {
                Box(Modifier.fillMaxSize().background(XuperBrushes.RootBackdrop))
            }
            if (!showPlayerOverlay) {
                when (c.route) {
                    "boot" -> MobileSplash("Iniciando XUPER TV…")
                    "loading" -> MobileLoadingScreen(c)
                    "profiles" -> MobileProfilesView(c)
                    "welcome" -> MobileWelcomeView(c)
                    "detail" -> MobileDetailView(c)
                    else -> pages.SaveableStateProvider("browse") { MobileBrowseView(c) }
                }
            } else {
                MobilePlayerView(c)
            }
            }

            if (c.trailerId.isNotEmpty()) {
                TrailerOverlay(c, false)
            }

            if (c.busy) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 14.dp, end = 16.dp)
                        .clip(CircleShape)
                        .background(XuperColors.BgElevated.copy(alpha = 0.92f))
                        .border(1.dp, XuperColors.BorderSubtle, CircleShape)
                        .padding(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = XuperColors.AccentGlow,
                        strokeWidth = 2.5.dp,
                    )
                }
            }

            val message = c.notice
            if (message.isNotEmpty()) {
                LaunchedEffect(message) {
                    delay(3200)
                    if (c.notice == message) c.notice = ""
                }
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(
                            start = 18.dp,
                            end = 18.dp,
                            bottom = if (showPlayerOverlay) 92.dp else 88.dp,
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .background(XuperColors.BgElevated.copy(alpha = 0.96f))
                        .border(1.dp, XuperColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    Text(
                        message,
                        color = XuperColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (c.modal.isNotEmpty()) {
                MobileModalSheet(c)
            }
        }
        }
    }
}

/* =========================== SPLASH & LOADING =========================== */

@Composable
private fun MobileSplash(message: String) {
    val transition = rememberInfiniteTransition(label = "splash")
    val pulseState =
        transition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
            label = "pulse",
        )
    Box(
        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(Modifier.graphicsLayer { scaleX = pulseState.value; scaleY = pulseState.value }) {
                XuperBrandMark()
            }
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = XuperColors.AccentGlow,
                strokeWidth = 2.5.dp,
            )
            Text(message, color = XuperColors.TextSecondary, fontSize = 14.sp)
        }
    }
}

@Composable
private fun MobileLoadingScreen(c: NativeTvController) {
    if (c.catalogError.isEmpty()) {
        MobileSplash(c.catalogMessage.ifBlank { "Preparando biblioteca…" })
        return
    }
    Box(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(XuperColors.BgElevated)
                    .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(22.dp))
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            XuperBrandMark()
            Text(c.catalogError, color = XuperColors.Danger, fontSize = 14.sp)
            MobileAction("Reintentar", primary = true, modifier = Modifier.fillMaxWidth()) {
                c.finishStartup(retry = true)
            }
            MobileAction("Usar datos guardados", modifier = Modifier.fillMaxWidth()) {
                c.finishStartup(offline = true)
            }
        }
    }
}

/* =========================== SHARED MOBILE PRIMITIVES =========================== */

@Composable
private fun MobileAction(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    primary: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val container =
        when {
            danger -> XuperColors.Danger.copy(alpha = 0.22f)
            primary -> XuperColors.Accent
            selected -> XuperColors.Accent.copy(alpha = 0.26f)
            else -> XuperColors.Surface
        }
    val border =
        when {
            danger -> XuperColors.Danger.copy(alpha = 0.6f)
            primary || selected -> XuperColors.AccentGlow
            else -> XuperColors.BorderSubtle
        }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        border = BorderStroke(1.dp, border),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = container,
                contentColor = Color.White,
            ),
    ) {
        Text(
            label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
            fontWeight = if (primary || selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun MobileField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    numeric: Boolean = false,
    isSearch: Boolean = false,
    imeAction: ImeAction = if (isSearch) ImeAction.Search else ImeAction.Done,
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
        leadingIcon =
            if (isSearch) {
                { Icon(Icons.Default.Search, contentDescription = null, tint = XuperColors.TextSecondary) }
            } else null,
        trailingIcon =
            if (isSearch && value.isNotEmpty()) {
                {
                    IconButton(onClick = { onChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = XuperColors.TextSecondary)
                    }
                }
            } else null,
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

@Composable
private fun MobileSettingRow(
    title: String,
    subtitle: String,
    icon: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = XuperColors.Surface,
        border = BorderStroke(1.dp, XuperColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(XuperColors.Accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                XuperIcon(icon, XuperColors.AccentGlow, size = 20.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = XuperColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = XuperColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = XuperColors.TextMuted,
            )
        }
    }
}

@Composable
private fun MobileTile(
    c: NativeTvController,
    item: TvItem,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    fillWidth: Boolean = false,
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
    val subtitle =
        remember(item.key, item.year, item.episode, item.season, item.number, item.quality, item.countryCode) {
            when {
                item.episode -> "T${item.season} · E${item.number}"
                isLive -> "${xuperFlag(item.countryCode)} ${item.quality.ifBlank { "EN VIVO" }}"
                item.year > 0 -> item.year.toString()
                item.kind == "series" -> "Serie"
                else -> "Película"
            }
        }
    val cardMod = if (fillWidth) modifier.fillMaxWidth() else modifier.width(136.dp)
    Surface(
        onClick = onClick,
        modifier = cardMod,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) XuperColors.SelectedTint else XuperColors.BgElevated,
        border =
            BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) XuperColors.Accent else Color.White.copy(alpha = 0.14f),
            ),
    ) {
        if (isLive) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
                    XuperArt(
                        url = item.poster,
                        fallbackLabel = item.name,
                        scale = ContentScale.Fit,
                        maxWidthPx = 220,
                        maxHeightPx = 150,
                        logoMode = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(XuperColors.LiveRed)
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text("EN VIVO", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = XuperColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            // Netflix-style Full-Bleed 2:3 Cinematic Poster Card
            Box(Modifier.fillMaxWidth().aspectRatio(0.69f)) {
                XuperArt(
                    url = item.poster,
                    fallbackLabel = item.name,
                    scale = ContentScale.Crop,
                    maxWidthPx = 300,
                    maxHeightPx = 440,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(XuperBrushes.PosterScrim))
                if (ratingBadge != null) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC0A0A0D))
                            .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text("★ $ratingBadge", color = XuperColors.AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 9.dp, end = 9.dp, bottom = if (progress > 0f) 10.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        item.name,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp,
                    )
                    Text(
                        subtitle,
                        color = XuperColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress > 0f) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .background(Color.White.copy(alpha = 0.22f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progress.coerceAtLeast(0.06f))
                                .fillMaxHeight()
                                .background(XuperColors.Accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileShelf(
    c: NativeTvController,
    title: String,
    items: List<TvItem>,
    resume: Boolean = false,
    onSeeAll: (() -> Unit)? = null,
) {
    val unique = remember(items) { items.distinctBy { it.key } }
    if (unique.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                color = XuperColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            if (onSeeAll != null) {
                Text(
                    "Ver todo ›",
                    color = XuperColors.AccentGlow,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onSeeAll() }.padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(unique, key = { it.key }) { item ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MobileTile(c, item)
                    if (resume) {
                        TextButton(
                            onClick = { c.hide(item) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp),
                        ) {
                            Text("Ocultar", color = XuperColors.TextMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/* =========================== BROWSE SHELL (PHONE & TABLET) =========================== */

private val primaryMobileTabs =
    listOf(
        "home" to "Inicio",
        "sports" to "Partidos",
        "live" to "TV",
        "movie" to "Películas",
        "series" to "Series",
    )

@Composable
private fun MobileBrowseView(c: NativeTvController) {
    val pages = rememberSaveableStateHolder()
    val config = LocalConfiguration.current
    val isTabletRail = config.screenWidthDp >= 600
    val isCompactLandscape = !isTabletRail && config.screenWidthDp > config.screenHeightDp

    Row(Modifier.fillMaxSize()) {
        if (isTabletRail) {
            MobileSideRail(c)
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            MobileTopBar(c, compact = isCompactLandscape)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                pages.SaveableStateProvider(c.tab) {
                    when (c.tab) {
                        "home" -> MobileHomeView(c)
                        "sports" -> MobileSportsScreen(c)
                        "live" -> NativeLiveScreen(c, false)
                        "movie", "series" -> MobileCatalogView(c, c.tab)
                        "favorites" -> MobilePersonalView(c, resume = false)
                        "history" -> MobilePersonalView(c, resume = true)
                        "search" -> MobileGlobalSearchView(c)
                        "more" -> MobileMoreView(c)
                        "random" -> MobileRandomView(c)
                        "recordings" -> MobileRecordingsView(c)
                        "downloads" -> MobileDownloadsView(c)
                        "settings" -> MobileSettingsView(c)
                        else -> MobileHomeView(c)
                    }
                }
            }
            if (!isTabletRail) {
                MobileBottomBar(c, compact = isCompactLandscape)
            }
        }
    }
}

@Composable
private fun MobileTopBar(c: NativeTvController, compact: Boolean) {
    val primarySet = remember { primaryMobileTabs.map { it.first }.toSet() }
    val showBack = c.tab !in primarySet
    val activeProfile =
        remember(c.prefs) {
            val id = c.prefs.optString("profileId")
            c.prefs.optJSONArray("profiles").objects().find { it.optString("id") == id }
        }
    val profileName = activeProfile?.optString("name").orEmpty().ifBlank { "Principal" }
    val profileAvatar = activeProfile?.optInt("avatar", 0) ?: 0

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(XuperBrushes.NavBar)
                .statusBarsPadding()
                .height(if (compact) 48.dp else 56.dp)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showBack) {
            IconButton(onClick = { c.back() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = XuperColors.TextPrimary)
            }
        }
        XuperBrandMark(compact = true)
        Spacer(Modifier.weight(1f))
        if (c.tab != "search") {
            IconButton(onClick = { c.search() }) {
                Icon(Icons.Default.Search, contentDescription = "Buscar", tint = XuperColors.TextPrimary)
            }
        }
        IconButton(onClick = { c.navigate("more") }) {
            XuperIcon("more", if (c.tab == "more") XuperColors.AccentGlow else XuperColors.TextSecondary, size = 20.dp)
        }
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable {
                    c.task {
                        c.stopPreview()
                        c.route = "profiles"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            XuperAvatar(profileAvatar, profileName, size = 32.dp)
        }
    }
}

@Composable
private fun MobileBottomBar(c: NativeTvController, compact: Boolean) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(XuperBrushes.NavBar)
                .border(BorderStroke(0.5.dp, XuperColors.BorderSubtle))
                .navigationBarsPadding()
                .height(if (compact) 54.dp else 64.dp)
                .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        primaryMobileTabs.forEach { (key, label) ->
            val selected = c.tab == key
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { c.navigate(key) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) XuperColors.Accent.copy(alpha = 0.24f) else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    XuperIcon(key, if (selected) XuperColors.AccentGlow else XuperColors.TextSecondary, size = 20.dp)
                }
                if (!compact) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label,
                        color = if (selected) Color.White else XuperColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileSideRail(c: NativeTvController) {
    Column(
        modifier =
            Modifier
                .width(82.dp)
                .fillMaxHeight()
                .background(XuperBrushes.NavBar)
                .border(BorderStroke(0.5.dp, XuperColors.BorderSubtle))
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        (primaryMobileTabs + listOf("search" to "Buscar", "more" to "Más")).forEach { (key, label) ->
            val selected = c.tab == key
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) XuperColors.Accent.copy(alpha = 0.26f) else Color.Transparent)
                        .clickable { if (key == "search") c.search() else c.navigate(key) }
                        .padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                XuperIcon(key, if (selected) XuperColors.AccentGlow else XuperColors.TextSecondary, size = 20.dp)
                Text(
                    label,
                    color = if (selected) Color.White else XuperColors.TextMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/* =========================== HOME & SWIPEABLE HERO =========================== */

@Composable
private fun MobileHomeView(c: NativeTvController) {
    val recommendations = c.homeItems
    val historyItems = remember(c.prefs) { c.history() }
    val favLive = remember(c.prefs) { c.favorites("live") }
    val favMovie = remember(c.prefs) { c.favorites("movie") }
    val favSeries = remember(c.prefs) { c.favorites("series") }
    val featured =
        remember(recommendations, favMovie, favSeries) {
            (recommendations + favMovie + favSeries).distinctBy { it.key }.take(8)
        }
    val movieSuggestions = remember(recommendations) { recommendations.filter { it.kind == "movie" } }
    val seriesSuggestions = remember(recommendations) { recommendations.filter { it.kind == "series" } }
    val liveSample = remember(c.catalogs["live"], c.prefs) { c.allowed("live").take(12) }

    LazyColumn(
        Modifier.fillMaxSize().testTag("mobile-home"),
        contentPadding = PaddingValues(bottom = if (c.miniPlayer) 140.dp else 28.dp),
    ) {
        if (featured.isNotEmpty()) {
            item(key = "m-hero") { MobileHeroPager(c, featured) }
        } else {
            item(key = "m-welcome-banner") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(XuperColors.Surface)
                        .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Bienvenido a XUPER TV", color = XuperColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Explora TV en vivo, películas y series directamente desde tu biblioteca local.", color = XuperColors.TextSecondary, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MobileAction("Ver TV en vivo", primary = true) { c.navigate("live") }
                        MobileAction("Buscar") { c.search() }
                    }
                }
            }
        }

        item(key = "m-shortcuts") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "sc-live") { MobileAction("TV en vivo") { c.navigate("live") } }
                item(key = "sc-history") { MobileAction("Continuar viendo") { c.navigate("history") } }
                item(key = "sc-movie") { MobileAction("Películas") { c.navigate("movie") } }
                item(key = "sc-series") { MobileAction("Series") { c.navigate("series") } }
                item(key = "sc-random") { MobileAction("Series al azar") { c.navigate("random") } }
            }
        }

        if (historyItems.isNotEmpty()) {
            item(key = "m-history") { MobileShelf(c, "Continuar viendo", historyItems, resume = true, onSeeAll = { c.navigate("history") }) }
        }
        val smartShelves = c.apiHomeShelves
        if (smartShelves.isNotEmpty()) {
            smartShelves.forEach { (shelfTitle, shelfItems) ->
                if (shelfItems.isNotEmpty()) {
                    item(key = "m-smart-$shelfTitle") {
                        MobileShelf(c, shelfTitle, shelfItems)
                    }
                }
            }
        } else {
            if (movieSuggestions.isNotEmpty()) {
                item(key = "m-rec-movie") { MobileShelf(c, "Películas para hoy", movieSuggestions, onSeeAll = { c.navigate("movie") }) }
            }
            if (seriesSuggestions.isNotEmpty()) {
                item(key = "m-rec-series") { MobileShelf(c, "Series recomendadas", seriesSuggestions, onSeeAll = { c.navigate("series") }) }
            }
        }
        if (favLive.isNotEmpty()) {
            item(key = "m-fav-live") { MobileShelf(c, "Tus canales favoritos", favLive, onSeeAll = { c.navigate("favorites") }) }
        }
        if (favMovie.isNotEmpty()) {
            item(key = "m-fav-movie") { MobileShelf(c, "Películas en Mi lista", favMovie, onSeeAll = { c.navigate("favorites") }) }
        }
        if (favSeries.isNotEmpty()) {
            item(key = "m-fav-series") { MobileShelf(c, "Series en Mi lista", favSeries, onSeeAll = { c.navigate("favorites") }) }
        }
        if (liveSample.isNotEmpty()) {
            item(key = "m-live") { MobileShelf(c, "En directo ahora", liveSample, onSeeAll = { c.navigate("live") }) }
        }
    }
}

@Composable
private fun MobileHeroPager(c: NativeTvController, featured: List<TvItem>) {
    val config = LocalConfiguration.current
    val isLandscape = config.screenWidthDp > config.screenHeightDp
    val heroHeight = if (isLandscape) 210.dp else 290.dp
    val pagerState = rememberPagerState(pageCount = { featured.size })

    LaunchedEffect(featured.size, pagerState.isScrollInProgress) {
        if (featured.size > 1 && !pagerState.isScrollInProgress) {
            while (true) {
                delay(8000)
                if (!pagerState.isScrollInProgress) {
                    pagerState.animateScrollToPage((pagerState.currentPage + 1) % featured.size)
                }
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth().height(heroHeight),
        ) { page ->
            val item = featured[page]
            val isFav = c.favorite(item)
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(XuperColors.Surface)
                    .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(22.dp))
                    .clickable { c.open(item) }
            ) {
                XuperArt(
                    url = item.poster,
                    fallbackLabel = item.name,
                    scale = ContentScale.Crop,
                    maxWidthPx = 900,
                    maxHeightPx = 540,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroVertical))
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroHorizontal))
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val badge =
                        listOfNotNull(
                            if (item.kind == "series") "SERIE" else "PELÍCULA",
                            item.year.takeIf { it > 0 }?.toString(),
                            item.rating.takeIf { it > 0.0 }?.let { "★ ${String.format(Locale.US, "%.1f", it)}" },
                        ).joinToString(" · ")
                    Text(badge, color = XuperColors.AccentGlow, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                    Text(
                        item.name,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        MobileAction("▶ Ver ahora", primary = true) {
                            if (item.kind == "movie") c.play(item) else c.open(item)
                        }
                        MobileAction("Detalles") { c.open(item) }
                        MobileAction(if (isFav) "♥" else "+") { c.toggleFavorite(item) }
                    }
                }
            }
        }
        if (featured.size > 1) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                featured.indices.forEach { idx ->
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .height(6.dp)
                            .width(if (idx == pagerState.currentPage) 18.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (idx == pagerState.currentPage) XuperColors.AccentGlow
                                else Color.White.copy(alpha = 0.25f)
                            )
                    )
                }
            }
        }
    }
}

/* =========================== CATALOG & GLOBAL SEARCH =========================== */

@Composable
private fun MobileCatalogView(c: NativeTvController, kind: String) {
    val gridState = rememberLazyGridState()
    var draft by rememberSaveable(kind) { mutableStateOf("") }
    var query by rememberSaveable(kind) { mutableStateOf("") }
    var category by rememberSaveable(kind) { mutableStateOf("") }
    var order by rememberSaveable(kind) { mutableStateOf("catalog") }
    val filters = remember(order) { DiscoveryFilters(sort = order) }

    val raw = c.catalogs[kind]
    val policyStamp = remember(c.prefs) { c.prefs.optJSONObject("parental")?.toString().orEmpty() }
    val categoryList = remember(c.categories[kind]) { c.categories[kind].orEmpty().distinctBy { it.optString("category_id") } }

    var itemsList by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pageFailure by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(true) }
    var offset by remember { mutableIntStateOf(0) }
    var catPortalLoading by remember { mutableStateOf(false) }
    var catPortalHasMore by remember { mutableStateOf(false) }
    var catPortalPage by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var catExpandJob by remember { mutableStateOf<Job?>(null) }
    var token by remember { mutableIntStateOf(0) }

    val activeCategoryName =
        remember(category, categoryList) {
            if (category.isEmpty()) "Todas"
            else categoryList.find { it.optString("category_id") == category }?.optString("category_name").orEmpty().ifBlank { "Categoría" }
        }

    fun mergeUnique(base: List<TvItem>, extra: List<TvItem>): List<TvItem> {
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
        if (kind == "live" || query.isNotEmpty() || catPortalLoading) return
        val myToken = token
        catPortalLoading = true
        catExpandJob?.cancel()
        catExpandJob =
            scope.launch {
                try {
                    val expanded = c.expandCategory(kind, category, activeCategoryName, page = pageToLoad)
                    if (myToken != token) return@launch
                    if (expanded.items.isNotEmpty()) {
                        itemsList = mergeUnique(itemsList, expanded.items)
                    }
                    catPortalPage = pageToLoad
                    catPortalHasMore = expanded.hasMore
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    if (myToken == token) catPortalLoading = false
                }
            }
    }

    fun fetchPage(reset: Boolean) {
        if (reset) {
            activeJob?.cancel()
            catExpandJob?.cancel()
            token++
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
        val myToken = token
        loading = true
        activeJob =
            scope.launch {
                try {
                    val page = c.catalogPage(kind, category, query, if (reset) 0 else offset, filters = filters)
                    if (myToken != token) return@launch
                    itemsList = if (reset) mergeUnique(emptyList(), page.items) else mergeUnique(itemsList, page.items)
                    offset = page.nextOffset
                    more = page.more
                    pageFailure = false
                    if (reset && kind != "live" && query.isEmpty()) {
                        if (category.isNotEmpty() || !page.more) {
                            expandCategoryPortal(1)
                        } else {
                            catPortalPage = 0
                            catPortalHasMore = true
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (myToken == token) {
                        pageFailure = true
                        more = false
                    }
                } finally {
                    if (myToken == token) loading = false
                }
            }
    }

    LaunchedEffect(kind) { c.ensureCatalog(kind) }
    LaunchedEffect(draft) {
        delay(220)
        query = draft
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
                    } else if (!more && !loading && kind != "live" && query.isEmpty() && catPortalHasMore && !catPortalLoading) {
                        expandCategoryPortal(catPortalPage + 1)
                    }
                }
            }
    }

    val sortCycle = remember { listOf("catalog" to "Catálogo", "year" to "Recientes", "rating" to "Nota", "name" to "A–Z") }
    val currentSortLabel = sortCycle.find { it.first == order }?.second ?: "Catálogo"

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                if (kind == "movie") "Películas" else "Series",
                color = XuperColors.TextPrimary,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileAction("Orden: $currentSortLabel ▾", selected = order != "catalog") {
                    val nextIdx = (sortCycle.indexOfFirst { it.first == order } + 1) % sortCycle.size
                    order = sortCycle[nextIdx].first
                }
                if (category.isNotEmpty() || order != "catalog" || draft.isNotEmpty()) {
                    MobileAction("✕") { category = ""; order = "catalog"; draft = ""; query = "" }
                }
            }
        }
        MobileField(
            label = if (kind == "movie") "Buscar películas…" else "Buscar series…",
            value = draft,
            onChange = { draft = it },
            isSearch = true,
            onAction = { query = draft },
        )
        if (categoryList.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "m-cat-all") { MobileAction("Todas", selected = category.isEmpty()) { category = "" } }
                items(categoryList, key = { it.optString("category_id") }) { cat ->
                    val cid = cat.optString("category_id")
                    MobileAction(cat.optString("category_name"), selected = category == cid) {
                        category = if (category == cid) "" else cid
                    }
                }
            }
        }
        val statusMsg = c.catalogStates[kind]
        if (!statusMsg.isNullOrBlank()) {
            Text(statusMsg, color = XuperColors.TextSecondary, fontSize = 12.sp)
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(130.dp),
            state = gridState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(itemsList, key = { it.key }) { item ->
                MobileTile(c, item, fillWidth = true)
            }
            if (loading || catPortalLoading) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "mc-loading") {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = XuperColors.AccentGlow, strokeWidth = 2.5.dp)
                        if (catPortalLoading && itemsList.isNotEmpty()) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (category.isEmpty()) "Cargando más del catálogo…" else "Cargando más de $activeCategoryName…",
                                color = XuperColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
            if (catPortalHasMore && !catPortalLoading && !loading && !more && query.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "mc-portal-more") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        MobileAction(
                            if (category.isEmpty()) "Cargar más del catálogo completo" else "Cargar más de $activeCategoryName",
                            selected = true,
                        ) {
                            expandCategoryPortal(catPortalPage + 1)
                        }
                    }
                }
            }
            if (pageFailure) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "mc-err") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No se pudo cargar el catálogo.", color = XuperColors.Danger)
                        MobileAction("Reintentar") { fetchPage(reset = itemsList.isEmpty()) }
                    }
                }
            }
            if (!loading && !pageFailure && itemsList.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "mc-empty") {
                    Text(
                        if (query.isNotBlank()) "Sin resultados para \"$query\"."
                        else "No hay títulos en esta categoría.",
                        color = XuperColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileGlobalSearchView(c: NativeTvController) {
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf(c.searchQuery) }
    var kind by rememberSaveable { mutableStateOf("all") }
    var results by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var localCache by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var portalCache by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var portalSearching by remember { mutableStateOf(false) }
    var portalHasMore by remember { mutableStateOf(false) }
    var portalPage by remember { mutableIntStateOf(1) }
    var searchToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        c.ensureCatalog("movie")
        c.ensureCatalog("series")
        c.ensureCatalog("live")
    }

    LaunchedEffect(draft, kind, c.catalogs, c.prefs) {
        val trimmed = draft.trim()
        c.searchQuery = draft
        val myToken = ++searchToken
        portalPage = 1
        portalHasMore = false
        if (trimmed.isEmpty()) {
            results = emptyList()
            localCache = emptyList()
            portalCache = emptyList()
            searching = false
            portalSearching = false
            return@LaunchedEffect
        }
        searching = true
        delay(220)
        val localFound = c.localGlobalSearch(trimmed, kind)
        if (myToken != searchToken) return@LaunchedEffect
        localCache = localFound
        portalCache = emptyList()
        results = localFound
        searching = false

        if (kind != "live") {
            portalSearching = true
            val page1 = c.portalGlobalSearch(trimmed, kind, page = 1)
            if (myToken != searchToken) return@LaunchedEffect
            portalCache = page1.items
            portalHasMore = page1.hasMore
            results = c.mergeGlobalSearchResults(trimmed, localFound, page1.items)
            portalSearching = false
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Búsqueda global", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        MobileField(
            label = "Películas, series o canales…",
            value = draft,
            onChange = { draft = it },
            isSearch = true,
            modifier = Modifier.testTag("mobile-search-query"),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(
                listOf("all" to "Todo", "movie" to "Películas", "series" to "Series", "live" to "TV en vivo"),
                key = { it.first },
            ) { (k, lbl) ->
                MobileAction(lbl, selected = kind == k, primary = kind == k) { kind = k }
            }
        }
        if (portalSearching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp), color = XuperColors.Accent, strokeWidth = 2.dp)
                Text("Buscando en todo el catálogo global XUPER TV…", color = XuperColors.TextSecondary, fontSize = 12.sp)
            }
        }
        when {
            draft.trim().isEmpty() -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Explora rápidamente", color = XuperColors.TextSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    MobileSettingRow("TV en vivo", "Canales organizados por país y categoría", "live") { c.navigate("live") }
                    MobileSettingRow("Películas", "Explora el catálogo completo de cine", "movie") { c.navigate("movie") }
                    MobileSettingRow("Series", "Temporadas y episodios disponibles", "series") { c.navigate("series") }
                    MobileSettingRow("Al azar", "Elige algo para ver en un toque", "random") { c.navigate("random") }
                }
            }
            searching -> {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = XuperColors.Accent)
                }
            }
            results.isEmpty() && !portalSearching -> {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No encontramos resultados para \"${draft.trim()}\".", color = XuperColors.TextSecondary)
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(130.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(results, key = { it.key }) { item ->
                        MobileTile(c, item, fillWidth = true)
                    }
                    if (portalHasMore && !portalSearching) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "m-search-more") {
                            MobileAction("Cargar más resultados", primary = true, modifier = Modifier.fillMaxWidth()) {
                                val trimmed = draft.trim()
                                val myToken = searchToken
                                val nextPage = portalPage + 1
                                portalSearching = true
                                scope.launch {
                                    val extra = c.portalGlobalSearch(trimmed, kind, page = nextPage)
                                    if (myToken == searchToken) {
                                        portalPage = nextPage
                                        portalHasMore = extra.hasMore
                                        val combined = (portalCache + extra.items).distinctBy { it.key }
                                        portalCache = combined
                                        results = c.mergeGlobalSearchResults(trimmed, localCache, combined)
                                        portalSearching = false
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* =========================== MORE, PERSONAL, RANDOM, PROFILES, WELCOME =========================== */

@Composable
private fun MobileMoreView(c: NativeTvController) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "more-head") {
            Text("Tu espacio", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        item(key = "more-history") {
            MobileSettingRow("Historial", "Películas y episodios empezados recientemente", "history") { c.navigate("history") }
        }
        item(key = "more-random") {
            MobileSettingRow("Al azar", "Reproduce una película, episodio o canal aleatorio", "random") { c.navigate("random") }
        }
        item(key = "more-recordings") {
            MobileSettingRow("Grabaciones", "Gestiona y reproduce tus grabaciones MP4", "recordings") { c.navigate("recordings") }
        }
        item(key = "more-downloads") {
            MobileSettingRow("Descargas", "Revisa el progreso de tus descargas locales", "downloads") { c.navigate("downloads") }
        }
        item(key = "more-profiles") {
            MobileSettingRow("Perfiles", "Cambia de perfil o administra PIN y avatares", "profiles") {
                c.task { c.stopPreview(); c.route = "profiles" }
            }
        }
        item(key = "more-settings") {
            MobileSettingRow("Ajustes", "Reproducción, control parental, red y biblioteca", "settings") { c.navigate("settings") }
        }
    }
}

@Composable
private fun MobilePersonalView(c: NativeTvController, resume: Boolean) {
    var filter by rememberSaveable { mutableStateOf("") }
    val historyItems = remember(c.prefs) { c.history() }
    val favLive = remember(c.prefs) { c.favorites("live") }
    val favMovie = remember(c.prefs) { c.favorites("movie") }
    val favSeries = remember(c.prefs) { c.favorites("series") }
    val filteredEmpty =
        if (resume) historyItems.isEmpty()
        else when (filter) {
            "live" -> favLive.isEmpty()
            "movie" -> favMovie.isEmpty()
            "series" -> favSeries.isEmpty()
            else -> favLive.isEmpty() && favMovie.isEmpty() && favSeries.isEmpty()
        }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
    ) {
        item(key = "mp-head") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (resume) "Historial" else "Mi lista",
                    color = XuperColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                MobileAction(if (resume) "Mi lista" else "Historial") {
                    c.navigate(if (resume) "favorites" else "history")
                }
            }
        }
        if (!resume) {
            item(key = "mp-filter") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        listOf(
                            "" to "Todo (${favLive.size + favMovie.size + favSeries.size})",
                            "live" to "Canales (${favLive.size})",
                            "movie" to "Películas (${favMovie.size})",
                            "series" to "Series (${favSeries.size})",
                        ),
                        key = { it.first },
                    ) { (k, lbl) ->
                        MobileAction(lbl, selected = filter == k) { filter = k }
                    }
                }
            }
        }
        if (resume) {
            if (historyItems.isNotEmpty()) {
                item(key = "mp-hist") { MobileShelf(c, "Continuar viendo", historyItems, resume = true) }
            }
        } else {
            if ((filter == "" || filter == "live") && favLive.isNotEmpty()) {
                item(key = "mp-live") { MobileShelf(c, "Canales guardados", favLive) }
            }
            if ((filter == "" || filter == "movie") && favMovie.isNotEmpty()) {
                item(key = "mp-movie") { MobileShelf(c, "Películas guardadas", favMovie) }
            }
            if ((filter == "" || filter == "series") && favSeries.isNotEmpty()) {
                item(key = "mp-series") { MobileShelf(c, "Series guardadas", favSeries) }
            }
        }
        if (filteredEmpty) {
            item(key = "mp-empty") {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (resume) "Aún no tienes películas ni capítulos en tu historial."
                        else if (filter.isNotEmpty()) "No tienes títulos guardados en esta categoría."
                        else "Guarda canales, películas o series tocando \"+ Mi lista\".",
                        color = XuperColors.TextSecondary,
                    )
                    MobileAction("Explorar inicio", primary = true) { c.navigate("home") }
                }
            }
        }
    }
}

@Composable
private fun MobileRandomView(c: NativeTvController) {
    LaunchedEffect(Unit) {
        c.ensureCatalog("series")
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Series al azar", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Reproduce un episodio aleatorio de tus series favoritas o del catálogo.", color = XuperColors.TextSecondary, fontSize = 13.sp)
        MobileSettingRow("Capítulo al azar", "Elige y reproduce un episodio aleatorio al instante", "random") { c.random("series") }
        MobileSettingRow(
            if (c.randomMix) "Modo aleatorio continuo: Activado" else "Modo aleatorio continuo: Desactivado",
            "Al terminar cada capítulo salta automáticamente a otro al azar",
            "shuffle_auto",
        ) {
            c.randomMix = !c.randomMix
            c.notice = if (c.randomMix) "Modo aleatorio continuo activado" else "Modo aleatorio continuo desactivado"
        }
    }
}

@Composable
private fun MobileProfilesView(c: NativeTvController) {
    val profiles = remember(c.prefs) { c.prefs.optJSONArray("profiles").objects() }
    val activeId = c.prefs.optString("profileId")

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        XuperBrandMark(compact = true)
        Text("¿Quién está viendo?", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(140.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(profiles, key = { it.optString("id") }) { profile ->
                val id = profile.optString("id")
                val name = profile.optString("name", "Perfil")
                val avatar = profile.optInt("avatar", 0)
                val hasPin = profile.optBoolean("hasPin")
                val isCurrent = id == activeId
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (isCurrent) XuperColors.Accent.copy(alpha = 0.22f) else XuperColors.Surface)
                        .border(1.5.dp, if (isCurrent) XuperColors.AccentGlow else XuperColors.BorderSubtle, RoundedCornerShape(18.dp))
                        .clickable {
                            if (hasPin) {
                                c.modalData = profile
                                c.modal = "profile-select"
                            } else {
                                c.selectProfile(profile)
                            }
                        }
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XuperAvatar(avatar, name, size = 64.dp)
                    Text(name, color = XuperColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (hasPin) Text("Con PIN", color = XuperColors.AccentGlow, fontSize = 11.sp)
                    MobileAction("Editar", modifier = Modifier.fillMaxWidth()) {
                        c.modalData = profile
                        c.modal = "profile-edit"
                    }
                }
            }
            if (profiles.size < 5) {
                item(key = "m-add-profile") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(176.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(XuperColors.Surface)
                            .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(18.dp))
                            .clickable { c.modalData = JSONObject(); c.modal = "profile-create" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("+", color = XuperColors.AccentGlow, fontSize = 32.sp)
                            Text("Nuevo perfil", color = XuperColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (c.prefs.optBoolean("profileUnlocked", true)) {
                MobileAction("Volver al inicio") { c.navigate("home") }
            }
            MobileAction("Recargar biblioteca") { c.reloadLibrary() }
        }
    }
}

@Composable
private fun MobileWelcomeView(c: NativeTvController) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var selectedKeys by rememberSaveable { mutableStateOf(c.favorites().map { it.key }) }
    val kind = listOf("series", "live", "movie")[step]
    val title = listOf("series", "canales", "películas")[step]
    val catalogItems = remember(kind, c.catalogs, c.prefs) { c.allowed(kind).take(100) }
    val selectedSet = remember(selectedKeys) { selectedKeys.toSet() }
    val countForKind = remember(selectedKeys, kind) { selectedKeys.count { it.startsWith("$kind:") } }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Paso ${step + 1} de 3 · Elige tus $title", color = XuperColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("Seleccionados: $countForKind / 3", color = XuperColors.AccentGlow, fontSize = 13.sp)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(130.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(catalogItems, key = { it.key }) { item ->
                val isSelected = item.key in selectedSet
                MobileTile(c, item, selected = isSelected, fillWidth = true) {
                    selectedKeys =
                        if (isSelected) selectedKeys - item.key
                        else if (countForKind < 3) selectedKeys + item.key
                        else {
                            c.notice = "Ya elegiste 3 $title."
                            selectedKeys
                        }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step > 0) MobileAction("Atrás") { step-- }
            MobileAction("Saltar") { c.navigate("home") }
            Spacer(Modifier.weight(1f))
            MobileAction(if (step < 2) "Continuar" else "Finalizar", primary = true) {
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
}

/* =========================== DETAIL VIEW (MOBILE/TABLET) =========================== */

@Composable
private fun MobileDetailView(c: NativeTvController) {
    val item = c.detail ?: return
    val meta = c.metadata
    val config = LocalConfiguration.current
    val isLandscape = config.screenWidthDp > config.screenHeightDp
    val heroHeight = if (isLandscape) 220.dp else 320.dp
    val isFav = c.favorite(item)
    val seasons = remember(c.episodes) { c.episodes.map { it.season }.distinct().sorted() }
    val seasonCounts = remember(c.episodes) { c.episodes.groupingBy { it.season }.eachCount() }
    val seasonEpisodes = remember(c.episodes, c.season) { c.episodes.filter { it.season == c.season } }
    val historyMatch = remember(c.prefs, item.key) { c.history().find { it.seriesId == item.id || it.key == item.key } }
    val playTarget = if (item.kind == "series") historyMatch ?: c.episodes.firstOrNull() else item
    var selectedTab by rememberSaveable(item.key) { mutableStateOf(if (item.kind == "series") "episodes" else "synopsis") }
    var lastPreviewRect by remember { mutableStateOf("") }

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
    val director = meta.optString("director").trim()
    val plot = meta.optString("plot").trim()
    val castArray = meta.optJSONArray("cast").objects()
    val castStr = if (castArray.isEmpty()) meta.optString("cast").trim() else ""
    val trailers = meta.optJSONArray("trailers").objects().filter { it.optString("url").isNotBlank() }.take(3)

    LazyColumn(
        Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "md-hero") {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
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
                    XuperArt(
                        url =
                            meta.optString("backdrop")
                                .ifBlank { meta.optString("movie_image") }
                                .ifBlank { meta.optString("poster") }
                                .ifBlank { item.poster },
                        fallbackLabel = item.name,
                        scale = ContentScale.Crop,
                        maxWidthPx = 1080,
                        maxHeightPx = 640,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(Modifier.fillMaxSize().background(XuperBrushes.HudTop))
                Box(Modifier.fillMaxSize().background(XuperBrushes.HeroVertical))
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = { c.back() },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xB30A0A0D)),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
                    }
                    XuperBrandMark(compact = true)
                    IconButton(
                        onClick = { c.toggleFavorite(item) },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xB30A0A0D)),
                    ) {
                        Icon(
                            if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Mi lista",
                            tint = if (isFav) XuperColors.AccentGlow else Color.White,
                        )
                    }
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(item.name, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val facts = listOfNotNull(if (item.kind == "series") "Serie" else "Película", yearStr, ratingStr?.let { "★ $it" }, genreStr).joinToString(" · ")
                    if (facts.isNotBlank()) Text(facts, color = XuperColors.AccentGlow, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        item(key = "md-actions") {
            Column(
                Modifier.fillMaxWidth().background(XuperColors.BgDeep).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val playLabel =
                    when {
                        c.detailLoading && playTarget == null -> "Cargando episodios…"
                        historyMatch != null && !historyMatch.completed && historyMatch.position > 5 ->
                            if (historyMatch.episode) "▶ Continuar T${historyMatch.season}·E${historyMatch.number}"
                            else "▶ Reanudar"
                        else -> "▶ Reproducir"
                    }
                MobileAction(playLabel, primary = true, modifier = Modifier.fillMaxWidth()) {
                    if (playTarget != null) c.play(playTarget)
                    else if (c.detailLoading) c.notice = "Cargando episodios…"
                    else c.open(item)
                }
                if (c.detailError.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(c.detailError, color = XuperColors.Danger, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        MobileAction("Reintentar") { c.open(item) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (historyMatch != null && historyMatch.position > 5 && playTarget != null) {
                        MobileAction("Desde el inicio", modifier = Modifier.weight(1f)) { c.play(playTarget, fromStart = true) }
                    }
                    MobileAction(if (isFav) "En Mi lista" else "+ Mi lista", selected = isFav, modifier = Modifier.weight(1f)) {
                        c.toggleFavorite(item)
                    }
                    if (item.kind == "movie") {
                        MobileAction("Descargar", modifier = Modifier.weight(1f)) { c.probeDownload(item) }
                    }
                }
                if (trailers.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(trailers, key = { idx, t -> "m-tr-$idx-${t.optString("key")}" }) { idx, t ->
                            MobileAction(if (idx == 0) "▶ Ver tráiler" else "▶ Tráiler ${idx + 1}") {
                                c.trailer(t.optString("url"))
                            }
                        }
                    }
                }

                val tabs =
                    if (item.kind == "series") listOf("episodes" to "Episodios", "synopsis" to "Sinopsis", "info" to "Detalles")
                    else listOf("synopsis" to "Sinopsis", "info" to "Detalles")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    tabs.forEach { (k, lbl) ->
                        MobileAction(lbl, selected = selectedTab == k) { selectedTab = k }
                    }
                }
            }
        }

        when (selectedTab) {
            "episodes" -> {
                if (item.kind == "series") {
                    item(key = "md-seasons") {
                        Column(
                            Modifier.fillMaxWidth().background(XuperColors.BgDeep).padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (c.detailLoading && c.episodes.isEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(Modifier.size(18.dp), color = XuperColors.AccentGlow, strokeWidth = 2.dp)
                                    Text("Cargando temporadas…", color = XuperColors.TextSecondary)
                                }
                            } else if (seasons.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(seasons, key = { it }) { s ->
                                        MobileAction("Temp. $s (${seasonCounts[s] ?: 0})", selected = c.season == s) { c.season = s }
                                    }
                                }
                            }
                        }
                    }
                    items(seasonEpisodes, key = { it.key }) { ep ->
                        Surface(
                            onClick = { c.play(ep) },
                            shape = RoundedCornerShape(14.dp),
                            color = XuperColors.Surface,
                            border = BorderStroke(1.dp, XuperColors.BorderSubtle),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                XuperArt(
                                    url = ep.poster,
                                    fallbackLabel = "E${ep.number}",
                                    scale = ContentScale.Crop,
                                    maxWidthPx = 220,
                                    maxHeightPx = 140,
                                    modifier = Modifier.width(104.dp).height(60.dp).clip(RoundedCornerShape(10.dp)),
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("T${ep.season} · E${ep.number} — ${ep.name}", color = XuperColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Toca para reproducir", color = XuperColors.TextMuted, fontSize = 11.sp)
                                }
                                TextButton(onClick = { c.probeDownload(ep) }) {
                                    Text("MP4", color = XuperColors.AccentGlow, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
            "synopsis" -> {
                item(key = "md-plot") {
                    Column(Modifier.fillMaxWidth().background(XuperColors.BgDeep).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            plot.ifBlank { "Sin sinopsis disponible para este título." },
                            color = XuperColors.TextSecondary,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                        if (director.isNotBlank()) {
                            Text("Dirección: $director", color = XuperColors.AccentGlow, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        if (castArray.isNotEmpty()) {
                            Text("Reparto", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                itemsIndexed(castArray.take(18), key = { idx, p -> "m-cast-$idx-${p.optString("name")}" }) { _, person ->
                                    Column(
                                        Modifier
                                            .width(96.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(XuperColors.Surface)
                                            .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(12.dp)),
                                    ) {
                                        XuperArt(
                                            url = person.optString("photo"),
                                            fallbackLabel = person.optString("name"),
                                            scale = ContentScale.Crop,
                                            maxWidthPx = 190,
                                            maxHeightPx = 240,
                                            modifier = Modifier.fillMaxWidth().height(108.dp),
                                        )
                                        Column(Modifier.padding(6.dp)) {
                                            Text(person.optString("name"), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 13.sp)
                                            val role = person.optString("character")
                                            if (role.isNotBlank()) Text(role, color = XuperColors.TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        } else if (castStr.isNotBlank()) {
                            Text("Reparto: $castStr", color = XuperColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
            }
            "info" -> {
                item(key = "md-info") {
                    Column(Modifier.fillMaxWidth().background(XuperColors.BgDeep).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (genreStr != null) Text("Género: $genreStr", color = XuperColors.TextSecondary, fontSize = 14.sp)
                        if (yearStr != null) Text("Año: $yearStr", color = XuperColors.TextSecondary, fontSize = 14.sp)
                        if (ratingStr != null) Text("Valoración: ★ $ratingStr", color = XuperColors.TextSecondary, fontSize = 14.sp)
                        if (castStr.isNotBlank()) Text("Reparto: $castStr", color = XuperColors.TextSecondary, fontSize = 14.sp)
                        if (genreStr == null && yearStr == null && ratingStr == null && castStr.isBlank()) {
                            Text("No hay metadatos adicionales registrados.", color = XuperColors.TextMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

/* =========================== FULLSCREEN MOBILE PLAYER =========================== */

@Composable
private fun MobilePlayerView(c: NativeTvController) {
    val item = c.player ?: return
    val p = c.playback
    val state = c.playbackState
    val isLive = item.kind == "live"
    val isSports = item.sourceType == "sports"
    val isFav = c.favorite(item)
    val nextEpisode =
        remember(item.key, c.episodes) {
            if (item.episode) RandomEpisodePolicy.sequential(item, c.episodes) else null
        }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(item.key, isLive) {
                if (isLive) {
                    // Instant single-tap HUD toggle without 300ms double-tap latency on Live TV.
                    detectTapGestures(
                        onTap = {
                            if (c.chrome) c.chrome = false else c.activity()
                        }
                    )
                } else {
                    detectTapGestures(
                        onTap = {
                            if (c.chrome) c.chrome = false else c.activity()
                        },
                        onDoubleTap = { offset ->
                            val pos = c.playbackPosition.takeIf { it.isFinite() } ?: 0.0
                            val dur = c.playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                            val delta = if (offset.x < size.width / 2f) -15.0 else 15.0
                            c.control("seek", (pos + delta).coerceIn(0.0, dur))
                        },
                    )
                }
            }
    ) {
        if ((state == "connecting" || state == "buffering") && !c.chrome) {
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).size(36.dp),
                color = XuperColors.AccentGlow,
                strokeWidth = 3.dp,
            )
        }

        if (state == "error") {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 380.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(XuperColors.BgElevated.copy(alpha = 0.96f))
                    .border(1.5.dp, XuperColors.Danger.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Error de reproducción", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(p.optString("error").ifBlank { "Comprueba tu conexión o prueba otra señal." }, color = XuperColors.TextSecondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MobileAction("Reintentar", primary = true) { c.play(item) }
                    if (isLive && c.signals.size > 1) {
                        val curIdx = c.signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                        val alt = c.signals[(curIdx + 1) % c.signals.size]
                        MobileAction("Otra señal") { c.play(alt) }
                        if (isSports) {
                            MobileAction("Señales") { c.modal = "sports-signals" }
                        }
                    }
                    MobileAction("Cerrar") { c.task { c.stop() } }
                }
            }
        }

        // Next-episode countdown stays visible even when chrome is hidden!
        if (c.nextSeconds > 0 && !c.pictureInPicture) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = if (c.chrome) 128.dp else 24.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(XuperColors.BgElevated.copy(alpha = 0.94f))
                    .border(1.5.dp, XuperColors.AccentGlow, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Siguiente en ${c.nextSeconds}s", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                MobileAction("Cancelar") { c.nextJob?.cancel(); c.nextSeconds = 0 }
            }
        }

        if (c.chrome && state != "error" && !c.pictureInPicture) {
            // Top bar — background BEFORE safeDrawingPadding so gradient extends edge-to-edge!
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .background(XuperBrushes.HudTop)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(onClick = { c.task { c.stop() } }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Salir", tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val tech =
                        listOfNotNull(
                            if (isLive) "EN VIVO" else if (item.episode) "T${item.season} · E${item.number}" else "VOD",
                            p.optInt("height").takeIf { it > 0 }?.let { "${it}p" },
                            if (state == "buffering") "Cargando…" else null,
                        ).joinToString(" · ")
                    Text(tech, color = XuperColors.TextSecondary, fontSize = 11.sp)
                }
                if (item.kind != "recording" && !isSports) {
                    IconButton(onClick = { c.toggleFavorite(item) }) {
                        Icon(
                            if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Mi lista",
                            tint = if (isFav) XuperColors.AccentGlow else Color.White,
                        )
                    }
                }
                IconButton(onClick = { c.host.toggleOrientation() }) {
                    XuperIcon("rotate", Color.White, size = 20.dp)
                }
            }

            // Center playback controls (100% pure native vector icons)
            if (!isLive) {
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    MobileGlassIconButton("rewind", "Retroceder 15 s") {
                        val pos = c.playbackPosition.takeIf { it.isFinite() } ?: 0.0
                        c.control("seek", (pos - 15.0).coerceAtLeast(0.0))
                    }
                    Surface(
                        onClick = { c.control("pause", state != "paused") },
                        shape = CircleShape,
                        color = XuperColors.Accent.copy(alpha = 0.92f),
                        border = BorderStroke(1.5.dp, XuperColors.AccentGlow),
                        modifier = Modifier.size(64.dp).semantics { contentDescription = if (state == "paused") "Reanudar" else "Pausar" },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            XuperIcon(if (state == "paused") "play" else "pause", Color.White, size = 28.dp)
                        }
                    }
                    MobileGlassIconButton("forward", "Adelantar 15 s") {
                        val pos = c.playbackPosition.takeIf { it.isFinite() } ?: 0.0
                        val dur = c.playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                        c.control("seek", (pos + 15.0).coerceAtMost(dur))
                    }
                }
            }

            // Bottom HUD — 100% Native Vector Icon Controls!
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(XuperBrushes.HudBottom)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isLive) {
                    MobilePlayerScrubber(c)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isLive) {
                        if (!isSports) {
                            item(key = "mp-ch") {
                                MobileGlassIconButton("guide", "Guía de canales", primary = true) { c.modal = "channels"; c.activity() }
                            }
                        }
                        if (c.signals.size > 1) {
                            item(key = "mp-sig") {
                                val curIdx = c.signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                val nextSig = c.signals[(curIdx + 1) % c.signals.size]
                                MobileGlassIconButton("signal", "Cambiar señal", primary = isSports) {
                                    if (isSports) {
                                        c.modal = "sports-signals"
                                        c.activity()
                                    } else if (nextSig.id != item.id) {
                                        c.play(nextSig)
                                    }
                                }
                            }
                        }
                    }
                    if (nextEpisode != null || (item.episode && c.episodeMix)) {
                        item(key = "mp-next") {
                            MobileGlassIconButton("next", if (c.episodeMix) "Siguiente episodio (al azar)" else "Siguiente episodio") {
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
                        item(key = "mp-random") {
                            MobileGlassIconButton("random", "Capítulo al azar", gold = true) {
                                c.playRandomEpisodeOfSeries()
                            }
                        }
                        item(key = "mp-random-toggle") {
                            MobileGlassIconButton(
                                "shuffle_auto",
                                if (c.episodeMix) "Modo aleatorio: Activado" else "Modo aleatorio: Desactivado",
                                primary = c.episodeMix,
                            ) {
                                c.toggleRandomMix()
                            }
                        }
                    }
                    if (item.episode && c.episodes.isNotEmpty()) {
                        item(key = "mp-ep") {
                            MobileGlassIconButton("episodes", "Episodios") { c.modal = "episodes"; c.activity() }
                        }
                    }
                    item(key = "mp-audio") {
                        MobileGlassIconButton("audio", "Audio") { c.modal = "audio"; c.activity() }
                    }
                    if (!isLive) {
                        item(key = "mp-subs") {
                            MobileGlassIconButton("subtitle", "Subtítulos") { c.modal = "subtitle"; c.activity() }
                        }
                    }
                    item(key = "mp-mini") {
                        MobileGlassIconButton("multi", "Minirreproductor") { c.minimizePlayer() }
                    }
                    if (c.host.pip?.supported() == true) {
                        item(key = "mp-pip") {
                            MobileGlassIconButton("rotate", "PiP") { c.task { c.call("pip-enter") } }
                        }
                    }
                    if (isLive) {
                        item(key = "mp-rec") {
                            MobileGlassIconButton("recordings", "Grabar") { c.modal = "record"; c.activity() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileGlassIconButton(
    icon: String,
    label: String,
    primary: Boolean = false,
    gold: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color =
            when {
                primary -> XuperColors.Accent
                gold -> Color(0xCC2A1E08)
                else -> XuperColors.GlassSurface
            },
        border =
            BorderStroke(
                1.2.dp,
                when {
                    gold -> XuperColors.Secondary.copy(alpha = 0.78f)
                    primary -> XuperColors.AccentGlow
                    else -> XuperColors.BorderSubtle
                },
            ),
        modifier = Modifier.size(48.dp).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            XuperIcon(
                icon,
                when {
                    gold -> XuperColors.AccentCyan
                    else -> Color.White
                },
                size = 20.dp,
            )
        }
    }
}

/** Isolated scrubber: shows live target time while dragging without recomposing the entire Player. */
@Composable
private fun MobilePlayerScrubber(c: NativeTvController) {
    val pos = c.playbackPosition.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
    val dur = c.playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
    var draggingValue by remember { mutableStateOf<Float?>(null) }
    val displayPos = draggingValue?.toDouble() ?: pos

    Column(Modifier.fillMaxWidth()) {
        if (dur > 0.0) {
            Slider(
                value = displayPos.toFloat().coerceIn(0f, dur.toFloat()),
                onValueChange = { draggingValue = it },
                onValueChangeFinished = {
                    val target = draggingValue?.toDouble()
                    draggingValue = null
                    if (target != null) c.control("seek", target.coerceIn(0.0, dur))
                },
                valueRange = 0f..dur.toFloat(),
                colors =
                    SliderDefaults.colors(
                        thumbColor = XuperColors.AccentGlow,
                        activeTrackColor = XuperColors.AccentGlow,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                    ),
                modifier = Modifier.fillMaxWidth().height(28.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(xuperClock(displayPos), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(xuperClock(dur), color = XuperColors.TextSecondary, fontSize = 12.sp)
        }
    }
}

/* =========================== RECORDINGS, DOWNLOADS, SETTINGS =========================== */

@Composable
private fun MobileRecordingsView(c: NativeTvController) {
    LaunchedEffect(Unit) { runCatching { c.reloadRecords() } }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "mr-head") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Grabaciones", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (c.host.recorder?.running == true) {
                        MobileAction("Detener", danger = true) { c.task { c.call("record-stop"); c.reloadRecords() } }
                    }
                    MobileAction("Actualizar") { c.task { c.reloadRecords() } }
                }
            }
        }
        if (c.records.isEmpty()) {
            item(key = "mr-empty") {
                Text("Aún no tienes grabaciones guardadas.", color = XuperColors.TextSecondary, modifier = Modifier.padding(vertical = 12.dp))
            }
        } else {
            items(c.records, key = { it.optString("id") }) { job ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = XuperColors.Surface,
                    border = BorderStroke(1.dp, XuperColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(job.optString("name", "Grabación"), color = XuperColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(xuperRecordingState(job.optString("state")), color = XuperColors.AccentGlow, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (job.optString("state") == "available") {
                                MobileAction("▶ Ver", primary = true) { c.recording("open", job) }
                            }
                            MobileAction("Eliminar", danger = true) {
                                c.modalData = job
                                c.modal = "record-delete"
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileDownloadsView(c: NativeTvController) {
    LaunchedEffect(Unit) { c.task { c.download = c.call("download-status") as JSONObject } }
    val d = c.download
    val running = d.optBoolean("running")
    val progress = d.optInt("progress", 0).coerceIn(0, 100)
    val name = d.optString("name").ifBlank { "Aún no hay descargas recientes" }
    val mb = d.optLong("bytes", 0L) / (1024.0 * 1024.0)
    val err = d.optString("error").takeIf { it.isNotBlank() && it != "null" }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Descargas", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = XuperColors.Surface,
            border = BorderStroke(1.dp, XuperColors.BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(name, color = XuperColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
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
                        fontSize = 12.sp,
                    )
                }
                if (err != null) Text(err, color = XuperColors.Danger, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (running) {
                        MobileAction("Cancelar", danger = true) { c.task { c.download = c.call("download-cancel") as JSONObject } }
                    }
                    MobileAction("Actualizar") { c.task { c.download = c.call("download-status") as JSONObject } }
                }
            }
        }
    }
}

@Composable
private fun MobileSettingsView(c: NativeTvController) {
    val autoplay = c.prefs.optBoolean("autoplay", true)
    val subsOff = c.prefs.optBoolean("subtitlesOff", true)
    val renderCompat = c.prefs.optString("renderMode") == "compatible"
    val bufferSec = (c.prefs.optInt("bufferMs", 10000) / 1000).coerceIn(2, 30)
    val parentalOn = c.prefs.optJSONObject("parental")?.optBoolean("enabled") == true
    val profiles = remember(c.prefs) { c.prefs.optJSONArray("profiles").objects() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("mobile-settings"),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "ms-head") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Ajustes", color = XuperColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("XUPER TV ${BuildConfig.VERSION_NAME} · Biblioteca local", color = XuperColors.TextSecondary, fontSize = 12.sp)
            }
        }
        item(key = "ms-play") {
            MobileSettingsCard("Reproducción") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MobileAction(if (autoplay) "Autoplay: Sí" else "Autoplay: No", selected = autoplay) { c.setting("autoplay", !autoplay) }
                    MobileAction(if (subsOff) "Subtítulos: Off" else "Subtítulos: Auto", selected = !subsOff) { c.setting("subtitlesOff", !subsOff) }
                    MobileAction(if (renderCompat) "Motor: VLC" else "Motor: Media3", selected = !renderCompat) {
                        c.setting("renderMode", if (renderCompat) "smooth" else "compatible")
                    }
                    MobileAction("Búfer: ${bufferSec}s") { c.modal = "buffer" }
                }
            }
        }
        item(key = "ms-profiles") {
            MobileSettingsCard("Perfiles (${profiles.size}/5)") {
                MobileSettingRow("Administrar perfiles", "Cambiar, crear, elegir avatar o editar perfiles", "profiles") {
                    c.task { c.stopPreview(); c.route = "profiles" }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    profiles.forEach { p ->
                        MobileAction("PIN · ${p.optString("name")}") { c.modalData = p; c.modal = "profile-pin" }
                    }
                }
            }
        }
        item(key = "ms-parental") {
            MobileSettingsCard("Control parental · ${if (parentalOn) "Activado" else "Desactivado"}") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MobileAction(if (parentalOn) "Desactivar" else "Activar", selected = parentalOn) { c.modal = "parental-enabled" }
                    MobileAction("Cambiar PIN") { c.modal = "parental-pin" }
                    MobileAction("Categorías") { c.modal = "parental-categories" }
                    MobileAction("Canales") { c.modal = "parental-channels" }
                }
            }
        }
        item(key = "ms-library") {
            MobileSettingsCard("Biblioteca y conexión") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MobileAction("Recargar biblioteca", primary = true) { c.reloadLibrary() }
                    MobileAction("Probar conexión") { c.testNetwork() }
                    MobileAction("Licencias y créditos") { c.modal = "licenses" }
                }
            }
        }
        item(key = "ms-about") {
            MobileSettingsCard("Acerca de XUPER TV") {
                Text(
                    "Versión ${BuildConfig.VERSION_NAME} (código ${BuildConfig.VERSION_CODE}). Perfiles, favoritos e historial locales.",
                    color = XuperColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun MobileSettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = XuperColors.Surface,
        border = BorderStroke(1.dp, XuperColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = XuperColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

/* =========================== CRASH-FREE SPANISH BOTTOM SHEETS =========================== */

@Composable
private fun MobileModalSheet(c: NativeTvController) {
    val modal = c.modal
    val modalKey = remember(modal, c.modalData) { "$modal:${c.modalData}" }
    var text by rememberSaveable(modalKey) { mutableStateOf(c.modalData.optString("query")) }
    var pin by rememberSaveable(modalKey) { mutableStateOf("") }
    var newPin by rememberSaveable(modalKey) { mutableStateOf("") }
    var name by rememberSaveable(modalKey) { mutableStateOf(c.modalData.optString("name")) }
    var avatar by rememberSaveable(modalKey) { mutableIntStateOf(c.modalData.optInt("avatar", 0).coerceIn(0, 9)) }
    var confirmDelete by rememberSaveable(modalKey) { mutableStateOf(false) }
    var minutes by rememberSaveable(modalKey) { mutableStateOf(c.modalData.optInt("minutes", 30).toString()) }
    var quality by rememberSaveable(modalKey) { mutableStateOf("original") }
    var size by rememberSaveable(modalKey) { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = { c.modal = "" },
        containerColor = XuperColors.BgElevated,
        contentColor = XuperColors.TextPrimary,
    ) {
        // Bounded Column with verticalScroll and ZERO nested LazyColumns -> prevents InfiniteMaxHeight crash!
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(xuperModalTitle(modal), color = XuperColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { c.modal = "" }) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = XuperColors.TextSecondary)
                }
            }
            HorizontalDivider(color = XuperColors.BorderSubtle)

            when (modal) {
                "network" -> {
                    Text(c.diagnostics, color = XuperColors.TextSecondary, fontSize = 14.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MobileAction("Probar de nuevo", primary = true) { c.testNetwork() }
                        MobileAction("Limitar a 720p") { c.task { c.call("native-quality", json("maxHeight" to 720)); c.notice = "Calidad máxima: 720p" } }
                        MobileAction("Automática") { c.task { c.call("native-quality", json("maxHeight" to Int.MAX_VALUE)); c.notice = "Calidad automática" } }
                    }
                }

                "profile-select", "unlock" -> {
                    Text(
                        if (modal == "unlock") "Introduce el PIN parental para continuar."
                        else "Introduce el PIN de ${c.modalData.optString("name", "este perfil")}.",
                        color = XuperColors.TextSecondary,
                        fontSize = 14.sp,
                    )
                    MobileField(
                        "PIN",
                        pin,
                        { if (it.length <= 8) pin = it.filter(Char::isDigit) },
                        secret = true,
                        numeric = true,
                        onAction = {
                            if (modal == "unlock") c.unlock(pin) else c.selectProfile(c.modalData, pin)
                        },
                    )
                    MobileAction("Confirmar", primary = true, modifier = Modifier.fillMaxWidth()) {
                        if (modal == "unlock") c.unlock(pin) else c.selectProfile(c.modalData, pin)
                    }
                }

                "profile-create", "profile-edit" -> {
                    val isEdit = modal == "profile-edit"
                    val hasPin = c.modalData.optBoolean("hasPin")
                    MobileField("Nombre del perfil", name, { if (it.length <= 32) name = it })
                    Text("Avatar", color = XuperColors.TextSecondary, fontSize = 13.sp)
                    XuperAvatarPicker(selected = avatar, onSelect = { avatar = it })
                    if (isEdit && hasPin) {
                        MobileField("PIN actual del perfil", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                    }
                    MobileAction("Guardar", primary = true, modifier = Modifier.fillMaxWidth()) {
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
                            MobileAction("Eliminar perfil", danger = true, modifier = Modifier.fillMaxWidth()) { confirmDelete = true }
                        } else {
                            MobileAction("Confirmar eliminación", danger = true, modifier = Modifier.fillMaxWidth()) {
                                c.profileAction("delete", id = c.modalData.optString("id"), pin = pin)
                            }
                        }
                    }
                }

                "profile-pin", "parental-pin" -> {
                    Text("4 dígitos numéricos. Deja el nuevo PIN vacío para desactivarlo.", color = XuperColors.TextSecondary, fontSize = 13.sp)
                    MobileField("PIN actual", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                    MobileField("Nuevo PIN", newPin, { if (it.length <= 6) newPin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                    MobileAction("Guardar PIN", primary = true, modifier = Modifier.fillMaxWidth()) {
                        c.pin(
                            action = if (modal == "parental-pin") "parental" else "profile",
                            old = pin,
                            next = newPin,
                            targetProfileId = c.modalData.optString("id"),
                        )
                    }
                }

                "parental-enabled" -> {
                    val parentalOn = c.prefs.optJSONObject("parental")?.optBoolean("enabled") == true
                    Text("Estado actual: ${if (parentalOn) "Activado" else "Desactivado"}", color = XuperColors.AccentGlow, fontWeight = FontWeight.SemiBold)
                    MobileField("PIN parental", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MobileAction("Activar", primary = !parentalOn, selected = parentalOn, modifier = Modifier.weight(1f)) { c.parentalEnabled(true, pin) }
                        MobileAction("Desactivar", primary = parentalOn, selected = !parentalOn, modifier = Modifier.weight(1f)) { c.parentalEnabled(false, pin) }
                    }
                }

                "parental-categories" -> {
                    val blockedCats = c.prefs.optJSONObject("parental")?.optJSONObject("blockedCategories") ?: JSONObject()
                    MobileField("PIN parental", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                    listOf("live" to "TV en vivo", "movie" to "Películas", "series" to "Series").forEach { (kindKey, kindLabel) ->
                        val arr = blockedCats.optJSONArray(kindKey)
                        c.categories[kindKey].orEmpty().take(30).forEach { cat ->
                            val cid = cat.optString("category_id")
                            val isBlocked = arr != null && (0 until arr.length()).any { arr.optString(it) == cid }
                            MobileAction(
                                "$kindLabel · ${cat.optString("category_name")} (${if (isBlocked) "Bloqueada" else "Permitida"})",
                                selected = isBlocked,
                                danger = isBlocked,
                                modifier = Modifier.fillMaxWidth(),
                            ) { c.parentalBlock(null, kindKey, cid, pin) }
                        }
                    }
                }

                "parental-channels" -> {
                    val blockedIds = remember(c.prefs) {
                        val arr = c.prefs.optJSONObject("parental")?.optJSONArray("blockedChannels")
                        if (arr == null) emptySet() else (0 until arr.length()).map { arr.optString(it) }.toSet()
                    }
                    MobileField("Buscar canal", text, { text = it }, isSearch = true)
                    MobileField("PIN parental", pin, { pin = it.filter(Char::isDigit) }, secret = true, numeric = true)
                    val needle = remember(text) { normalized(text.trim()) }
                    val channels = remember(c.catalogs["live"], needle) {
                        c.catalogs["live"].orEmpty().asSequence().filter { needle.isEmpty() || it.searchName.contains(needle) }.take(40).toList()
                    }
                    channels.forEach { ch ->
                        val isBlocked = ch.id in blockedIds
                        MobileAction(
                            "${ch.name} · ${if (isBlocked) "Bloqueado" else "Permitido"}",
                            selected = isBlocked,
                            danger = isBlocked,
                            modifier = Modifier.fillMaxWidth(),
                        ) { c.parentalBlock(ch, pin = pin) }
                    }
                }

                "channels" -> {
                    MobileField("Buscar canal en vivo", text, { text = it }, isSearch = true)
                    val needle = remember(text) { normalized(text.trim()) }
                    val channels = remember(c.catalogs["live"], c.prefs, needle) {
                        c.allowed("live").asSequence().filter { needle.isEmpty() || it.searchName.contains(needle) }.take(40).toList()
                    }
                    channels.forEach { ch ->
                        MobileAction(ch.name, selected = c.player?.id == ch.id, modifier = Modifier.fillMaxWidth()) {
                            c.modal = ""
                            c.play(ch)
                        }
                    }
                }

                "sports-signals" -> {
                    val activeId = c.player?.id.orEmpty()
                    c.signals.forEachIndexed { idx, sig ->
                        val isCurrent = sig.id == activeId
                        val label = sig.originalName.ifBlank { sig.category.ifBlank { "Señal ${idx + 1}" } }
                        val suffix = if (sig.quality.contains("DRM")) " · DRM" else ""
                        MobileAction(
                            "${idx + 1}. $label$suffix",
                            selected = isCurrent,
                            primary = isCurrent,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            c.modal = ""
                            c.play(sig)
                        }
                    }
                }

                "episodes" -> {
                    c.episodes.take(60).forEach { ep ->
                        MobileAction("T${ep.season} · E${ep.number} — ${ep.name}", selected = c.player?.key == ep.key, modifier = Modifier.fillMaxWidth()) {
                            c.modal = ""
                            c.play(ep)
                        }
                    }
                }

                "audio", "subtitle" -> {
                    val isSub = modal == "subtitle"
                    val tracks = remember(c.playback, isSub) {
                        c.playback.optJSONArray(if (isSub) "subtitleTracks" else "audioTracks").objects()
                    }
                    val currentId = c.playback.optInt(if (isSub) "subtitleTrack" else "audioTrack", -1)
                    if (isSub) {
                        MobileAction("Desactivar subtítulos", selected = currentId < 0, modifier = Modifier.fillMaxWidth()) {
                            c.control("subtitle", -1); c.modal = ""
                        }
                    }
                    if (tracks.isEmpty()) {
                        Text(
                            if (isSub) "No hay subtítulos disponibles." else "Solo hay una pista de audio.",
                            color = XuperColors.TextSecondary,
                        )
                    } else {
                        tracks.forEachIndexed { idx, t ->
                            val id = t.optInt("id", idx)
                            MobileAction(t.optString("name", "Pista ${idx + 1}"), selected = id == currentId, modifier = Modifier.fillMaxWidth()) {
                                c.control(if (isSub) "subtitle" else "audio", id); c.modal = ""
                            }
                        }
                    }
                }

                "buffer" -> {
                    val currentMs = c.prefs.optInt("bufferMs", 10000)
                    Text("Búfer inicial para reproducción estable.", color = XuperColors.TextSecondary, fontSize = 13.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 20, 30).forEach { sec ->
                            val ms = sec * 1000
                            MobileAction("${sec} s", selected = currentMs == ms) { c.setting("bufferMs", ms); c.modal = "" }
                        }
                    }
                }

                "download-probe" -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = XuperColors.AccentGlow, strokeWidth = 2.5.dp)
                        Text("Analizando archivo de vídeo…", color = XuperColors.TextSecondary)
                    }
                }

                "download" -> {
                    val source = c.modalData.optJSONObject("source") ?: JSONObject()
                    val estimated = remember(source, quality, size) {
                        runCatching { DownloadPolicy.plan(source, quality, size.toDoubleOrNull() ?: 0.0) }.getOrDefault(JSONObject())
                    }
                    val estMb = estimated.optLong("estimatedBytes", 0L) / (1024.0 * 1024.0)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("original" to "Original", "1080" to "1080p", "720" to "720p", "480" to "480p").forEach { (k, lbl) ->
                            MobileAction(lbl, selected = quality == k) { quality = k }
                        }
                    }
                    MobileField("Tamaño objetivo en MB (opcional)", size, { size = it.filter { ch -> ch.isDigit() || ch == '.' } }, numeric = true)
                    if (estMb > 0.0) Text("Estimado: ${String.format(Locale.US, "%.0f", estMb)} MB", color = XuperColors.AccentGlow, fontSize = 13.sp)
                    MobileAction("Elegir destino y descargar", primary = true, modifier = Modifier.fillMaxWidth()) {
                        c.startDownload(quality, size.toDoubleOrNull() ?: 0.0)
                    }
                }

                "record" -> {
                    val isRec = c.host.recorder?.running == true
                    MobileField("Duración en minutos (1–240)", minutes, { minutes = it.filter(Char::isDigit) }, numeric = true)
                    if (!isRec) {
                        MobileAction("Iniciar grabación", primary = true, modifier = Modifier.fillMaxWidth()) {
                            c.record((minutes.toIntOrNull() ?: 30).coerceIn(1, 240))
                        }
                    } else {
                        MobileAction("Detener grabación", danger = true, modifier = Modifier.fillMaxWidth()) {
                            c.task { c.call("record-stop"); c.modal = "" }
                        }
                    }
                }

                "record-delete" -> {
                    Text("¿Eliminar \"${c.modalData.optString("name", "esta grabación")}\"?", color = XuperColors.TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MobileAction("Eliminar", danger = true, modifier = Modifier.weight(1f)) {
                            c.recording("delete", c.modalData)
                            c.modal = ""
                        }
                        MobileAction("Cancelar", modifier = Modifier.weight(1f)) { c.modal = "" }
                    }
                }

                "licenses" -> {
                    Text("XUPER TV Android · Versión ${BuildConfig.VERSION_NAME}", color = XuperColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Interfaz nativa Kotlin y Jetpack Compose.\nNúcleo de normalización e indexación en Rust (JNI).\nReproducción multimedia mediante AndroidX Media3 y libVLC.\nDescargas y grabaciones locales mediante FFmpegKit.",
                        color = XuperColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }

                else -> {
                    Text("Esta opción no está disponible en esta edición.", color = XuperColors.TextSecondary)
                }
            }
        }
    }
}
