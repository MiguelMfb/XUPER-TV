@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.xupertv.plus.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import org.json.JSONObject

/* =========================== SHARED HELPERS =========================== */

internal fun formatSportsHour(startMs: Long): String {
    if (startMs <= 0L) return "--:--"
    return SimpleDateFormat("hh:mm a", Locale.US).format(Date(startMs)).uppercase(Locale.ROOT)
}

internal fun formatSportsDateShort(startMs: Long): String {
    if (startMs <= 0L) return ""
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = startMs }
    val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
    val dayDiff = target.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "Hoy"
        sameYear && dayDiff == 1 -> "Mañana"
        sameYear && dayDiff == -1 -> "Ayer"
        else -> SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(startMs))
    }
}

internal fun formatSportsKickoff(startMs: Long): String {
    if (startMs <= 0L) return "Por confirmar"
    return "${formatSportsDateShort(startMs)} · ${formatSportsHour(startMs)}"
}

/** Exact GeeSports APK (kd/a.java & kd/b.java) live elapsed clock (HH:MM:SS) or countdown. */
internal fun formatSportsLiveTimer(startMs: Long, status: String, nowMs: Long): String {
    if (startMs <= 0L) return ""
    return when (status) {
        "live" -> {
            val elapsed = (nowMs - startMs).coerceAtLeast(0L)
            val h = (elapsed / 3_600_000L) % 24L
            val m = (elapsed / 60_000L) % 60L
            val s = (elapsed / 1_000L) % 60L
            String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
        }
        "upcoming" -> {
            val rem = (startMs - nowMs).coerceAtLeast(0L)
            val days = rem / 86_400_000L
            val hours = (rem / 3_600_000L) % 24L
            val mins = (rem / 60_000L) % 60L
            val secs = (rem / 1_000L) % 60L
            when {
                days > 0L -> if (days == 1L) "En 1 día" else "En $days días"
                hours > 0L -> if (mins > 0L) "En ${hours}h ${mins}m" else "En ${hours}h"
                else -> String.format(Locale.US, "En %02d:%02d", mins, secs)
            }
        }
        else -> "Finalizado"
    }
}

private fun eventStatusNow(ev: JSONObject, nowMs: Long): String {
    val startMs = ev.optLong("startMs", 0L)
    val endMs = ev.optLong("endMs", 0L)
    return if (startMs > 0L) GeeSportsClient.computeEventStatus(startMs, endMs, nowMs)
    else ev.optString("status", "upcoming")
}

private fun sortSportsEventsLive(events: List<JSONObject>, nowMs: Long): List<JSONObject> =
    events.sortedWith { a, b ->
        val sa = eventStatusNow(a, nowMs)
        val sb = eventStatusNow(b, nowMs)
        val ra = when (sa) { "live" -> 0; "upcoming" -> 1; else -> 2 }
        val rb = when (sb) { "live" -> 0; "upcoming" -> 1; else -> 2 }
        if (ra != rb) return@sortedWith ra.compareTo(rb)
        val pa = if (ra < 2 && a.optInt("priority", -1) == 1) 1 else 0
        val pb = if (rb < 2 && b.optInt("priority", -1) == 1) 1 else 0
        if (pa != pb) return@sortedWith pb.compareTo(pa)
        val ta = a.optLong("startMs", 0L)
        val tb = b.optLong("startMs", 0L)
        when (ra) {
            0 -> tb.compareTo(ta) // LIVE: most recently started FIRST (matches original GeeSports APK!)
            2 -> tb.compareTo(ta) // ENDED: most recent first
            else -> {
                val safeA = if (ta == 0L) Long.MAX_VALUE else ta
                val safeB = if (tb == 0L) Long.MAX_VALUE else tb
                safeA.compareTo(safeB) // UPCOMING: chronological order by hour (earliest first!)
            }
        }
    }

private data class LiveSportCategory(
    val key: String,
    val label: String,
    val logo: String,
    val count: Int,
    val liveCount: Int,
)

