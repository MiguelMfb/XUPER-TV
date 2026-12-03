package com.xupertv.plus.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** High-contrast Live TV action/category pill guaranteed to keep crisp white text on every TV panel. */
@Composable
private fun LivePill(
    label: String,
    selected: Boolean = false,
    primary: Boolean = false,
    accent: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 38.dp).onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(999.dp),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
        border =
            BorderStroke(
                width = if (focused) 2.5.dp else 1.2.dp,
                color =
                    when {
                        focused -> XuperColors.AccentGlow
                        primary -> XuperColors.AccentGlow
                        accent -> XuperColors.Secondary
                        selected -> XuperColors.AccentGlow
                        else -> XuperColors.BorderSubtle
                    },
            ),
        colors =
            ButtonDefaults.outlinedButtonColors(
                contentColor = XuperColors.TextPrimary,
                containerColor =
                    when {
                        focused -> XuperColors.Accent
                        primary -> XuperColors.Accent
                        accent -> Color(0xCC181B2C)
                        selected -> XuperColors.SelectedTint
                        else -> XuperColors.GlassSurface
                    },
            ),
    ) {
        Text(
            label,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 12.sp,
            fontWeight = if (primary || selected || focused || accent) FontWeight.Bold else FontWeight.SemiBold,
        )
    }
}

private val PlutoGuideBackdrop =
    Brush.verticalGradient(
        listOf(
            Color(0x00000000),
            Color(0xCC000000),
            Color(0xF005070E),
            Color(0xFA000000),
        )
    )

/**
 * Pluto TV / YouTube TV Live Broadcast Guide:
 * - Full-screen live video of the last watched channel plays immediately behind the translucent guide!
 * - Upper ~45% stays open & unobstructed with cinema channel nameplate + 1-click Fullscreen/Audio/Signals/Search
 * - Lower ~55% shows a clean Pluto TV horizontal category ribbon + full-width broadcast EPG timeline guide
 * - 1st OK tunes any channel into the live stage; 2nd OK (or Fullscreen pill) promotes in 0ms to full-screen TV
 */
@Composable
internal fun NativeLiveScreen(c: NativeTvController, tv: Boolean) {
    MaterialTheme(
        colorScheme =
            darkColorScheme(
                primary = XuperColors.Accent,
                onPrimary = Color.White,
                background = XuperColors.BgDeep,
                surface = XuperColors.Surface,
                onSurface = Color.White,
                onSurfaceVariant = XuperColors.TextSecondary,
            )
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            NativeLiveContent(c, tv)
        }
    }
}

