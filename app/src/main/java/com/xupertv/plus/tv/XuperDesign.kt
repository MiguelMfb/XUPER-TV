package com.xupertv.plus.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import coil.size.Scale
import java.util.Locale

/**
 * Official XUPER TV Design Tokens (80% OLED Black, 15% Electric Blue/Cyan, 5% Amber/Luminous Gold).
 * Centralized visual identity for TV, tablet & mobile.
 */
internal object XuperColors {
    val BgDeep = Color(0xFF000000)         // Negro absoluto (OLED)
    val BgElevated = Color(0xFF0B0D16)     // Negro azulado (tarjetas y paneles)
    val Surface = Color(0xFF111524)        // Superficie elevada
    val SurfaceBright = Color(0xFF1A223B)  // Superficie enfocada / Liquid Glass
    val LogoPlate = Color(0xFF0B0D16)
    val SelectedTint = Color(0xFF102054)   // Azul eléctrico profundo para estados seleccionados
    val GlassSurface = Color(0xBF0B0D16)   // Liquid Glass translúcido
    val Accent = Color(0xFF164BFF)         // Azul eléctrico (color primario)
    val AccentGlow = Color(0xFF00BFFF)     // Cian neón (selección y navegación)
    val Secondary = Color(0xFFFFAA00)      // Ámbar dorado (destacados y premium)
    val AccentCyan = Color(0xFFFFD36A)     // Dorado luminoso (calificaciones y detalles premium)
    val LiveRed = Color(0xFFEF4444)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFFFAA00)
    val Danger = Color(0xFFFF3B5C)
    val TextPrimary = Color(0xFFF5F8FF)    // Blanco frío
    val TextSecondary = Color(0xFF9299AB)  // Gris metálico
    val TextMuted = Color(0xFF6B7387)
    val BorderSubtle = Color(0x2E9299AB)
    val BorderStrong = Color(0x8800BFFF)
}

internal object XuperBrushes {
    val RootBackdrop =
        Brush.verticalGradient(listOf(Color(0xFF060914), Color(0xFF020308), XuperColors.BgDeep))
    val BrandBadge =
        Brush.linearGradient(
            listOf(
                Color(0xFF164BFF),
                Color(0xFF00BFFF),
                Color(0xFFF5F8FF),
                Color(0xFFFFAA00),
            )
        )
    val FocusGlow =
        Brush.linearGradient(listOf(Color(0xFF164BFF), Color(0xFF00BFFF)))
    val GoldGlow =
        Brush.linearGradient(listOf(Color(0xFFFFAA00), Color(0xFFFFD36A)))
    val CardPlaceholder =
        Brush.linearGradient(listOf(Color(0xFF141A2E), Color(0xFF0B0D16)))
    val HeroHorizontal =
        Brush.horizontalGradient(
            listOf(
                Color(0xFA000000),
                Color(0xD9000000),
                Color(0x78000000),
                Color(0x18000000),
                Color.Transparent,
            )
        )
    val HeroVertical =
        Brush.verticalGradient(
            listOf(Color(0x55000000), Color.Transparent, Color(0xAA000000), XuperColors.BgDeep)
        )
    val PosterScrim =
        Brush.verticalGradient(
            listOf(Color.Transparent, Color.Transparent, Color(0x99000000), Color(0xEE000000))
        )
    val HudTop =
        Brush.verticalGradient(listOf(Color(0xE6000000), Color(0x70000000), Color.Transparent))
    val HudBottom =
        Brush.verticalGradient(listOf(Color.Transparent, Color(0xA6000000), Color(0xF5000000)))
    val NavBar =
        Brush.verticalGradient(listOf(Color(0xCC000000), Color(0x66000000), Color.Transparent))
    val DialogSurface =
        Brush.verticalGradient(listOf(Color(0xFF111526), Color(0xFF090B12)))
}

internal fun xuperFlag(code: String): String {
    val c = code.trim().uppercase(Locale.ROOT)
    if (c == "INT" || c == "GLOBAL") return "INT"
    if (c.length == 2 && c[0] in 'A'..'Z' && c[1] in 'A'..'Z') return c
    return "TV"
}