private fun computeLiveCategories(
    events: List<JSONObject>,
    baseCategories: List<JSONObject>,
    filterMode: String,
    nowMs: Long,
): List<LiveSportCategory> {
    val logos = baseCategories.associate { it.optString("key") to it.optString("logo") }
    val counts = LinkedHashMap<String, Int>()
    val liveCounts = LinkedHashMap<String, Int>()
    for (ev in events) {
        val st = eventStatusNow(ev, nowMs)
        val statusOk =
            when (filterMode) {
                "live" -> st == "live"
                "upcoming" -> st == "upcoming"
                "ended" -> st == "ended"
                else -> true
            }
        if (!statusOk) continue
        val cat = ev.optString("category", "Others").ifBlank { "Others" }
        counts[cat] = (counts[cat] ?: 0) + 1
        if (st == "live") liveCounts[cat] = (liveCounts[cat] ?: 0) + 1
    }
    val order = GeeSportsClient.EVENT_CATEGORY_ORDER
    return counts.keys
        .sortedWith(compareBy<String>({ order.indexOf(it).let { i -> if (i < 0) 999 else i } }, { it.lowercase(Locale.ROOT) }))
        .map { key ->
            LiveSportCategory(
                key = key,
                label = GeeSportsClient.spanishCategoryName(key),
                logo = logos[key].orEmpty(),
                count = counts[key] ?: 0,
                liveCount = liveCounts[key] ?: 0,
            )
        }
}

private fun formatUpdatedClock(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
}

/* =========================== ANDROID TV "PARTIDOS" SCREEN =========================== */