@Composable
private fun NativeLiveContent(c: NativeTvController, tv: Boolean) {
    val profileId = c.prefs.optString("profileId")
    val policy = remember(c.prefs) { c.prefs.optJSONObject("parental")?.toString().orEmpty() }

    var country by rememberSaveable { mutableStateOf("") }
    var editorial by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var listMode by rememberSaveable { mutableStateOf("all") } // "all", "favorites", "recent"

    var options by remember { mutableStateOf(JSONObject()) }
    var channels by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var offset by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf("") }

    var highlighted by remember { mutableStateOf<TvItem?>(null) }
    var highlightedSources by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var signalSheetChannel by remember { mutableStateOf<TvItem?>(null) }
    var signalSheetSources by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    var showCountryDialog by remember { mutableStateOf(false) }
    var showSearchDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val tvList = rememberLazyListState()
    val firstChannelFocus = remember { FocusRequester() }
    var pageJob by remember { mutableStateOf<Job?>(null) }
    var pageToken by remember { mutableIntStateOf(0) }

    fun loadNextPage(reset: Boolean = false) {
        if (reset) {
            pageJob?.cancel()
            pageToken++
            channels = emptyList()
            offset = 0
            more = true
            failure = ""
            loading = false
        }
        if (loading || (!reset && !more)) return
        val myToken = pageToken
        loading = true
        pageJob =
            scope.launch {
                try {
                    if (reset) {
                        c.requireCatalog("live")
                        options = c.liveOptions()
                    }
                    val result = c.livePage(country, editorial, query, if (reset) 0 else offset)
                    if (myToken != pageToken) return@launch
                    channels =
                        if (reset) result.items.distinctBy { it.canonicalKey.ifEmpty { it.key } }
                        else (channels + result.items).distinctBy { it.canonicalKey.ifEmpty { it.key } }
                    offset = result.nextOffset
                    more = result.more
                    failure = ""
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (myToken == pageToken) {
                        failure = "No se pudo cargar la lista de canales."
                        more = false
                    }
                } finally {
                    if (myToken == pageToken) loading = false
                }
            }
    }

    LaunchedEffect(draft) {
        delay(220)
        query = draft
    }

    LaunchedEffect(country, editorial, query, c.catalogs["live"], policy, profileId) {
        loadNextPage(reset = true)
    }

    LaunchedEffect(grid, tvList, country, editorial, query, listMode, profileId) {
        snapshotFlow {
            if (tv) tvList.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            else grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        }.collect { last ->
            if (listMode == "all" && last >= 0 && channels.isNotEmpty() && last >= channels.size - 12 && more && !loading) {
                loadNextPage(reset = false)
            }
        }
    }

    val countryNames =
        remember(c.liveTaxonomy) {
            c.liveTaxonomy.rules.optJSONArray("countries").objects().associate {
                it.optString("code") to it.optString("name")
            }
        }
    val categoryNames =
        remember(c.liveTaxonomy) {
            c.liveTaxonomy.rules.optJSONArray("categories").objects().associate {
                it.optString("id") to it.optString("name")
            }
        }
    val optionCountries = remember(options) { options.optJSONArray("countries").objects() }
    val optionCategories = remember(options) { options.optJSONArray("categories").objects() }

    var favoriteRows by remember { mutableStateOf<List<TvItem>>(emptyList()) }
    LaunchedEffect(c.prefs, c.catalogs["live"], policy, profileId) {
        if (c.catalogs["live"] != null) {
            favoriteRows = runCatching { c.liveFavorites() }.getOrDefault(emptyList())
        }
    }
    val recentRows = remember(c.prefs) { c.recentLiveChannels() }
    val lastWatched = remember(c.prefs) { c.lastLiveChannel() }

    val visible =
        when (listMode) {
            "favorites" -> favoriteRows
            "recent" -> recentRows
            else -> channels
        }
    val tuned = c.livePreviewItem
    val featured =
        visible.find { it.canonicalKey.ifEmpty { it.key } == highlighted?.canonicalKey?.ifEmpty { highlighted?.key } }
            ?: highlighted
            ?: tuned
            ?: visible.firstOrNull()
    val totalSignals = c.liveSignalCount.takeIf { it > 0 } ?: c.catalogs["live"]?.size ?: 0
    val hasFilter = country.isNotEmpty() || editorial.isNotEmpty() || query.isNotBlank() || listMode != "all"

    // Auto-tune the user's last watched channel (or first available) in FULL-SCREEN preview on entry.
    LaunchedEffect(channels.isNotEmpty(), c.player, c.route, c.tab) {
        if (c.player == null && c.route == "browse" && c.tab == "live") {
            val candidate = c.livePreviewItem ?: lastWatched ?: favoriteRows.firstOrNull() ?: channels.firstOrNull()
            if (candidate != null) {
                if (highlighted == null) highlighted = candidate
                if (c.previewSession < 0 && c.livePreviewState != "connecting") {
                    c.tuneLivePreview(candidate)
                }
            }
        }
    }

    val signalTarget = tuned ?: featured
    LaunchedEffect(signalTarget?.canonicalKey, signalTarget?.id, tv) {
        highlightedSources = emptyList()
        if (!tv || signalTarget == null) return@LaunchedEffect
        delay(160)
        highlightedSources = runCatching { c.liveSources(signalTarget) }.getOrDefault(listOf(signalTarget))
    }

    LaunchedEffect(signalSheetChannel) {
        signalSheetSources = emptyList()
        val ch = signalSheetChannel ?: return@LaunchedEffect
        signalSheetSources = runCatching { c.liveSources(ch) }.getOrDefault(listOf(ch)).ifEmpty { listOf(ch) }
    }

    var initialFocused by remember { mutableStateOf(false) }
    LaunchedEffect(tv, visible.isNotEmpty()) {
        if (tv && visible.isNotEmpty() && !initialFocused && c.returningFocus["live"] == null) {
            initialFocused = true
            withFrameNanos {}
            runCatching { firstChannelFocus.requestFocus() }
        }
    }

    if (tv) {
        // =================== PLUTO TV FULL-SCREEN STAGE + TRANSLUCENT EPG GUIDE ===================
        val activeChannel = tuned ?: featured
        val currentProgram = c.livePreviewEpg.firstOrNull()
        val nextProgram = c.livePreviewEpg.getOrNull(1)
        val sources = if (c.livePreviewSignals.size > 1) c.livePreviewSignals else highlightedSources
        val nowClock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }

        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .testTag("live-editorial-tv"),
        ) {
            // LAYER 1: Full-Viewport Live Video Stage ("Vista completa del último canal")
            // Reports full Live screen bounds to hardware TextureView so the last channel plays edge-to-edge!
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .testTag("live-preview-box")
                        .background(if (c.previewVisible) Color.Transparent else Color(0xFF0A0A0D))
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
                            c.updateLivePreviewRect(rectJson)
                        },
            ) {
                if (!c.previewVisible && activeChannel != null) {
                    Column(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 52.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        XuperArt(
                            url = activeChannel.poster,
                            fallbackLabel = activeChannel.name,
                            scale = ContentScale.Fit,
                            maxWidthPx = 220,
                            maxHeightPx = 120,
                            logoMode = true,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                        )
                        if (c.livePreviewState == "error") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("No se pudo abrir esta señal previa", color = XuperColors.Danger, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                LivePill("Reintentar", primary = true) { c.tuneLivePreview(activeChannel) }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(16.dp), color = XuperColors.Accent, strokeWidth = 2.dp)
                                Text(
                                    if (c.livePreviewState == "buffering") "Cargando emisión en directo…"
                                    else "Sintonizando ${activeChannel.name}…",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // LAYER 2: Sleek Top Broadcast Stage + Bottom Pluto TV Guide
            Column(Modifier.fillMaxSize()) {
                // TOP ~44%: Open Full-Width Live Video Stage with Floating Pluto TV Nameplate & Controls
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(0.44f)
                            .background(XuperBrushes.HudTop)
                            .padding(horizontal = 28.dp, vertical = 12.dp),
                ) {
                    // Top-left active broadcast overlay
                    if (activeChannel != null) {
                        Row(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth(0.58f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xB80A0A0D))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            XuperArt(
                                url = activeChannel.poster,
                                fallbackLabel = activeChannel.name,
                                scale = ContentScale.Fit,
                                maxWidthPx = 120,
                                maxHeightPx = 120,
                                logoMode = true,
                                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Row(
                                        Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(XuperColors.LiveRed)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
                                        Text("EN VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
                                    }
                                    if (lastWatched?.id == activeChannel.id) {
                                        Text("ÚLTIMO VISTO", color = XuperColors.AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    val countryLbl = countryNames[activeChannel.countryCode] ?: activeChannel.countryCode
                                    if (countryLbl.isNotBlank()) {
                                        Text(
                                            "${xuperFlag(activeChannel.countryCode)} $countryLbl · ${activeChannel.quality.ifBlank { "HD" }}",
                                            color = XuperColors.TextSecondary,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Text(
                                    activeChannel.name,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val epgLine =
                                    currentProgram?.optString("title")?.takeIf { it.isNotBlank() }?.let { "Ahora: $it" }
                                        ?: (categoryNames[activeChannel.primaryCategory] ?: activeChannel.primaryCategory).takeIf { it.isNotBlank() }?.let { "Emisión en directo · $it" }
                                        ?: "Emisión en directo · Pulsa Pantalla completa para ver sin guía"
                                Text(
                                    epgLine,
                                    color = XuperColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (nextProgram != null && nextProgram.optString("title").isNotBlank()) {
                                    Text(
                                        "Luego: ${nextProgram.optString("title")}",
                                        color = XuperColors.TextMuted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Bottom-right sleek broadcast action pills (zero emojis)
                    Row(
                        Modifier.align(Alignment.BottomEnd),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (activeChannel != null) {
                            val isFav = c.favorite(activeChannel)
                            LivePill("Pantalla completa", primary = true) {
                                c.returningFocus["live"] = activeChannel.canonicalKey.ifEmpty { activeChannel.key }
                                c.play(activeChannel)
                            }
                            LivePill("Multipantalla (2)", accent = true) {
                                c.openMultiScreen(activeChannel)
                            }
                            LivePill(if (c.livePreviewMuted) "Sin audio" else "Audio activo", selected = !c.livePreviewMuted) {
                                c.toggleLivePreviewMute()
                            }
                            LivePill(if (isFav) "En Mi lista" else "+ Mi lista", selected = isFav) {
                                c.toggleFavorite(activeChannel)
                            }
                            if (sources.size > 1) {
                                LivePill("Señales (${sources.size})") {
                                    signalSheetChannel = activeChannel
                                }
                            }
                        }
                        LivePill(if (query.isBlank()) "Buscar" else "Buscar: ${query.take(8)}", selected = query.isNotBlank()) {
                            showSearchDialog = true
                        }
                    }
                }

                // BOTTOM ~56%: Pluto TV Translucent Obsidian EPG Channel Guide
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(0.56f)
                            .background(PlutoGuideBackdrop)
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Pluto TV Horizontal Category Ribbon
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item(key = "pluto-all") {
                            LivePill(
                                "Todos ($totalSignals)",
                                selected = listMode == "all" && editorial.isEmpty() && country.isEmpty() && query.isEmpty(),
                                primary = listMode == "all" && editorial.isEmpty() && country.isEmpty() && query.isEmpty(),
                            ) {
                                listMode = "all"; editorial = ""; country = ""; draft = ""; query = ""
                            }
                        }
                        if (recentRows.isNotEmpty()) {
                            item(key = "pluto-recent") {
                                LivePill("Recientes (${recentRows.size})", selected = listMode == "recent") {
                                    listMode = if (listMode == "recent") "all" else "recent"
                                }
                            }
                        }
                        item(key = "pluto-fav") {
                            LivePill("Mis canales (${favoriteRows.size})", selected = listMode == "favorites") {
                                listMode = if (listMode == "favorites") "all" else "favorites"
                            }
                        }
                        item(key = "pluto-country") {
                            val countryLabel =
                                if (country.isEmpty()) "País: Todos"
                                else "${xuperFlag(country)} · ${countryNames[country] ?: country}"
                            LivePill(countryLabel, selected = country.isNotEmpty()) { showCountryDialog = true }
                        }
                        items(optionCategories, key = { "pluto-cat-${it.optString("id")}" }) { row ->
                            val id = row.optString("id")
                            val count = row.optInt("count")
                            LivePill(
                                label = "${categoryNames[id] ?: id} ($count)",
                                selected = listMode == "all" && editorial == id,
                                primary = listMode == "all" && editorial == id,
                            ) {
                                listMode = "all"
                                editorial = if (editorial == id) "" else id
                            }
                        }
                    }

                    // Pluto TV Guide Column Headers (Station | On Now Timeline)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val heading =
                            when {
                                listMode == "favorites" -> "MIS CANALES"
                                listMode == "recent" -> "RECIENTES"
                                query.isNotBlank() -> "RESULTADOS PARA \"${query.uppercase(Locale.ROOT)}\""
                                editorial.isNotEmpty() -> (categoryNames[editorial] ?: editorial).uppercase(Locale.ROOT)
                                country.isNotEmpty() -> "${xuperFlag(country)} · ${(countryNames[country] ?: country).uppercase(Locale.ROOT)}"
                                else -> "GUÍA DE CANALES EN VIVO"
                            }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.width(3.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(XuperColors.Accent))
                            Text(heading, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                            Text("· AHORA ($nowClock)", color = XuperColors.AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "1×OK: Sintonizar · 2×OK: Pantalla completa",
                            color = XuperColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    // Full-Width Pluto TV Channel Guide Rows
                    LazyColumn(
                        state = tvList,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        itemsIndexed(visible, key = { _, it -> it.canonicalKey.ifEmpty { it.key } }) { idx, item ->
                            val isTuned =
                                tuned != null &&
                                    (tuned.id == item.id ||
                                        (tuned.canonicalKey.isNotEmpty() && tuned.canonicalKey == item.canonicalKey))
                            PlutoGuideRow(
                                c = c,
                                index = idx + 1,
                                item = item,
                                categoryLabel = categoryNames[item.primaryCategory] ?: item.primaryCategory,
                                epgTitle = if (isTuned) currentProgram?.optString("title").orEmpty() else "",
                                nextTitle = if (isTuned) nextProgram?.optString("title").orEmpty() else "",
                                isTuned = isTuned,
                                restore = c.returningFocus["live"] == item.canonicalKey,
                                initialRequester = if (idx == 0) firstChannelFocus else null,
                                onHighlight = { highlighted = item },
                                onActivate = {
                                    c.returningFocus["live"] = item.canonicalKey.ifEmpty { item.key }
                                    highlighted = item
                                    if (isTuned) {
                                        c.play(tuned ?: item)
                                    } else {
                                        c.tuneLivePreview(item)
                                    }
                                },
                            )
                        }
                        if (loading) {
                            item(key = "tv-live-loading") {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(Modifier.size(18.dp), color = XuperColors.Accent, strokeWidth = 2.dp)
                                    Text("Cargando guía de canales…", color = XuperColors.TextSecondary, fontSize = 13.sp)
                                }
                            }
                        }
                        if (failure.isNotEmpty()) {
                            item(key = "tv-live-fail") {
                                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(failure, color = XuperColors.Danger, fontSize = 13.sp)
                                    LivePill("Reintentar", primary = true) { loadNextPage(reset = true) }
                                }
                            }
                        }
                        if (!loading && failure.isEmpty() && visible.isEmpty()) {
                            item(key = "tv-live-empty") {
                                Row(Modifier.padding(vertical = 12.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        when (listMode) {
                                            "favorites" -> "Aún no guardaste canales en Mi lista."
                                            "recent" -> "Aún no has sintonizado canales recientes."
                                            else -> "No hay canales con este filtro."
                                        },
                                        color = XuperColors.TextSecondary,
                                        fontSize = 13.sp,
                                    )
                                    if (hasFilter) {
                                        LivePill("Mostrar todos", primary = true) {
                                            listMode = "all"; country = ""; editorial = ""; draft = ""; query = ""
                                        }
                                    }
                                }
                            }
                        }
                        if (more && !loading && listMode == "all" && visible.isNotEmpty()) {
                            item(key = "tv-live-more") {
                                LivePill("Cargar más canales en la guía", modifier = Modifier.fillMaxWidth()) { loadNextPage(reset = false) }
                            }
                        }
                    }
                }
            }
        }
    } else {
        // =================== MOBILE / TABLET LIVE TV WITH TOP 16:9 PREVIEW DOCK ===================
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("live-editorial-grid"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val activeChannel = tuned ?: featured
            if (activeChannel != null) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(186.dp)
                            .testTag("live-preview-box")
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (c.previewVisible) Color.Transparent else Color(0xFF0A0A0D))
                            .border(1.2.dp, XuperColors.Accent.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                            .onGloballyPositioned { coords ->
                                val b = coords.boundsInRoot()
                                c.updateLivePreviewRect(
                                    json(
                                        "x" to b.left.toInt(),
                                        "y" to b.top.toInt(),
                                        "width" to b.width.toInt(),
                                        "height" to b.height.toInt(),
                                        "viewportWidth" to c.host.root.width.coerceAtLeast(1),
                                        "viewportHeight" to c.host.root.height.coerceAtLeast(1),
                                    )
                                )
                            }
                            .clickable { c.play(activeChannel) },
                ) {
                    if (!c.previewVisible) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            XuperArt(
                                url = activeChannel.poster,
                                fallbackLabel = activeChannel.name,
                                scale = ContentScale.Fit,
                                maxWidthPx = 200,
                                maxHeightPx = 120,
                                logoMode = true,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (c.livePreviewState == "error") "Toca para abrir en pantalla completa"
                                else "Sintonizando ${activeChannel.name}…",
                                color = Color.White,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .background(XuperBrushes.HudTop)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            Modifier.clip(RoundedCornerShape(6.dp)).background(XuperColors.LiveRed).padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
                            Text("EN VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xCC0A0A0D))
                                    .clickable { c.toggleLivePreviewMute() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(if (c.livePreviewMuted) "Silencio" else "Audio", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(XuperColors.Accent)
                                    .clickable { c.play(activeChannel) }
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text("Ampliar", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(XuperBrushes.HudBottom)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(activeChannel.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(
                            "Señales",
                            color = XuperColors.AccentCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { signalSheetChannel = activeChannel }.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Buscar canal en vivo… ($totalSignals)", color = XuperColors.TextMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = XuperColors.TextSecondary) },
                trailingIcon =
                    if (draft.isNotEmpty()) {
                        { IconButton(onClick = { draft = ""; query = "" }) { Icon(Icons.Default.Close, contentDescription = "Limpiar", tint = Color.White) } }
                    } else null,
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
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (recentRows.isNotEmpty()) {
                    item(key = "m-recent") {
                        LivePill("Recientes (${recentRows.size})", selected = listMode == "recent") {
                            listMode = if (listMode == "recent") "all" else "recent"
                        }
                    }
                }
                item(key = "m-fav") {
                    LivePill("Mis canales (${favoriteRows.size})", selected = listMode == "favorites") {
                        listMode = if (listMode == "favorites") "all" else "favorites"
                    }
                }
                item(key = "m-country-btn") {
                    val label =
                        if (country.isEmpty()) "País: Todos"
                        else "${xuperFlag(country)} · ${countryNames[country] ?: country}"
                    LivePill(label, selected = country.isNotEmpty()) { showCountryDialog = true }
                }
                if (hasFilter) {
                    item(key = "m-clear") {
                        LivePill("Limpiar") {
                            listMode = "all"; country = ""; editorial = ""; draft = ""; query = ""
                        }
                    }
                }
                items(optionCategories, key = { "m-cat-${it.optString("id")}" }) { row ->
                    val id = row.optString("id")
                    LivePill(categoryNames[id] ?: id, selected = listMode == "all" && editorial == id) {
                        listMode = "all"
                        editorial = if (editorial == id) "" else id
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(146.dp),
                state = grid,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(visible, key = { it.canonicalKey.ifEmpty { it.key } }) { item ->
                    val isTuned = tuned != null && (tuned.id == item.id || (tuned.canonicalKey.isNotEmpty() && tuned.canonicalKey == item.canonicalKey))
                    LiveMobileChannelCard(
                        c = c,
                        item = item,
                        isTuned = isTuned,
                        onPlay = {
                            if (isTuned) c.play(tuned ?: item)
                            else {
                                highlighted = item
                                c.tuneLivePreview(item)
                            }
                        },
                        onSignals = { signalSheetChannel = item },
                    )
                }
                if (loading) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "m-live-load") {
                        Box(Modifier.fillMaxWidth().padding(14.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = XuperColors.Accent, strokeWidth = 2.5.dp)
                        }
                    }
                }
                if (failure.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "m-live-err") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(failure, color = XuperColors.Danger)
                            LivePill("Reintentar", primary = true) { loadNextPage(reset = true) }
                        }
                    }
                }
                if (!loading && failure.isEmpty() && visible.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "m-live-empty") {
                        Text(
                            if (listMode == "favorites") "Guarda tus canales favoritos para verlos aquí."
                            else "No encontramos canales con este filtro.",
                            color = XuperColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
            }
        }
    }

    // Country Picker Dialog
    if (showCountryDialog) {
        val countryFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { countryFocus.requestFocus() } }
        AlertDialog(
            onDismissRequest = { showCountryDialog = false },
            containerColor = XuperColors.BgElevated,
            titleContentColor = Color.White,
            title = { Text("Filtrar por país", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LivePill(
                        "Todos los países",
                        selected = country.isEmpty(),
                        modifier = Modifier.fillMaxWidth().focusRequester(countryFocus),
                    ) { country = ""; showCountryDialog = false }
                    optionCountries.forEach { row ->
                        val id = row.optString("id")
                        LivePill(
                            "${xuperFlag(id)} ${countryNames[id] ?: id} (${row.optInt("count")})",
                            selected = country == id,
                            modifier = Modifier.fillMaxWidth(),
                        ) { country = id; listMode = "all"; showCountryDialog = false }
                    }
                }
            },
            confirmButton = { LivePill("Cerrar") { showCountryDialog = false } },
        )
    }

    // TV On-Demand Search Dialog with Quick Suggestion Chips
    if (showSearchDialog) {
        val searchFocus = remember { FocusRequester() }
        val quickQueries = remember { listOf("ESPN", "WIN", "Caracol", "RCN", "HBO", "Noticias", "Deportes", "Infantil") }
        LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
        AlertDialog(
            onDismissRequest = { showSearchDialog = false },
            containerColor = XuperColors.BgElevated,
            titleContentColor = Color.White,
            title = { Text("Buscar canal en vivo", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Ej: ESPN, WIN, Caracol, HBO…", color = XuperColors.TextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { query = draft; listMode = "all"; showSearchDialog = false }),
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = XuperColors.BorderSubtle,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedContainerColor = XuperColors.Surface,
                                unfocusedContainerColor = XuperColors.Surface,
                            ),
                        modifier = Modifier.fillMaxWidth().focusRequester(searchFocus),
                        shape = RoundedCornerShape(14.dp),
                    )
                    Text("Búsquedas rápidas", color = XuperColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickQueries, key = { it }) { q ->
                            LivePill(q, selected = draft.equals(q, ignoreCase = true)) {
                                draft = q
                                query = q
                                listMode = "all"
                                showSearchDialog = false
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (draft.isNotEmpty()) {
                        LivePill("Limpiar") { draft = ""; query = ""; showSearchDialog = false }
                    }
                    LivePill("Buscar", primary = true) { query = draft; listMode = "all"; showSearchDialog = false }
                }
            },
        )
    }

    // Multi-Signal Picker (both TV & Mobile)
    signalSheetChannel?.let { current ->
        AlertDialog(
            onDismissRequest = { signalSheetChannel = null },
            containerColor = XuperColors.BgElevated,
            titleContentColor = Color.White,
            title = { Text("Señales · ${current.name}", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (signalSheetSources.isEmpty()) {
                        Text("Buscando señales alternativas…", color = XuperColors.TextSecondary)
                    } else {
                        signalSheetSources.forEachIndexed { idx, src ->
                            LivePill("▶ Señal ${idx + 1} · ${src.quality.ifBlank { "HD" }}", selected = tuned?.id == src.id, modifier = Modifier.fillMaxWidth()) {
                                signalSheetChannel = null
                                c.signals = signalSheetSources
                                c.tuneLivePreview(src, specificSignal = true)
                            }
                        }
                    }
                }
            },
            confirmButton = { LivePill("Cerrar") { signalSheetChannel = null } },
        )
    }
}

/** Pluto TV-inspired full-width EPG guide row: [Channel # + Logo + Name] | [Live Program Timeline Bar] */
@Composable
private fun PlutoGuideRow(
    c: NativeTvController,
    index: Int,
    item: TvItem,
    categoryLabel: String,
    epgTitle: String,
    nextTitle: String,
    isTuned: Boolean,
    restore: Boolean,
    initialRequester: FocusRequester?,
    onHighlight: () -> Unit,
    onActivate: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val restoreFocus = remember { FocusRequester() }
    val isFav = c.favorite(item)
    LaunchedEffect(restore) {
        if (restore) {
            withFrameNanos {}
            if (runCatching { restoreFocus.requestFocus() }.isSuccess) c.returningFocus.remove("live")
        }
    }
    val mod =
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .let { if (initialRequester != null) it.focusRequester(initialRequester) else it }
            .focusRequester(restoreFocus)
            .onFocusChanged {
                focused = it.isFocused
                if (focused) onHighlight()
            }

    OutlinedButton(
        onClick = onActivate,
        modifier = mod,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
        border =
            BorderStroke(
                width = if (focused) 2.5.dp else if (isTuned) 1.6.dp else 1.dp,
                color =
                    when {
                        focused -> XuperColors.AccentGlow
                        isTuned -> XuperColors.Accent
                        else -> Color.White.copy(alpha = 0.12f)
                    },
            ),
        colors =
            ButtonDefaults.outlinedButtonColors(
                contentColor = XuperColors.TextPrimary,
                containerColor =
                    when {
                        focused -> XuperColors.SelectedTint
                        isTuned -> Color(0xE00D1838)
                        else -> Color(0xCC0B0D16)
                    },
            ),
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left live crimson accent indicator bar
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(
                        when {
                            focused -> Color.White
                            isTuned -> XuperColors.Accent
                            else -> Color.Transparent
                        }
                    )
            )
            // Station Column (Channel # + Logo Plate + Channel Name)
            Row(
                Modifier
                    .width(268.dp)
                    .fillMaxHeight()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    index.toString().padStart(2, '0'),
                    color = if (focused || isTuned) XuperColors.AccentCyan else XuperColors.TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Black,
                )
                XuperArt(
                    url = item.poster,
                    fallbackLabel = item.name,
                    scale = ContentScale.Fit,
                    maxWidthPx = 120,
                    maxHeightPx = 120,
                    logoMode = true,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item.name,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = if (focused || isTuned) FontWeight.ExtraBold else FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${xuperFlag(item.countryCode)} · ${item.quality.ifBlank { "HD" }}${if (isFav) " · Mi lista" else ""}",
                        color = XuperColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                    )
                }
            }

            // Hairline divider separating Station from Program Timeline
            Box(Modifier.width(1.dp).fillMaxHeight(0.66f).background(Color.White.copy(alpha = 0.14f)))

            // Program Timeline Column (Pluto TV style "On Now" bar)
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (isTuned) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(XuperColors.LiveRed))
                        }
                        Text(
                            epgTitle.ifBlank {
                                if (categoryLabel.isNotBlank()) "En emisión · $categoryLabel"
                                else "Transmisión en directo · ${item.quality.ifBlank { "HD" }}"
                            },
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Pluto TV live progress bar
                    Box(
                        Modifier
                            .fillMaxWidth(0.75f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.16f))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(if (isTuned) 0.58f else 0.32f)
                                .fillMaxHeight()
                                .background(if (isTuned || focused) XuperColors.Accent else Color.White.copy(alpha = 0.45f))
                        )
                    }
                    if (nextTitle.isNotBlank()) {
                        Text(
                            "A continuación: $nextTitle",
                            color = XuperColors.TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Right-side clear remote action pill
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                isTuned -> XuperColors.Accent
                                focused -> Color.White.copy(alpha = 0.18f)
                                else -> Color.Transparent
                            }
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        when {
                            isTuned && focused -> "OK: Pantalla completa"
                            isTuned -> "EN PANTALLA"
                            focused -> "OK: Sintonizar"
                            else -> "EN VIVO"
                        },
                        color = if (isTuned || focused) Color.White else XuperColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveMobileChannelCard(
    c: NativeTvController,
    item: TvItem,
    isTuned: Boolean,
    onPlay: () -> Unit,
    onSignals: () -> Unit,
) {
    val isFav = c.favorite(item)
    Surface(
        onClick = onPlay,
        shape = RoundedCornerShape(16.dp),
        color = if (isTuned) XuperColors.SelectedTint else XuperColors.BgElevated,
        border = BorderStroke(if (isTuned) 1.8.dp else 1.dp, if (isTuned) XuperColors.AccentGlow else XuperColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth()) {
                XuperArt(
                    url = item.poster,
                    fallbackLabel = item.name,
                    scale = ContentScale.Fit,
                    maxWidthPx = 220,
                    maxHeightPx = 140,
                    logoMode = true,
                    modifier = Modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(10.dp)),
                )
                if (isTuned) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(XuperColors.LiveRed)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("EN PANTALLA", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(0xBB0A0A0D))
                        .clickable { c.toggleFavorite(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorito",
                        tint = if (isFav) XuperColors.AccentGlow else Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Text(
                item.name,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp,
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (isTuned) "Toca = Ampliar" else "${xuperFlag(item.countryCode)} ${item.quality.ifBlank { "EN VIVO" }}",
                    color = if (isTuned) XuperColors.AccentCyan else XuperColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
                Text(
                    "Señales",
                    color = XuperColors.AccentGlow,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onSignals() }.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}