internal fun xuperRecordingState(state: String): String =
    when (state.lowercase(Locale.ROOT)) {
        "recording" -> "Grabando"
        "available", "completed" -> "Disponible"
        "scheduled", "queued" -> "Programada"
        "error", "failed" -> "Con error"
        "canceled" -> "Cancelada"
        else -> state.ifBlank { "Pendiente" }
    }

internal fun xuperModalTitle(modal: String): String =
    when (modal) {
        "channels" -> "Cambiar canal"
        "download" -> "Descargar vídeo"
        "download-probe" -> "Analizando vídeo"
        "record" -> "Grabar ahora"
        "record-delete" -> "Eliminar grabación"
        "schedule" -> "Programar grabación"
        "subtitle" -> "Subtítulos"
        "audio" -> "Pista de audio"
        "unlock" -> "Contenido protegido"
        "network" -> "Diagnóstico de red"
        "search" -> "Buscar en el catálogo"
        "parental-enabled" -> "Control parental"
        "profile-select" -> "Desbloquear perfil"
        "profile-create" -> "Nuevo perfil"
        "profile-edit" -> "Editar perfil"
        "profile-pin" -> "PIN del perfil"
        "parental-pin" -> "PIN parental"
        "parental-categories" -> "Categorías bloqueadas"
        "parental-channels" -> "Canales bloqueados"
        "league-map" -> "Asociar canales"
        "player-guide" -> "Programación del canal"
        "episodes" -> "Episodios"
        "buffer" -> "Búfer de reproducción"
        "servers" -> "Servidor XUPER TV"
        "devices" -> "Sesiones"
        "person" -> "Ficha de reparto"
        "sports-signals" -> "Seleccionar señal del partido"
        "licenses" -> "Licencias y créditos"
        else -> modal.replace('-', ' ').replaceFirstChar { it.uppercase() }
    }

internal fun xuperClock(seconds: Double): String {
    val safe = if (seconds.isFinite() && seconds > 0.0) seconds.toInt() else 0
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%02d:%02d", m, s)
}

/** Official XUPER TV brand mark rendered natively in Compose. */
@Composable
internal fun XuperBrandMark(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Row(
        modifier =
            modifier
                .semantics(mergeDescendants = true) { contentDescription = "XUPER TV" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp),
    ) {
        Text(
            text = "XUPER",
            color = XuperColors.TextPrimary,
            fontSize = if (compact) 18.sp else 28.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = if (compact) 1.sp else 2.sp,
            maxLines = 1,
        )
        Box(
            modifier =
                Modifier
                    .clip(RoundedCornerShape(if (compact) 6.dp else 8.dp))
                    .background(XuperColors.Accent)
                    .border(1.dp, XuperColors.AccentGlow, RoundedCornerShape(if (compact) 6.dp else 8.dp))
                    .padding(horizontal = if (compact) 6.dp else 9.dp, vertical = if (compact) 1.dp else 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "TV",
                color = Color.White,
                fontSize = if (compact) 12.sp else 17.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp,
                maxLines = 1,
            )
        }
    }
}

/** Bounded, remembered Coil image loader with placeholder fallback and channel logo plate. */
@Composable
internal fun XuperArt(
    url: String,
    modifier: Modifier = Modifier,
    fallbackLabel: String = "",
    scale: ContentScale = ContentScale.Crop,
    maxWidthPx: Int = 420,
    maxHeightPx: Int = 600,
    logoMode: Boolean = false,
) {
    val context = LocalContext.current
    val cleanUrl = url.trim()
    val request =
        remember(cleanUrl, maxWidthPx, maxHeightPx) {
            if (cleanUrl.isEmpty()) null
            else
                ImageRequest.Builder(context)
                    .data(cleanUrl)
                    .size(maxWidthPx, maxHeightPx)
                    .scale(if (scale == ContentScale.Fit) Scale.FIT else Scale.FILL)
                    .crossfade(160)
                    .allowHardware(true)
                    .build()
        }
    var failed by remember(cleanUrl) { mutableStateOf(false) }

    Box(
        modifier =
            modifier.background(
                if (logoMode) XuperColors.LogoPlate else XuperColors.Surface
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (request == null || failed) {
            Box(
                Modifier.fillMaxSize().background(XuperBrushes.CardPlaceholder),
                contentAlignment = Alignment.Center,
            ) {
                val initials =
                    remember(fallbackLabel) {
                        fallbackLabel
                            .trim()
                            .split(Regex("\\s+"))
                            .filter { it.isNotBlank() }
                            .take(2)
                            .joinToString("") { it.first().uppercaseChar().toString() }
                            .ifBlank { "TV" }
                    }
                Text(
                    initials,
                    color = XuperColors.TextMuted,
                    fontSize = if (logoMode) 16.sp else 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                )
            }
        } else {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = scale,
                modifier =
                    if (logoMode) Modifier.fillMaxSize().padding(8.dp) else Modifier.fillMaxSize(),
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) failed = true
                },
            )
        }
    }
}