@Composable
internal fun TvSportsScreen(c: NativeTvController) {
    var filterMode by rememberSaveable { mutableStateOf("all") } // all | live | upcoming | ended | channels
    var selectedCategory by rememberSaveable { mutableStateOf("all") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val firstChipFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstChipFocus.requestFocus() }
    }

    // Real-time 1-second clock tick (matching original GeeSports APK kd/a.java HH:MM:SS live timer & MM:SS countdown!)
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Real-time server sync: refresh immediately when entering Partidos + silently every 2 minutes!
    LaunchedEffect(c.tab) {
        if (c.tab == "sports") {
            c.ensureSportsCatalog(force = true, silent = c.sportsEvents.isNotEmpty())
            while (c.tab == "sports") {
                delay(120_000L)
                if (c.player == null) {
                    c.ensureSportsCatalog(force = true, silent = true)
                    nowMs = System.currentTimeMillis()
                }
            }
        }
    }

    LaunchedEffect(c.sportsLoadedAt) {
        if (c.sportsLoadedAt > 0L) nowMs = System.currentTimeMillis()
    }

    LaunchedEffect(filterMode, c.sportsChannelGroups.size) {
        if (filterMode == "channels" && c.sportsActiveGroup == null && c.sportsChannelGroups.isNotEmpty()) {
            c.loadSportsChannelGroup(c.sportsChannelGroups.first())
        }
    }

    val liveCount = remember(c.sportsEvents, nowMs) { c.sportsEvents.count { eventStatusNow(it, nowMs) == "live" } }
    val upcomingCount = remember(c.sportsEvents, nowMs) { c.sportsEvents.count { eventStatusNow(it, nowMs) == "upcoming" } }
    val endedCount = remember(c.sportsEvents, nowMs) { c.sportsEvents.count { eventStatusNow(it, nowMs) == "ended" } }
    val liveCategories =
        remember(c.sportsEvents, c.sportsCategories, filterMode, nowMs) {
            computeLiveCategories(c.sportsEvents, c.sportsCategories, filterMode, nowMs)
        }
    LaunchedEffect(liveCategories, selectedCategory) {
        if (selectedCategory != "all" && liveCategories.none { it.key == selectedCategory }) {
            selectedCategory = "all"
        }
    }

    val filteredEvents =
        remember(c.sportsEvents, filterMode, selectedCategory, nowMs) {
            val matched =
                c.sportsEvents.filter { ev ->
                    val statusOk =
                        when (filterMode) {
                            "live" -> eventStatusNow(ev, nowMs) == "live"
                            "upcoming" -> eventStatusNow(ev, nowMs) == "upcoming"
                            "ended" -> eventStatusNow(ev, nowMs) == "ended"
                            else -> true
                        }
                    val catOk = selectedCategory == "all" || ev.optString("category") == selectedCategory
                    statusOk && catOk
                }
            sortSportsEventsLive(matched, nowMs)
        }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 14.dp)
                .testTag("tv-sports-screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row: Title + Live counter + Mode chips + Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(26.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(XuperBrushes.FocusGlow)
                )
                Text(
                    "Partidos",
                    color = XuperColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                )
                if (liveCount > 0) {
                    Row(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(XuperColors.LiveRed.copy(alpha = 0.20f))
                                .border(1.dp, XuperColors.LiveRed.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(XuperColors.LiveRed))
                        Text(
                            "$liveCount EN VIVO",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val updatedTxt = remember(c.sportsLoadedAt) { formatUpdatedClock(c.sportsLoadedAt) }
                if (updatedTxt.isNotEmpty()) {
                    Text(
                        "Actualizado $updatedTxt",
                        color = XuperColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                SportsTvChip(
                    label = if (c.sportsLoading) "Actualizando…" else "Actualizar",
                    selected = false,
                    onClick = { c.ensureSportsCatalog(force = true, silent = false) },
                )
            }
        }

        // Primary filter bar
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "sf-all") {
                SportsTvChip(
                    label = "Todos (${c.sportsEvents.size})",
                    selected = filterMode == "all",
                    modifier = Modifier.focusRequester(firstChipFocus),
                    onClick = { filterMode = "all" },
                )
            }
            item(key = "sf-live") {
                SportsTvChip(
                    label = "En vivo ($liveCount)",
                    selected = filterMode == "live",
                    liveDot = liveCount > 0,
                    onClick = { filterMode = "live" },
                )
            }
            item(key = "sf-upcoming") {
                SportsTvChip(
                    label = "Próximos ($upcomingCount)",
                    selected = filterMode == "upcoming",
                    onClick = { filterMode = "upcoming" },
                )
            }
            if (endedCount > 0) {
                item(key = "sf-ended") {
                    SportsTvChip(
                        label = "Finalizados ($endedCount)",
                        selected = filterMode == "ended",
                        onClick = { filterMode = "ended" },
                    )
                }
            }
            if (c.sportsChannelGroups.isNotEmpty()) {
                item(key = "sf-channels") {
                    SportsTvChip(
                        label = "Canales deportivos (${c.sportsChannelGroups.size})",
                        selected = filterMode == "channels",
                        gold = filterMode == "channels",
                        onClick = { filterMode = "channels" },
                    )
                }
            }
        }

        // Secondary filter row: Sport categories OR Sports channel groups
        if (filterMode != "channels" && liveCategories.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "sc-all") {
                    SportsTvChip(
                        label = "Todos los deportes",
                        selected = selectedCategory == "all",
                        compact = true,
                        onClick = { selectedCategory = "all" },
                    )
                }
                items(liveCategories, key = { it.key }) { cat ->
                    SportsTvChip(
                        label = "${cat.label} (${cat.count})",
                        selected = selectedCategory == cat.key,
                        compact = true,
                        liveDot = cat.liveCount > 0,
                        iconUrl = cat.logo,
                        onClick = { selectedCategory = cat.key },
                    )
                }
            }
        } else if (filterMode == "channels" && c.sportsChannelGroups.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(c.sportsChannelGroups, key = { it.optString("id") }) { grp ->
                    val active = c.sportsActiveGroup?.optString("id") == grp.optString("id")
                    SportsTvChip(
                        label = grp.optString("name"),
                        selected = active,
                        compact = true,
                        iconUrl = grp.optString("logo"),
                        onClick = { c.loadSportsChannelGroup(grp) },
                    )
                }
            }
        }

        // Content stage
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                c.sportsLoading && c.sportsEvents.isEmpty() -> {
                    SportsLoadingState("Cargando agenda deportiva en directo…")
                }
                c.sportsError.isNotEmpty() && c.sportsEvents.isEmpty() -> {
                    SportsErrorState(c.sportsError, tv = true) { c.ensureSportsCatalog(force = true) }
                }
                filterMode == "channels" -> {
                    if (c.sportsChannelsLoading && c.sportsChannels.isEmpty()) {
                        SportsLoadingState("Cargando canales deportivos…")
                    } else if (c.sportsChannels.isEmpty()) {
                        SportsEmptyState("No hay canales disponibles en este grupo deportivo.")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 210.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(c.sportsChannels, key = { it.optString("id") }) { ch ->
                                TvSportsChannelCard(
                                    channel = ch,
                                    resolving = c.sportsResolvingId == ch.optString("id"),
                                    onClick = { c.openSportsChannel(ch) },
                                )
                            }
                        }
                    }
                }
                filteredEvents.isEmpty() -> {
                    val emptyMsg =
                        when (filterMode) {
                            "live" -> "No hay partidos en vivo en este momento para el filtro elegido."
                            "upcoming" -> "No hay partidos próximos programados en esta categoría."
                            else -> "No hay partidos disponibles en esta categoría."
                        }
                    SportsEmptyState(emptyMsg)
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 285.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            filteredEvents,
                            key = { idx, ev -> "${ev.optString("id")}-$idx" },
                        ) { _, ev ->
                            TvSportsEventCard(
                                event = ev,
                                nowMs = nowMs,
                                resolving = c.sportsResolvingId == ev.optString("id"),
                                onClick = { c.openSportsEvent(ev) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SportsTvChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    liveDot: Boolean = false,
    gold: Boolean = false,
    iconUrl: String = "",
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Button(
        onClick = onClick,
        modifier =
            modifier
                .height(if (compact) 34.dp else 38.dp)
                .onFocusChanged { focused = it.isFocused },
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 15.dp, vertical = 4.dp),
        shape = ButtonDefaults.shape(RoundedCornerShape(999.dp)),
        colors =
            ButtonDefaults.colors(
                containerColor =
                    when {
                        gold && selected -> XuperColors.Secondary.copy(alpha = 0.24f)
                        selected -> XuperColors.Accent.copy(alpha = 0.30f)
                        else -> XuperColors.Surface.copy(alpha = 0.85f)
                    },
                contentColor = Color.White,
                focusedContainerColor = if (gold) XuperColors.Secondary else XuperColors.Accent,
                focusedContentColor = if (gold) Color.Black else Color.White,
            ),
        border =
            ButtonDefaults.border(
                border =
                    Border(
                        BorderStroke(
                            1.dp,
                            when {
                                gold && selected -> XuperColors.Secondary
                                selected -> XuperColors.AccentGlow
                                else -> XuperColors.BorderSubtle
                            },
                        ),
                        shape = RoundedCornerShape(999.dp),
                    ),
                focusedBorder =
                    Border(
                        BorderStroke(2.dp, if (gold) XuperColors.AccentCyan else XuperColors.AccentGlow),
                        shape = RoundedCornerShape(999.dp),
                    ),
            ),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
    ) {
        if (liveDot) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (focused) Color.White else XuperColors.LiveRed)
            )
            Spacer(Modifier.width(6.dp))
        }
        if (iconUrl.isNotBlank()) {
            XuperArt(
                url = iconUrl,
                fallbackLabel = label,
                scale = ContentScale.Fit,
                maxWidthPx = 48,
                maxHeightPx = 48,
                logoMode = true,
                modifier = Modifier.size(18.dp).clip(CircleShape),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            label,
            color = if (focused && gold) Color.Black else Color.White,
            fontSize = if (compact) 12.sp else 13.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun TvSportsEventCard(
    event: JSONObject,
    nowMs: Long,
    resolving: Boolean,
    onClick: () -> Unit,
) {
    val status = eventStatusNow(event, nowMs)
    val isLive = status == "live"
    val isEnded = status == "ended"
    val teamA = event.optString("teamAName").trim()
    val teamB = event.optString("teamBName").trim()
    val hasTeams = teamA.isNotEmpty() && teamB.isNotEmpty() && !teamA.equals(teamB, ignoreCase = true)
    val title = event.optString("title").ifBlank { event.optString("eventName", "Partido") }
    val league = event.optString("eventName").ifBlank { event.optString("categoryLabel", "Deportes") }
    val categoryLabel = event.optString("categoryLabel", "Deportes")
    val startMs = event.optLong("startMs", 0L)
    val kickoff = formatSportsKickoff(startMs)
    val localHour = formatSportsHour(startMs)
    val liveTimer = formatSportsLiveTimer(startMs, status, nowMs)
    var focused by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(188.dp)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "$title — $league" },
        shape = CardDefaults.shape(RoundedCornerShape(18.dp)),
        colors =
            CardDefaults.colors(
                containerColor = XuperColors.BgElevated,
                focusedContainerColor = XuperColors.SurfaceBright,
                contentColor = Color.White,
                focusedContentColor = Color.White,
            ),
        border =
            CardDefaults.border(
                border =
                    Border(
                        BorderStroke(
                            1.dp,
                            if (isLive) XuperColors.LiveRed.copy(alpha = 0.50f) else XuperColors.BorderSubtle,
                        ),
                        shape = RoundedCornerShape(18.dp),
                    ),
                focusedBorder =
                    Border(
                        BorderStroke(2.5.dp, XuperColors.AccentGlow),
                        shape = RoundedCornerShape(18.dp),
                    ),
            ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (isLive) Color(0x22EF4444) else Color(0x18164BFF),
                            Color.Transparent,
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top strip: League + Status Pill
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        league.uppercase(Locale.ROOT),
                        color = XuperColors.AccentCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    SportsStatusBadge(isLive = isLive, isEnded = isEnded, kickoff = kickoff)
                }

                // Center matchup with GeeSports-style live elapsed clock / countdown & exact local hour
                if (hasTeams) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SportsTeamBlock(
                            name = teamA,
                            logoUrl = event.optString("teamAFlag"),
                            modifier = Modifier.weight(1f),
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.widthIn(min = 70.dp),
                        ) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isLive) XuperColors.LiveRed.copy(alpha = 0.24f)
                                        else XuperColors.Accent.copy(alpha = 0.22f)
                                    )
                                    .border(
                                        1.dp,
                                        if (isLive) XuperColors.LiveRed.copy(alpha = 0.65f)
                                        else XuperColors.AccentGlow.copy(alpha = 0.45f),
                                        RoundedCornerShape(8.dp),
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (isLive) liveTimer else localHour,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                when {
                                    isLive -> localHour
                                    !isEnded && liveTimer.isNotEmpty() -> liveTimer
                                    else -> formatSportsDateShort(startMs)
                                },
                                color = if (isLive) XuperColors.TextSecondary else XuperColors.AccentGlow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                        SportsTeamBlock(
                            name = teamB,
                            logoUrl = event.optString("teamBFlag"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        XuperArt(
                            url = event.optString("eventLogo").ifBlank { event.optString("teamAFlag") },
                            fallbackLabel = title,
                            scale = ContentScale.Fit,
                            maxWidthPx = 128,
                            maxHeightPx = 128,
                            logoMode = true,
                            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)),
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                title,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (isLive && liveTimer.isNotEmpty()) "$liveTimer · Inicio $localHour"
                                else if (!isEnded && liveTimer.isNotEmpty()) "$kickoff · $liveTimer"
                                else kickoff,
                                color = if (isLive) XuperColors.LiveRed else XuperColors.AccentGlow,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Footer strip
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        categoryLabel,
                        color = XuperColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                    if (resolving) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                color = XuperColors.AccentGlow,
                                strokeWidth = 2.dp,
                            )
                            Text("Abriendo señal…", color = XuperColors.AccentGlow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            XuperIcon("play", if (focused || isLive) XuperColors.AccentGlow else XuperColors.TextSecondary, size = 12.dp)
                            Text(
                                if (isLive) "Ver en vivo" else "Ver señales",
                                color = if (focused || isLive) XuperColors.AccentGlow else XuperColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSportsChannelCard(
    channel: JSONObject,
    resolving: Boolean,
    onClick: () -> Unit,
) {
    val name = channel.optString("name", "Canal deportivo")
    val group = channel.optString("group", "Deportes")
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(148.dp),
        shape = CardDefaults.shape(RoundedCornerShape(16.dp)),
        colors =
            CardDefaults.colors(
                containerColor = XuperColors.BgElevated,
                focusedContainerColor = XuperColors.SurfaceBright,
                contentColor = Color.White,
                focusedContentColor = Color.White,
            ),
        border =
            CardDefaults.border(
                border = Border(BorderStroke(1.dp, XuperColors.BorderSubtle), shape = RoundedCornerShape(16.dp)),
                focusedBorder = Border(BorderStroke(2.5.dp, XuperColors.AccentGlow), shape = RoundedCornerShape(16.dp)),
            ),
        scale = CardDefaults.scale(focusedScale = 1.05f),
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(88.dp)) {
                XuperArt(
                    url = channel.optString("logo"),
                    fallbackLabel = name,
                    scale = ContentScale.Fit,
                    maxWidthPx = 240,
                    maxHeightPx = 140,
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
                if (resolving) {
                    Box(
                        Modifier.fillMaxSize().background(Color(0x99000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = XuperColors.AccentGlow, strokeWidth = 2.5.dp)
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(group, color = XuperColors.TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/* =========================== MOBILE / TABLET "PARTIDOS" SCREEN =========================== */

@Composable
internal fun MobileSportsScreen(c: NativeTvController) {
    var filterMode by rememberSaveable { mutableStateOf("all") }
    var selectedCategory by rememberSaveable { mutableStateOf("all") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Real-time 1-second clock tick (matching original GeeSports APK kd/a.java HH:MM:SS live timer & MM:SS countdown!)
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Real-time server sync: refresh immediately when entering Partidos + silently every 2 minutes!
    LaunchedEffect(c.tab) {
        if (c.tab == "sports") {
            c.ensureSportsCatalog(force = true, silent = c.sportsEvents.isNotEmpty())
            while (c.tab == "sports") {
                delay(120_000L)
                if (c.player == null) {
                    c.ensureSportsCatalog(force = true, silent = true)
                    nowMs = System.currentTimeMillis()
                }
            }
        }
    }

    LaunchedEffect(c.sportsLoadedAt) {
        if (c.sportsLoadedAt > 0L) nowMs = System.currentTimeMillis()
    }

    LaunchedEffect(filterMode, c.sportsChannelGroups.size) {
        if (filterMode == "channels" && c.sportsActiveGroup == null && c.sportsChannelGroups.isNotEmpty()) {
            c.loadSportsChannelGroup(c.sportsChannelGroups.first())
        }
    }

    val liveCount = remember(c.sportsEvents, nowMs) { c.sportsEvents.count { eventStatusNow(it, nowMs) == "live" } }
    val upcomingCount = remember(c.sportsEvents, nowMs) { c.sportsEvents.count { eventStatusNow(it, nowMs) == "upcoming" } }
    val liveCategories =
        remember(c.sportsEvents, c.sportsCategories, filterMode, nowMs) {
            computeLiveCategories(c.sportsEvents, c.sportsCategories, filterMode, nowMs)
        }
    LaunchedEffect(liveCategories, selectedCategory) {
        if (selectedCategory != "all" && liveCategories.none { it.key == selectedCategory }) {
            selectedCategory = "all"
        }
    }

    val filteredEvents =
        remember(c.sportsEvents, filterMode, selectedCategory, nowMs) {
            val matched =
                c.sportsEvents.filter { ev ->
                    val statusOk =
                        when (filterMode) {
                            "live" -> eventStatusNow(ev, nowMs) == "live"
                            "upcoming" -> eventStatusNow(ev, nowMs) == "upcoming"
                            "ended" -> eventStatusNow(ev, nowMs) == "ended"
                            else -> true
                        }
                    val catOk = selectedCategory == "all" || ev.optString("category") == selectedCategory
                    statusOk && catOk
                }
            sortSportsEventsLive(matched, nowMs)
        }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .testTag("mobile-sports-screen"),
    ) {
        // Header + filters
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Partidos", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    if (liveCount > 0) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(XuperColors.LiveRed.copy(alpha = 0.22f))
                                .border(1.dp, XuperColors.LiveRed.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(XuperColors.LiveRed))
                            Text("$liveCount EN VIVO", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                SportsMobileChip(
                    label = if (c.sportsLoading) "…" else "Actualizar",
                    selected = false,
                    onClick = { c.ensureSportsCatalog(force = true) },
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "mf-all") {
                    SportsMobileChip("Todos (${c.sportsEvents.size})", filterMode == "all") { filterMode = "all" }
                }
                item(key = "mf-live") {
                    SportsMobileChip("En vivo ($liveCount)", filterMode == "live", liveDot = liveCount > 0) { filterMode = "live" }
                }
                item(key = "mf-up") {
                    SportsMobileChip("Próximos ($upcomingCount)", filterMode == "upcoming") { filterMode = "upcoming" }
                }
                if (c.sportsChannelGroups.isNotEmpty()) {
                    item(key = "mf-ch") {
                        SportsMobileChip("Canales", filterMode == "channels") { filterMode = "channels" }
                    }
                }
            }

            if (filterMode != "channels" && liveCategories.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "mc-all") {
                        SportsMobileChip("Todos", selectedCategory == "all") { selectedCategory = "all" }
                    }
                    items(liveCategories, key = { it.key }) { cat ->
                        SportsMobileChip(
                            label = "${cat.label} (${cat.count})",
                            selected = selectedCategory == cat.key,
                            liveDot = cat.liveCount > 0,
                            onClick = { selectedCategory = cat.key },
                        )
                    }
                }
            } else if (filterMode == "channels" && c.sportsChannelGroups.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(c.sportsChannelGroups, key = { it.optString("id") }) { grp ->
                        SportsMobileChip(
                            label = grp.optString("name"),
                            selected = c.sportsActiveGroup?.optString("id") == grp.optString("id"),
                            onClick = { c.loadSportsChannelGroup(grp) },
                        )
                    }
                }
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                c.sportsLoading && c.sportsEvents.isEmpty() -> {
                    SportsLoadingState("Cargando agenda deportiva…")
                }
                c.sportsError.isNotEmpty() && c.sportsEvents.isEmpty() -> {
                    SportsErrorState(c.sportsError, tv = false) { c.ensureSportsCatalog(force = true) }
                }
                filterMode == "channels" -> {
                    if (c.sportsChannelsLoading && c.sportsChannels.isEmpty()) {
                        SportsLoadingState("Cargando canales deportivos…")
                    } else if (c.sportsChannels.isEmpty()) {
                        SportsEmptyState("No hay canales disponibles en este grupo.")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(c.sportsChannels, key = { it.optString("id") }) { ch ->
                                MobileSportsChannelCard(
                                    channel = ch,
                                    resolving = c.sportsResolvingId == ch.optString("id"),
                                    onClick = { c.openSportsChannel(ch) },
                                )
                            }
                        }
                    }
                }
                filteredEvents.isEmpty() -> {
                    SportsEmptyState("No hay partidos disponibles para este filtro.")
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 310.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            filteredEvents,
                            key = { idx, ev -> "${ev.optString("id")}-$idx" },
                        ) { _, ev ->
                            MobileSportsEventCard(
                                event = ev,
                                nowMs = nowMs,
                                resolving = c.sportsResolvingId == ev.optString("id"),
                                onClick = { c.openSportsEvent(ev) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SportsMobileChip(
    label: String,
    selected: Boolean,
    liveDot: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) XuperColors.Accent.copy(alpha = 0.28f) else XuperColors.Surface,
        border = BorderStroke(1.dp, if (selected) XuperColors.AccentGlow else XuperColors.BorderSubtle),
    ) {
        Row(
            Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (liveDot) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(XuperColors.LiveRed))
            }
            Text(
                label,
                color = if (selected) Color.White else XuperColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MobileSportsEventCard(
    event: JSONObject,
    nowMs: Long,
    resolving: Boolean,
    onClick: () -> Unit,
) {
    val status = eventStatusNow(event, nowMs)
    val isLive = status == "live"
    val isEnded = status == "ended"
    val teamA = event.optString("teamAName").trim()
    val teamB = event.optString("teamBName").trim()
    val hasTeams = teamA.isNotEmpty() && teamB.isNotEmpty() && !teamA.equals(teamB, ignoreCase = true)
    val title = event.optString("title").ifBlank { event.optString("eventName", "Partido") }
    val league = event.optString("eventName").ifBlank { event.optString("categoryLabel", "Deportes") }
    val startMs = event.optLong("startMs", 0L)
    val kickoff = formatSportsKickoff(startMs)
    val localHour = formatSportsHour(startMs)
    val liveTimer = formatSportsLiveTimer(startMs, status, nowMs)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = XuperColors.BgElevated,
        border =
            BorderStroke(
                1.dp,
                if (isLive) XuperColors.LiveRed.copy(alpha = 0.55f) else XuperColors.BorderSubtle,
            ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (isLive) Color(0x1EEF4444) else Color(0x16164BFF),
                            Color.Transparent,
                        )
                    )
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    league.uppercase(Locale.ROOT),
                    color = XuperColors.AccentCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                SportsStatusBadge(isLive = isLive, isEnded = isEnded, kickoff = kickoff)
            }

            if (hasTeams) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SportsTeamBlock(teamA, event.optString("teamAFlag"), Modifier.weight(1f))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isLive) XuperColors.LiveRed.copy(alpha = 0.24f)
                                    else XuperColors.Accent.copy(alpha = 0.22f)
                                )
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                if (isLive) liveTimer else localHour,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                            )
                        }
                        Text(
                            if (isLive) localHour else if (!isEnded && liveTimer.isNotEmpty()) liveTimer else formatSportsDateShort(startMs),
                            color = if (isLive) XuperColors.TextSecondary else XuperColors.AccentGlow,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    SportsTeamBlock(teamB, event.optString("teamBFlag"), Modifier.weight(1f))
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    XuperArt(
                        url = event.optString("eventLogo").ifBlank { event.optString("teamAFlag") },
                        fallbackLabel = title,
                        scale = ContentScale.Fit,
                        maxWidthPx = 120,
                        maxHeightPx = 120,
                        logoMode = true,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            title,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (isLive && liveTimer.isNotEmpty()) "$liveTimer · $localHour"
                            else if (!isEnded && liveTimer.isNotEmpty()) "$kickoff · $liveTimer"
                            else kickoff,
                            color = if (isLive) XuperColors.LiveRed else XuperColors.AccentGlow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(event.optString("categoryLabel", "Deportes"), color = XuperColors.TextMuted, fontSize = 11.sp)
                if (resolving) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularProgressIndicator(Modifier.size(13.dp), color = XuperColors.AccentGlow, strokeWidth = 2.dp)
                        Text("Abriendo…", color = XuperColors.AccentGlow, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Text(
                        if (isLive) "Ver ahora" else "Ver señales",
                        color = XuperColors.AccentGlow,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileSportsChannelCard(
    channel: JSONObject,
    resolving: Boolean,
    onClick: () -> Unit,
) {
    val name = channel.optString("name", "Canal deportivo")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = XuperColors.BgElevated,
        border = BorderStroke(1.dp, XuperColors.BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(84.dp)) {
                XuperArt(
                    url = channel.optString("logo"),
                    fallbackLabel = name,
                    scale = ContentScale.Fit,
                    maxWidthPx = 220,
                    maxHeightPx = 140,
                    logoMode = true,
                    modifier = Modifier.fillMaxSize(),
                )
                if (resolving) {
                    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = XuperColors.AccentGlow, strokeWidth = 2.dp)
                    }
                }
            }
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(channel.optString("group", "Deportes"), color = XuperColors.TextSecondary, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

/* =========================== SHARED MICRO-COMPONENTS =========================== */

@Composable
private fun SportsTeamBlock(name: String, logoUrl: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        XuperArt(
            url = logoUrl,
            fallbackLabel = name,
            scale = ContentScale.Fit,
            maxWidthPx = 96,
            maxHeightPx = 96,
            logoMode = true,
            modifier =
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
        )
        Text(
            name,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp,
        )
    }
}

@Composable
private fun SportsStatusBadge(isLive: Boolean, isEnded: Boolean, kickoff: String) {
    when {
        isLive -> {
            Row(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(XuperColors.LiveRed)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
                Text("EN VIVO", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
            }
        }
        isEnded -> {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text("FINALIZADO", color = XuperColors.TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        else -> {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(XuperColors.Accent.copy(alpha = 0.22f))
                    .border(1.dp, XuperColors.AccentGlow.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(kickoff, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SportsLoadingState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(color = XuperColors.AccentGlow, strokeWidth = 3.dp)
            Text(message, color = XuperColors.TextSecondary, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SportsEmptyState(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XuperIcon("sports", XuperColors.TextMuted, size = 38.dp)
            Text(message, color = XuperColors.TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SportsErrorState(message: String, tv: Boolean, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                Modifier
                    .widthIn(max = 460.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(XuperColors.BgElevated)
                    .border(1.dp, XuperColors.BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(24.dp),
        ) {
            Text(message, color = XuperColors.TextPrimary, fontSize = 14.sp, textAlign = TextAlign.Center)
            if (tv) {
                SportsTvChip("Reintentar", selected = true, onClick = onRetry)
            } else {
                SportsMobileChip("Reintentar", selected = true, onClick = onRetry)
            }
        }
    }
}