private val avatarPalette =
    listOf(
        Color(0xFF6366F1),
        Color(0xFF0EA5E9),
        Color(0xFFEC4899),
        Color(0xFF10B981),
        Color(0xFFF59E0B),
        Color(0xFF8B5CF6),
        Color(0xFF14B8A6),
        Color(0xFFF43F5E),
        Color(0xFF3B82F6),
        Color(0xFF84CC16),
    )

@Composable
internal fun XuperAvatar(
    avatar: Int,
    name: String,
    size: Dp = 64.dp,
    modifier: Modifier = Modifier,
) {
    val index = avatar.coerceIn(0, 9)
    val context = LocalContext.current
    val request =
        remember(index) {
            ImageRequest.Builder(context)
                .data("file:///android_asset/ui/assets/avatars/$index.svg")
                .size(160, 160)
                .build()
        }
    var failed by remember(index) { mutableStateOf(false) }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarPalette[index].copy(alpha = 0.28f))
            .border(1.5.dp, avatarPalette[index].copy(alpha = 0.7f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text(
                name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P",
                color = XuperColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.4f).sp,
            )
        } else {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onState = { if (it is AsyncImagePainter.State.Error) failed = true },
            )
        }
    }
}

@Composable
internal fun XuperAvatarPicker(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items((0..9).toList(), key = { it }) { idx ->
            var focused by remember { mutableStateOf(false) }
            val active = idx == selected
            Box(
                Modifier
                    .clip(CircleShape)
                    .onFocusChanged { focused = it.isFocused }
                    .border(
                        width = if (focused || active) 2.5.dp else 1.dp,
                        color =
                            when {
                                focused -> XuperColors.AccentGlow
                                active -> XuperColors.Accent
                                else -> XuperColors.BorderSubtle
                            },
                        shape = CircleShape,
                    )
                    .clickable { onSelect(idx) }
                    .padding(3.dp)
            ) {
                XuperAvatar(idx, "${idx + 1}", size = 44.dp)
            }
        }
    }
}

/** Distinct, clean vector iconography for all navigation tabs, hubs, and player controls. */
@Composable
internal fun XuperIcon(
    kind: String,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier.size(size)) {
        val stroke = Stroke(width = size.toPx() * 0.095f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = this.size.width
        val h = this.size.height
        when (kind) {
            "home" -> {
                val roof = Path().apply {
                    moveTo(w * 0.14f, h * 0.48f)
                    lineTo(w * 0.50f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.48f)
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(w * 0.24f, h * 0.44f)
                    lineTo(w * 0.24f, h * 0.84f)
                    lineTo(w * 0.76f, h * 0.84f)
                    lineTo(w * 0.76f, h * 0.44f)
                }
                drawPath(body, tint, style = stroke)
            }
            "live" -> {
                drawCircle(tint, radius = w * 0.12f, center = Offset(w * 0.5f, h * 0.5f))
                drawArc(tint, -42f, 84f, false, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f), style = stroke)
                drawArc(tint, 138f, 84f, false, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f), style = stroke)
                drawArc(tint, -45f, 90f, false, Offset(w * 0.08f, h * 0.08f), Size(w * 0.84f, h * 0.84f), style = stroke)
                drawArc(tint, 135f, 90f, false, Offset(w * 0.08f, h * 0.08f), Size(w * 0.84f, h * 0.84f), style = stroke)
            }
            "movie" -> {
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.58f), CornerRadius(w * 0.12f), style = stroke)
                drawLine(tint, Offset(w * 0.14f, h * 0.38f), Offset(w * 0.86f, h * 0.38f), stroke.width)
                drawLine(tint, Offset(w * 0.34f, h * 0.22f), Offset(w * 0.42f, h * 0.38f), stroke.width)
                drawLine(tint, Offset(w * 0.58f, h * 0.22f), Offset(w * 0.66f, h * 0.38f), stroke.width)
            }
            "series" -> {
                drawRoundRect(tint, Offset(w * 0.12f, h * 0.30f), Size(w * 0.66f, h * 0.52f), CornerRadius(w * 0.10f), style = stroke)
                val back = Path().apply {
                    moveTo(w * 0.26f, h * 0.20f)
                    lineTo(w * 0.84f, h * 0.20f)
                    lineTo(w * 0.84f, h * 0.66f)
                }
                drawPath(back, tint, style = stroke)
            }
            "search" -> {
                drawCircle(tint, radius = w * 0.28f, center = Offset(w * 0.44f, h * 0.44f), style = stroke)
                drawLine(tint, Offset(w * 0.64f, h * 0.64f), Offset(w * 0.86f, h * 0.86f), stroke.width, StrokeCap.Round)
            }
            "favorites" -> {
                val bookmark = Path().apply {
                    moveTo(w * 0.24f, h * 0.16f)
                    lineTo(w * 0.76f, h * 0.16f)
                    lineTo(w * 0.76f, h * 0.86f)
                    lineTo(w * 0.50f, h * 0.68f)
                    lineTo(w * 0.24f, h * 0.86f)
                    close()
                }
                drawPath(bookmark, tint, style = stroke)
            }
            "history" -> {
                drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.52f, h * 0.52f), style = stroke)
                drawLine(tint, Offset(w * 0.52f, h * 0.32f), Offset(w * 0.52f, h * 0.54f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.52f, h * 0.54f), Offset(w * 0.68f, h * 0.62f), stroke.width, StrokeCap.Round)
            }
            "random" -> {
                // Crossing shuffle arrows (never an X!)
                val path1 = Path().apply {
                    moveTo(w * 0.14f, h * 0.32f)
                    lineTo(w * 0.34f, h * 0.32f)
                    lineTo(w * 0.62f, h * 0.68f)
                    lineTo(w * 0.84f, h * 0.68f)
                }
                val path2 = Path().apply {
                    moveTo(w * 0.14f, h * 0.68f)
                    lineTo(w * 0.34f, h * 0.68f)
                    lineTo(w * 0.62f, h * 0.32f)
                    lineTo(w * 0.84f, h * 0.32f)
                }
                drawPath(path1, tint, style = stroke)
                drawPath(path2, tint, style = stroke)
                drawLine(tint, Offset(w * 0.74f, h * 0.22f), Offset(w * 0.86f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.42f), Offset(w * 0.86f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.58f), Offset(w * 0.86f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.78f), Offset(w * 0.86f, h * 0.68f), stroke.width, StrokeCap.Round)
            }
            "recordings" -> {
                drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                drawCircle(tint, radius = w * 0.16f, center = Offset(w * 0.5f, h * 0.5f))
            }
            "downloads" -> {
                drawLine(tint, Offset(w * 0.5f, h * 0.16f), Offset(w * 0.5f, h * 0.66f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.30f, h * 0.48f), Offset(w * 0.5f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.70f, h * 0.48f), Offset(w * 0.5f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.20f, h * 0.84f), Offset(w * 0.80f, h * 0.84f), stroke.width, StrokeCap.Round)
            }
            "settings" -> {
                // Horizontal sliders icon (clean, unmistakably Settings)
                for (y in listOf(0.28f, 0.52f, 0.76f)) {
                    drawLine(tint, Offset(w * 0.14f, h * y), Offset(w * 0.86f, h * y), stroke.width, StrokeCap.Round)
                }
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.36f, h * 0.28f))
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.66f, h * 0.52f))
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.42f, h * 0.76f))
            }
            "profiles" -> {
                drawCircle(tint, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.34f), style = stroke)
                drawArc(tint, 195f, 150f, false, Offset(w * 0.18f, h * 0.56f), Size(w * 0.64f, h * 0.46f), style = stroke)
            }
            "football", "sports" -> {
                drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                val pent = Path().apply {
                    moveTo(w * 0.50f, h * 0.34f)
                    lineTo(w * 0.64f, h * 0.45f)
                    lineTo(w * 0.59f, h * 0.62f)
                    lineTo(w * 0.41f, h * 0.62f)
                    lineTo(w * 0.36f, h * 0.45f)
                    close()
                }
                drawPath(pent, tint, style = stroke)
            }
            "guide" -> {
                drawRoundRect(tint, Offset(w * 0.14f, h * 0.20f), Size(w * 0.72f, h * 0.62f), CornerRadius(w * 0.10f), style = stroke)
                drawLine(tint, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), stroke.width)
                drawLine(tint, Offset(w * 0.40f, h * 0.42f), Offset(w * 0.40f, h * 0.82f), stroke.width)
            }
            "rotate" -> {
                drawRoundRect(tint, Offset(w * 0.18f, h * 0.26f), Size(w * 0.64f, h * 0.48f), CornerRadius(w * 0.10f), style = stroke)
                drawLine(tint, Offset(w * 0.70f, h * 0.12f), Offset(w * 0.84f, h * 0.22f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.78f), Offset(w * 0.30f, h * 0.88f), stroke.width, StrokeCap.Round)
            }
            "play" -> {
                val tri = Path().apply {
                    moveTo(w * 0.28f, h * 0.18f)
                    lineTo(w * 0.84f, h * 0.50f)
                    lineTo(w * 0.28f, h * 0.82f)
                    close()
                }
                drawPath(tri, tint)
            }
            "pause" -> {
                drawRoundRect(tint, Offset(w * 0.24f, h * 0.20f), Size(w * 0.18f, h * 0.60f), CornerRadius(w * 0.05f))
                drawRoundRect(tint, Offset(w * 0.58f, h * 0.20f), Size(w * 0.18f, h * 0.60f), CornerRadius(w * 0.05f))
            }
            "back" -> {
                val chevron = Path().apply {
                    moveTo(w * 0.54f, h * 0.22f)
                    lineTo(w * 0.24f, h * 0.50f)
                    lineTo(w * 0.54f, h * 0.78f)
                }
                drawPath(chevron, tint, style = stroke)
                drawLine(tint, Offset(w * 0.28f, h * 0.50f), Offset(w * 0.82f, h * 0.50f), stroke.width, StrokeCap.Round)
            }
            "rewind" -> {
                val leftTri = Path().apply {
                    moveTo(w * 0.48f, h * 0.24f)
                    lineTo(w * 0.14f, h * 0.50f)
                    lineTo(w * 0.48f, h * 0.76f)
                    close()
                }
                val rightTri = Path().apply {
                    moveTo(w * 0.86f, h * 0.24f)
                    lineTo(w * 0.52f, h * 0.50f)
                    lineTo(w * 0.86f, h * 0.76f)
                    close()
                }
                drawPath(leftTri, tint)
                drawPath(rightTri, tint)
            }
            "forward" -> {
                val leftTri = Path().apply {
                    moveTo(w * 0.14f, h * 0.24f)
                    lineTo(w * 0.48f, h * 0.50f)
                    lineTo(w * 0.14f, h * 0.76f)
                    close()
                }
                val rightTri = Path().apply {
                    moveTo(w * 0.52f, h * 0.24f)
                    lineTo(w * 0.86f, h * 0.50f)
                    lineTo(w * 0.52f, h * 0.76f)
                    close()
                }
                drawPath(leftTri, tint)
                drawPath(rightTri, tint)
            }
            "next" -> {
                // Native Skip-Next Episode icon (filled play triangle + vertical bar)
                val tri = Path().apply {
                    moveTo(w * 0.20f, h * 0.22f)
                    lineTo(w * 0.64f, h * 0.50f)
                    lineTo(w * 0.20f, h * 0.78f)
                    close()
                }
                drawPath(tri, tint)
                drawRoundRect(tint, Offset(w * 0.70f, h * 0.22f), Size(w * 0.12f, h * 0.56f), CornerRadius(w * 0.04f))
            }
            "episodes" -> {
                drawLine(tint, Offset(w * 0.34f, h * 0.28f), Offset(w * 0.84f, h * 0.28f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.50f), Offset(w * 0.84f, h * 0.50f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.84f, h * 0.72f), stroke.width, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.18f, h * 0.28f))
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.18f, h * 0.50f))
                drawCircle(tint, radius = w * 0.055f, center = Offset(w * 0.18f, h * 0.72f))
            }
            "audio" -> {
                val speaker = Path().apply {
                    moveTo(w * 0.16f, h * 0.38f)
                    lineTo(w * 0.34f, h * 0.38f)
                    lineTo(w * 0.54f, h * 0.20f)
                    lineTo(w * 0.54f, h * 0.80f)
                    lineTo(w * 0.34f, h * 0.62f)
                    lineTo(w * 0.16f, h * 0.62f)
                    close()
                }
                drawPath(speaker, tint)
                drawArc(tint, -45f, 90f, false, Offset(w * 0.44f, h * 0.30f), Size(w * 0.28f, h * 0.40f), style = stroke)
                drawArc(tint, -45f, 90f, false, Offset(w * 0.46f, h * 0.18f), Size(w * 0.42f, h * 0.64f), style = stroke)
            }
            "subtitle" -> {
                drawRoundRect(tint, Offset(w * 0.12f, h * 0.22f), Size(w * 0.76f, h * 0.56f), CornerRadius(w * 0.12f), style = stroke)
                drawLine(tint, Offset(w * 0.24f, h * 0.46f), Offset(w * 0.54f, h * 0.46f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.64f, h * 0.46f), Offset(w * 0.76f, h * 0.46f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.24f, h * 0.62f), Offset(w * 0.42f, h * 0.62f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.52f, h * 0.62f), Offset(w * 0.76f, h * 0.62f), stroke.width, StrokeCap.Round)
            }
            "multi" -> {
                drawRoundRect(tint, Offset(w * 0.10f, h * 0.22f), Size(w * 0.36f, h * 0.56f), CornerRadius(w * 0.08f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.54f, h * 0.22f), Size(w * 0.36f, h * 0.56f), CornerRadius(w * 0.08f), style = stroke)
            }
            "favorite_filled" -> {
                val bookmark = Path().apply {
                    moveTo(w * 0.24f, h * 0.16f)
                    lineTo(w * 0.76f, h * 0.16f)
                    lineTo(w * 0.76f, h * 0.86f)
                    lineTo(w * 0.50f, h * 0.68f)
                    lineTo(w * 0.24f, h * 0.86f)
                    close()
                }
                drawPath(bookmark, tint)
            }
            "golive" -> {
                drawCircle(tint, radius = w * 0.32f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawCircle(tint, radius = w * 0.14f, center = Offset(w * 0.50f, h * 0.50f))
            }
            "signal" -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.76f), Offset(w * 0.22f, h * 0.58f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.42f, h * 0.76f), Offset(w * 0.42f, h * 0.44f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.76f), Offset(w * 0.62f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.82f, h * 0.76f), Offset(w * 0.82f, h * 0.20f), stroke.width, StrokeCap.Round)
            }
            "info" -> {
                drawCircle(tint, radius = w * 0.36f, center = Offset(w * 0.50f, h * 0.50f), style = stroke)
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.50f, h * 0.34f))
                drawLine(tint, Offset(w * 0.50f, h * 0.46f), Offset(w * 0.50f, h * 0.68f), stroke.width, StrokeCap.Round)
            }
            "close" -> {
                drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), stroke.width, StrokeCap.Round)
            }
            "shuffle_auto" -> {
                // Continuous auto-random loop icon (circular arrows + center spark dot)
                drawArc(tint, -145f, 130f, false, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), style = stroke)
                drawLine(tint, Offset(w * 0.72f, h * 0.16f), Offset(w * 0.84f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.68f, h * 0.34f), Offset(w * 0.84f, h * 0.32f), stroke.width, StrokeCap.Round)
                drawArc(tint, 35f, 130f, false, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), style = stroke)
                drawLine(tint, Offset(w * 0.28f, h * 0.84f), Offset(w * 0.16f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.32f, h * 0.66f), Offset(w * 0.16f, h * 0.68f), stroke.width, StrokeCap.Round)
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.50f, h * 0.50f))
            }
            else -> {
                // 2x2 grid for "more"
                val box = w * 0.28f
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.16f), Size(box, box), CornerRadius(w * 0.06f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.56f, h * 0.16f), Size(box, box), CornerRadius(w * 0.06f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.16f, h * 0.56f), Size(box, box), CornerRadius(w * 0.06f), style = stroke)
                drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), Size(box, box), CornerRadius(w * 0.06f), style = stroke)
            }
        }
    }
}
