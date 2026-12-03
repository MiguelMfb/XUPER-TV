package com.xupertv.plus.tv

import android.view.KeyEvent
import android.widget.FrameLayout
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import java.util.*
import kotlinx.coroutines.*
import org.json.*

internal fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

internal fun json(vararg entries: Pair<String, Any?>) =
    JSONObject().apply { entries.forEach { put(it.first, it.second ?: JSONObject.NULL) } }

internal fun normalized(text: String): String = NativeCore.normalize(text)


internal fun mergeMetadata(base: JSONObject, match: JSONObject): JSONObject =
    JSONObject(base.toString()).apply {
        match.keys().forEach { key ->
            val value = match.opt(key)
            if (
                value != null &&
                    value != JSONObject.NULL &&
                    (value !is String || value.isNotBlank())
            )
                put(key, value)
        }
    }

@androidx.compose.runtime.Immutable
internal data class TvItem(
    val kind: String,
    val id: String,
    val name: String,
    val poster: String = "",
    val category: String = "",
    val extension: String = "mp4",
    val seriesId: String = "",
    val episode: Boolean = false,
    val season: Int = 0,
    val number: Int = 0,
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val updated: Long = 0,
    val completed: Boolean = false,
    val year: Int = 0,
    val rating: Double = 0.0,
    val genres: String = "",
    val canonicalKey: String = "",
    val countryCode: String = "",
    val primaryCategory: String = "",
    val originalName: String = "",
    val quality: String = "",
    val sourceType:String="",
    val sourceId:String="",
    val contentId:String="",
    val type:String="",
) {
    val searchName: String by lazy(LazyThreadSafetyMode.PUBLICATION) { normalized(name) }
    val key
        get() = "$kind:$id"

    fun data() =
        json(
            "kind" to kind,
            "id" to id,
            "name" to name,
            "poster" to poster,
            "category" to category,
            "extension" to extension,
            "seriesId" to seriesId,
            "episode" to episode,
            "season" to season,
            "episodeNumber" to number,
            "position" to position,
            "duration" to duration,
            "updated" to updated,
            "completed" to completed,
            "year" to year,
            "rating" to rating,
            "genres" to genres,
            "canonicalKey" to canonicalKey,
            "countryCode" to countryCode,
            "primaryCategory" to primaryCategory,
            "originalName" to originalName,
            "quality" to quality,
            "sourceType" to sourceType, "sourceId" to sourceId, "contentId" to contentId, "type" to type,
        )

    companion object {
        fun saved(o: JSONObject) =
            TvItem(
                o.optString("kind"),
                o.optString("id"),
                o.optString("name"),
                o.optString("poster"),
                o.optString("category"),
                o.optString("extension", "mp4"),
                o.optString("seriesId"),
                o.optBoolean("episode"),
                o.optInt("season"),
                o.optInt("episodeNumber"),
                o.optDouble("position", 0.0),
                o.optDouble("duration", 0.0),
                o.optLong("updated"),
                o.optBoolean("completed"),
                o.optInt("year"),
                o.optDouble("rating", 0.0),
                o.optString("genres"),
                o.optString("canonicalKey"),
                o.optString("countryCode"),
                o.optString("primaryCategory"),
                o.optString("originalName"),
                o.optString("quality"),
                o.optString("sourceType"),o.optString("sourceId"),o.optString("contentId"),o.optString("type"),
            )
    }
}

internal class NativeTvController
@JvmOverloads
constructor(val host: MainActivity, private val bridge: ((String, JSONObject) -> Any?)? = null) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var freeSession by mutableStateOf(false)
    private val failedLiveSources = mutableMapOf<String, Long>()
    val liveTaxonomy by lazy { LiveTaxonomy.load(host) }
    @Volatile private var cachedLiveIndex: LiveCatalogIndex? = null
    @Volatile private var liveIndexLock = Any()

    private fun liveIndex(): LiveCatalogIndex {
        val db = host.provider.database()
        val index =
            synchronized(liveIndexLock) {
                val existing = cachedLiveIndex
                if (existing != null && existing.index === db) existing
                else LiveCatalogIndex(db, liveTaxonomy).also { cachedLiveIndex = it }
            }
        val labels = categoryLabels("live")
        index.refresh(host.provider.indexOwner(), labels)
        return index
    }

    suspend fun liveOptions(): JSONObject = withContext(Dispatchers.IO) {
        liveIndex().options(host.provider.indexOwner(), prefs.optJSONObject("parental") ?: JSONObject())
    }

    suspend fun livePage(country: String, editorial: String, query: String, offset: Int): CatalogPage = withContext(Dispatchers.IO) {
        val rows = liveIndex().page(host.provider.indexOwner(), country, editorial, query, offset, 96, prefs.optJSONObject("parental") ?: JSONObject())
        CatalogPage(rows.objects().map(TvItem::saved), offset + rows.length(), rows.length() == 96)
    }

    suspend fun liveSources(item: TvItem): List<TvItem> = withContext(Dispatchers.IO) {
        liveIndex().sources(host.provider.indexOwner(), liveIdentity(item), prefs.optJSONObject("parental") ?: JSONObject()).objects().map(TvItem::saved)
    }
    suspend fun liveFavorites():List<TvItem> = withContext(Dispatchers.IO){
        val index=liveIndex();val owner=host.provider.indexOwner();val policy=prefs.optJSONObject("parental")?:JSONObject()
        favorites("live").distinctBy(::liveIdentity).flatMap{item->index.sources(owner,liveIdentity(item),policy).objects().take(1).map(TvItem::saved)}
    }

    private var cachedCategorySrc: Map<String, List<JSONObject>>? = null
    private var cachedCategoryMaps: Map<String, Map<String, String>> = emptyMap()
    private fun categoryLabels(kind: String): Map<String, String> {
        val current = categories
        if (cachedCategorySrc !== current) {
            cachedCategoryMaps =
                current.mapValues { (_, list) ->
                    HashMap<String, String>(list.size).apply {
                        for (row in list) put(row.optString("category_id"), row.optString("category_name"))
                    }
                }
            cachedCategorySrc = current
        }
        return cachedCategoryMaps[kind].orEmpty()
    }

    fun liveIdentity(item: TvItem): String {
        if(item.kind != "live" || item.sourceType=="addon") return item.key
        if(item.canonicalKey.isNotEmpty()) return item.canonicalKey
        val label = categoryLabels("live")[item.category].orEmpty()
        return runCatching { liveTaxonomy.normalize(item.data(),label).optString("canonicalKey") }.getOrDefault(item.key)
    }
    var cloudReady by mutableStateOf(false)
    var liveExpanding by mutableStateOf(false)
    var liveSignalCount by mutableIntStateOf(0)
    var liveExpansionError by mutableStateOf("")
    private val catalogLocks =
        listOf("live", "movie", "series").associateWith { kotlinx.coroutines.sync.Mutex() }
    private val catalogSlots = kotlinx.coroutines.sync.Semaphore(2)
    private var warmStartup = false
    private var catalogEpoch = 0
    var catalogReady by mutableStateOf(false)
    var catalogError by mutableStateOf("")
    var catalogMessage by mutableStateOf("Cargando canales, películas y series…")
    val catalogStates = mutableStateMapOf<String, String>()
    val catalogFailures = mutableStateMapOf<String, String>()
    private val catalogKindJobs = mutableMapOf<String, Job>()
    private var catalogJob: Job? = null
    private var cloudJob: Job? = null
    private var startupJob: Job? = null
    var apiHomeShelves by mutableStateOf<Map<String, List<TvItem>>>(emptyMap())
    private var homeApiJob: Job? = null
    private val homeApiData = mutableMapOf<String, JSONObject>()
    var homeItems by mutableStateOf<List<TvItem>>(emptyList())
    val allowedMemo = mutableMapOf<String, Pair<String, List<TvItem>>>()

    var splashIntroActive by mutableStateOf(!android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true))
    var route by mutableStateOf("boot")
    var tab by mutableStateOf("home")
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var notice by mutableStateOf("")
    var prefs by mutableStateOf(JSONObject())
    var account by mutableStateOf(JSONObject())
    var server by mutableStateOf(JSONObject())
    var catalogs by mutableStateOf<Map<String, List<TvItem>>>(emptyMap())
    var guestMode by mutableStateOf(false)
    var guestSection by mutableStateOf("home")
    var guestDetail by mutableStateOf<TvItem?>(null)
    var guestFullscreen by mutableStateOf(false)
    private var guestVideoRect = JSONObject()
    var categories by mutableStateOf<Map<String, List<JSONObject>>>(emptyMap())
    var detail by mutableStateOf<TvItem?>(null)
    var detailLoading by mutableStateOf(false)
    var detailError by mutableStateOf("")
    var liveDrawerOpen by mutableStateOf(false)
    var seekToast by mutableStateOf("")
    var metadata by mutableStateOf(JSONObject())
    var episodes by mutableStateOf<List<TvItem>>(emptyList())
    var season by mutableIntStateOf(1)
    var player by mutableStateOf<TvItem?>(null)
    var playback by mutableStateOf(JSONObject())
    var playbackPosition by mutableDoubleStateOf(0.0)
    var playbackDuration by mutableDoubleStateOf(0.0)
    var playbackBuffered by mutableDoubleStateOf(0.0)
    var playbackState by mutableStateOf("connecting")
    var chrome by mutableStateOf(true)
    var nextSeconds by mutableIntStateOf(0)
    var randomSession by mutableStateOf(false)
    var randomMix by mutableStateOf(true)
    var seriesMix by mutableStateOf(false)
    val episodeMix get() = if(randomSession) randomMix else seriesMix
    var randomSelectionEdited by mutableStateOf(false)
    var randomSeriesIds by mutableStateOf<Set<String>>(emptySet())
    private var endedSession = -1L
    var searchKind by mutableStateOf("all")
    var searchQuery by mutableStateOf("")

    var trailerId by mutableStateOf("")
    var modal by mutableStateOf("")
    var modalData by mutableStateOf(JSONObject())
    var records by mutableStateOf<List<JSONObject>>(emptyList())
    var download by mutableStateOf(JSONObject())

    var fixture by mutableStateOf<JSONObject?>(null)
    var football by mutableStateOf<List<JSONObject>>(emptyList())
    private var footballRequest = 0
    private var footballAssociations = emptyMap<String, List<TvItem>>()
    private var footballPrefs = ""
    private var footballCatalog: List<TvItem>? = null
    var footballDetail by mutableStateOf(JSONObject())
    var footballTab by mutableStateOf("today")
    var standings by mutableStateOf(JSONObject())
    // GEE SPORTS ("Partidos") native state
    var sportsEvents by mutableStateOf<List<JSONObject>>(emptyList())
    var sportsCategories by mutableStateOf<List<JSONObject>>(emptyList())
    var sportsChannelGroups by mutableStateOf<List<JSONObject>>(emptyList())
    var sportsChannels by mutableStateOf<List<JSONObject>>(emptyList())
    var sportsActiveGroup by mutableStateOf<JSONObject?>(null)
    var sportsLoading by mutableStateOf(false)
    var sportsChannelsLoading by mutableStateOf(false)
    var sportsResolvingId by mutableStateOf("")
    var sportsError by mutableStateOf("")
    var sportsLoadedAt by mutableLongStateOf(0L)
    var sportsActiveTitle by mutableStateOf("")
    var sportsActiveStreams by mutableStateOf<List<JSONObject>>(emptyList())
    private val sportsStreamMap = mutableMapOf<String, JSONObject>()
    var diagnostics by mutableStateOf("Comprueba la conectividad y latencia con el servidor de XUPER TV.")
    var networkJob: Job? = null
    private var liveExpansionJob: Job? = null
    private var layoutListener: android.view.View.OnLayoutChangeListener? = null
    private var backCallback: Any? = null
    var signals by mutableStateOf<List<TvItem>>(emptyList())
    var teamList by mutableStateOf<List<TvItem>>(emptyList())
    var guideChannel by mutableStateOf<TvItem?>(null)
    var programs by mutableStateOf<List<JSONObject>>(emptyList())
    var previewVisible by mutableStateOf(false)
    var previewRect = JSONObject()
    var previewSession: Long = -1
    var livePreviewItem by mutableStateOf<TvItem?>(null)
    var livePreviewState by mutableStateOf("idle")
    var livePreviewMuted by mutableStateOf(false)
    var livePreviewEpg by mutableStateOf<List<JSONObject>>(emptyList())
    var livePreviewSignals by mutableStateOf<List<TvItem>>(emptyList())
    var multiActive by mutableStateOf(false)
    var multiSlot0 by mutableStateOf<TvItem?>(null)
    var multiSlot1 by mutableStateOf<TvItem?>(null)
    var multiAudioSlot by mutableIntStateOf(0)
    var multiSlot0Rect = JSONObject()
    var multiSlot1Rect = JSONObject()
    var multiSlot0State by mutableStateOf("idle")
    var multiSlot1State by mutableStateOf("idle")
    private var livePreviewFailed = mutableMapOf<String, Long>()
    private var livePreviewEpgJob: Job? = null
    var activeSession: Long = -1
    val playbackMutex = kotlinx.coroutines.sync.Mutex()
    var ppv by mutableStateOf<List<TvItem>>(emptyList())
    var heroMetadata by mutableStateOf<Map<String, JSONObject>>(emptyMap())

    var generation = 0
    var previewJob: Job? = null
    var idleJob: Job? = null
    var syncJob: Job? = null
    var nextJob: Job? = null
    private var backInFlight = false
    private var lastBackAt = -1000L
    var loadJob: Job? = null
    val returningFocus = mutableMapOf<String, String>()
    val recommendations = mutableMapOf<String, List<TvItem>>()
    var lastDay = ""
    private var loadedCatalogRevision = 0L

    private var composedView: ComposeView? = null
    fun mount(root: FrameLayout) {
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(host)
                .memoryCache { coil.memory.MemoryCache.Builder(host).maxSizePercent(.12).build() }
                .diskCache {
                    coil.disk.DiskCache.Builder()
                        .directory(java.io.File(host.cacheDir, "native-images"))
                        .maxSizeBytes(64L * 1024 * 1024)
                        .build()
                }
                .components { add(coil.decode.SvgDecoder.Factory()) }
                .build()
        )
        val view = ComposeView(host)
        composedView = view
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        view.setContent { if (host.television) NativeNookApp(this) else NativeMobileApp(this) }
        val onLayout = android.view.View.OnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (player != null && (r - l != oldR - oldL || b - t != oldB - oldT))
                task { call("native-layout", rect()) }
        }
        layoutListener = onLayout
        root.addOnLayoutChangeListener(onLayout)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val cb = android.window.OnBackInvokedCallback { back() }
            backCallback = cb
            host.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                cb,
            )
        }
        scope.launch { boot() }
        scope.launch {
            while (isActive) {
                delay(
                    (CatalogSchedule.next(System.currentTimeMillis(), TimeZone.getDefault()) -
                            System.currentTimeMillis())
                        .coerceAtLeast(1000)
                )
                if (account.length() > 0 && !freeSession) refreshDaily()
            }
        }
    }

    suspend fun call(action: String, data: JSONObject = JSONObject()): Any? =
        withContext(Dispatchers.IO) {
            if (bridge != null) bridge.invoke(action, data) else host.dispatch(action, data)
        }

    fun task(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                error =
                    e.cause?.message?.takeUnless { it.contains("http") }
                        ?: e.message?.takeUnless { it.contains("http") }
                        ?: "No se pudo completar. Comprueba la conexión."
                notice = error
            }
        }
    }

    suspend fun boot() {
        try {
            val boot = call("bootstrap") as JSONObject
            prefs = boot.getJSONObject("prefs")
            entered(call("restore-session") as JSONObject)
        } catch (e: Exception) {
            if(e is CancellationException) throw e
            route = "loading"
            catalogError = e.message ?: "No se pudo abrir la biblioteca local. Reintenta."
        }
    }

    fun login(user: String, password: String) {
        task {
            busy = true
            try {
                entered(
                    call("login", json("username" to user, "password" to password)) as JSONObject
                )
                cloudJob = scope.launch { connectCloud(user, password) }
            } finally {
                busy = false
            }
        }
    }

    suspend fun entered(result: JSONObject) {
        guestMode = false
        withContext(Dispatchers.IO) { host.provider.bootstrapLive(host) }
        warmStartup = true
        catalogEpoch++
        catalogKindJobs.values.forEach { it.cancel() }
        catalogKindJobs.clear()
        catalogStates.clear()
        catalogFailures.clear()
        catalogs = emptyMap()
        categories = emptyMap()
        catalogReady = false
        catalogError = ""
        cloudReady = true
        account = result.getJSONObject("account")
        server = result.getJSONObject("server")
        prefs = withContext(Dispatchers.IO) { host.store.prefs() }
        val local = withContext(Dispatchers.IO) {
            Triple(host.provider.cachedLiveCategories().objects(),
                host.provider.catalogPage("live", "", "", 0, 128).objects().map(TvItem::saved),host.provider.liveCount())
        }
        categories = mapOf("live" to local.first)
        catalogs = mapOf("live" to local.second)
        liveSignalCount=local.third
        catalogReady = local.second.isNotEmpty()
        catalogJob =
            scope.launch {
                try {
                    loadCatalog()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                }
            }
        if (prefs.optBoolean("profileUnlocked", true)) {
            ensureCatalog("movie")
            ensureCatalog("series")
            startLiveExpansion(catalogEpoch)
            task { prepareHome() }
        }
        route = if(prefs.optBoolean("profileUnlocked",true)) "browse" else "profiles"
    }

    suspend fun connectCloud(user: String, password: String) { cloudReady = true }
    fun sync() { /* Library and progress are persisted locally by Store. */ }

    fun ensureCatalog(kind: String, retry: Boolean = false) {
        if (kind !in listOf("live", "movie", "series")) return
        if (!retry && catalogs.containsKey(kind)) return
        if (catalogKindJobs[kind]?.isActive == true) return
        catalogStates[kind] = "Preparando catálogo…"
        catalogFailures.remove(kind)
        catalogKindJobs[kind] =
            scope.launch {
                try {
                    loadCatalog(listOf(kind))
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                }
            }
    }

    suspend fun requireCatalog(kind: String) {
        if (catalogs.containsKey(kind)) return
        ensureCatalog(kind)
        catalogKindJobs[kind]?.join()
        if (!catalogs.containsKey(kind))
            throw Exception(
                catalogFailures[kind] ?: "Catálogo no disponible. Reintenta en su sección."
            )
    }

    suspend fun loadCatalog(kinds: List<String> = listOf("live")) {
        val epoch = catalogEpoch
        val locks = kinds.distinct().sorted().mapNotNull { catalogLocks[it] }
        val locked = ArrayList<kotlinx.coroutines.sync.Mutex>()
        var acquired = false
        val disk = host.getSharedPreferences("native-tv", 0)
        val loadingRevision = disk.getLong("catalogRevision", 0)
        try {
            while (player != null && kinds.all { it != tab && it != player?.kind }) delay(200)
            locks.forEach {
                it.lock()
                locked.add(it)
            }
            catalogSlots.acquire()
            acquired = true
            if (epoch != catalogEpoch) return
            withContext(Dispatchers.IO) {
                if (loadingRevision != loadedCatalogRevision) host.provider.reloadCatalogMemory()
                CatalogRefreshService.schedule(host, true)
            }
            for (kind in kinds.distinct()) {
                val label =
                    when (kind) {
                        "movie" -> "películas"
                        "series" -> "series"
                        else -> "canales"
                    }
                catalogFailures.remove(kind)
                catalogStates[kind] = "1/2 · Cargando categorías de $label…"
                if (kind == "live") {
                    catalogError = ""
                    catalogMessage = catalogStates[kind]!!
                }
                try {
                    val prefix = if (kind == "movie") "vod" else kind
                    val cats =
                        withContext(Dispatchers.IO) {
                            (host.provider.api("get_${prefix}_categories", JSONObject())
                                    as JSONArray)
                                .objects()
                        }
                    if (epoch != catalogEpoch) return
                    // Display the indexed first page before reconstructing the complete
                    // in-memory catalogue. Returning to the app needs no empty screen.
                    val warm = withContext(Dispatchers.IO) {
                        if (!catalogs.containsKey(kind) && host.provider.indexedReady(kind))
                            host.provider.catalogPage(kind, "", "", 0, 128).objects().map { TvItem.saved(it) }
                        else emptyList()
                    }
                    if (epoch != catalogEpoch) return
                    if (warm.isNotEmpty()) {
                        categories = categories + (kind to cats)
                        catalogs = catalogs + (kind to warm)
                        if (kind == "live") catalogReady = true
                    }
                    catalogStates[kind] = "2/2 · Preparando $label…"
                    if (kind == "live") catalogMessage = catalogStates[kind]!!
                    val items =
                        withContext(Dispatchers.IO) {
                            val progress =
                                java.util.function.IntConsumer { count ->
                                    host.ui.post {
                                        if (
                                            epoch == catalogEpoch && catalogStates.containsKey(kind)
                                        )
                                            catalogStates[kind] =
                                                "2/2 · Preparando $label · $count títulos preparados"
                                    }
                                }
                            host.provider.prepareCatalogIndex(kind, progress)
                            val result = ArrayList<TvItem>()
                            var offset = 0
                            do {
                                val page = host.provider.catalogPage(kind, "", "", offset, 128)
                                for (i in 0 until page.length()) result.add(
                                    TvItem.saved(page.getJSONObject(i))
                                )
                                offset += page.length()
                                kotlinx.coroutines.yield()
                            } while (page.length() == 128)
                            result
                        }

                    if (epoch != catalogEpoch) return
                    categories = categories + (kind to cats)
                    catalogs = catalogs + (kind to items)
                    catalogStates.remove(kind)
                    recommendations.clear()
                    if (kind == "live") {
                        catalogReady = true
                        liveSignalCount = items.size
                    }
                    lastDay = CatalogSchedule.window()
                    disk
                        .edit()
                        .putString("catalogWindow", lastDay)
                        .putLong("catalogCheckedAt", System.currentTimeMillis())
                        .apply()
                    loadedCatalogRevision = loadingRevision
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (epoch == catalogEpoch) {
                        catalogStates.remove(kind)
                        catalogFailures[kind] = "No se pudieron cargar $label. Reintenta."
                        if (kind == "live") catalogError = catalogFailures[kind]!!
                    }
                    throw e
                }
            }
            prepareHome()
        } finally {
            if (epoch == catalogEpoch) kinds.forEach { catalogStates.remove(it) }
            if (acquired) catalogSlots.release()
            locked.asReversed().forEach { it.unlock() }
        }
    }

    suspend fun catalogPage(
        kind: String,
        category: String,
        query: String,
        offset: Int,
        limit: Int = 96,
        filters: DiscoveryFilters = DiscoveryFilters(),
    ): CatalogPage {
        val policy = prefs.optJSONObject("parental") ?: JSONObject()
        val categoryLabels =
            categories[kind].orEmpty().associate {
                it.optString("category_id") to it.optString("category_name")
            }
        return withContext(Dispatchers.IO) {
            if (host.provider != null && host.provider.indexedReady(kind)) {
                val rows =
                    host.provider
                        .database()
                        .page(
                            host.provider.indexOwner(),
                            kind,
                            category,
                            query,
                            offset,
                            limit,
                            filters.data(),
                        )
                val items =
                    rows
                        .objects()
                        .map { TvItem.saved(it) }
                        .filter { item ->
                            !ParentalPolicy.blocked(
                                policy,
                                item.data().put("categoryName", categoryLabels[item.category] ?: ""),
                            )
                        }
                CatalogPage(items, offset + rows.length(), rows.length() == limit)
            } else {
                val needle = normalized(query.trim())
                val rows =
                    filters
                        .order(allowed(kind))
                        .filter {
                            (category.isBlank() || it.category == category) &&
                                filters.accepts(it) &&
                                (needle.isBlank() || it.searchName.contains(needle))
                        }
                        .drop(offset)
                        .take(limit)
                CatalogPage(rows, offset + rows.size, rows.size == limit)
            }
        }
    }

    suspend fun discoveryOptions(kind: String): JSONObject =
        withContext(Dispatchers.IO) {
            if (host.provider != null && host.provider.indexedReady(kind))
                host.provider.database().filters(host.provider.indexOwner(), kind)
            else
                json(
                    "years" to
                        JSONArray(
                            catalogs[kind]
                                .orEmpty()
                                .map { it.year }
                                .filter { it > 0 }
                                .distinct()
                                .sortedDescending()
                        ),
                    "genres" to
                        JSONArray(
                            catalogs[kind]
                                .orEmpty()
                                .flatMap { it.genres.split('|') }
                                .filter { it.isNotBlank() }
                                .distinct()
                                .sorted()
                        ),
                )
        }

    fun search(kind: String = "all", query: String = "") {
        if (guestMode) {
            requireAccount()
            return
        }
        searchKind = kind.takeIf { it in listOf("all", "movie", "series", "live") } ?: "all"
        searchQuery = query
        navigate("search")
    }

    internal data class GlobalSearchPage(
        val items: List<TvItem>,
        val hasMore: Boolean,
        val fromPortal: Boolean,
    )

    suspend fun localGlobalSearch(query: String, kindFilter: String = "all"): List<TvItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val kinds = if (kindFilter == "all") listOf("movie", "series", "live") else listOf(kindFilter)
        val out = ArrayList<TvItem>(96)
        val seen = HashSet<String>(128)
        for (k in kinds) {
            val rows =
                try {
                    if (k == "live" && host.provider != null && host.provider.indexedReady("live")) {
                        livePage("", "", trimmed, 0).items.take(36)
                    } else {
                        catalogPage(k, "", trimmed, 0, 48).items
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    val needle = normalized(trimmed)
                    allowed(k).filter { it.searchName.contains(needle) }.take(48)
                }
            for (item in rows) {
                if (!blocked(item) && seen.add(item.key)) out.add(item)
            }
        }
        return rankSearchResults(trimmed, out)
    }

    suspend fun portalGlobalSearch(query: String, kindFilter: String = "all", page: Int = 1): GlobalSearchPage {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || kindFilter == "live" || guestMode || freeSession) {
            return GlobalSearchPage(emptyList(), hasMore = false, fromPortal = false)
        }
        return try {
            val raw =
                call(
                    "portal-search",
                    json("query" to trimmed, "kind" to kindFilter, "page" to page),
                ) as? JSONObject ?: return GlobalSearchPage(emptyList(), hasMore = false, fromPortal = false)
            val parsed =
                raw.optJSONArray("items")
                    .objects()
                    .map(TvItem::saved)
                    .filter { it.id.isNotEmpty() && !blocked(it) }
            GlobalSearchPage(parsed, hasMore = raw.optBoolean("hasMore", false), fromPortal = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            GlobalSearchPage(emptyList(), hasMore = false, fromPortal = false)
        }
    }

    fun mergeGlobalSearchResults(query: String, local: List<TvItem>, remote: List<TvItem>): List<TvItem> {
        val out = ArrayList<TvItem>(local.size + remote.size)
        val seenKeys = HashSet<String>(local.size + remote.size)
        val seenMovies = HashSet<String>(local.size + remote.size)
        val seriesBuckets = LinkedHashMap<String, MutableList<TvItem>>()

        for (item in local + remote) {
            if (!seenKeys.add(item.key)) continue
            if (item.kind == "series") {
                val parsed = SeriesSeasonGrouping.parse(item.name)
                val groupKey = if (parsed.key.isNotEmpty()) parsed.key else item.key
                seriesBuckets.getOrPut(groupKey) { mutableListOf() }.add(item)
            } else {
                val titleKey = "${item.kind}:${normalized(item.name)}"
                if (seenMovies.add(titleKey)) out.add(item)
            }
        }

        for ((_, members) in seriesBuckets) {
            if (members.size == 1) {
                val only = members[0]
                val parsed = SeriesSeasonGrouping.parse(only.name)
                out.add(if (parsed.baseTitle.length >= 2) only.copy(name = parsed.baseTitle) else only)
            } else {
                val primary =
                    members.minByOrNull { m ->
                        val s = SeriesSeasonGrouping.parse(m.name).season
                        val rank = if (s == 1) 0 else if (s == 0) 1 else (10 + s)
                        rank * 10 + if (m.poster.isNotBlank()) 0 else 5
                    } ?: members[0]
                val parsed = SeriesSeasonGrouping.parse(primary.name)
                val bestPoster = primary.poster.ifBlank { members.firstNotNullOfOrNull { it.poster.takeIf(String::isNotBlank) }.orEmpty() }
                val bestRating = members.maxOfOrNull { it.rating } ?: primary.rating
                val mergedItem =
                    primary.copy(
                        name = parsed.baseTitle.ifBlank { primary.name },
                        poster = bestPoster,
                        rating = bestRating,
                    )
                if (host.provider != null) {
                    host.provider.xuper.registerSeasonGroup(primary.id, members.map { it.id })
                }
                out.add(mergedItem)
            }
        }
        return rankSearchResults(query, out)
    }

    suspend fun expandCategory(kind: String, categoryId: String, categoryName: String, page: Int = 1): GlobalSearchPage {
        if (categoryId.isBlank() || kind == "live" || guestMode || freeSession || bridge != null) {
            return GlobalSearchPage(emptyList(), hasMore = false, fromPortal = false)
        }
        return try {
            val raw =
                call(
                    "category-expand",
                    json("kind" to kind, "categoryId" to categoryId, "categoryName" to categoryName, "page" to page),
                ) as? JSONObject ?: return GlobalSearchPage(emptyList(), hasMore = false, fromPortal = false)
            val parsed =
                raw.optJSONArray("items")
                    .objects()
                    .map(TvItem::saved)
                    .filter { it.id.isNotEmpty() && !blocked(it) }
            GlobalSearchPage(parsed, hasMore = raw.optBoolean("hasMore", false), fromPortal = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            GlobalSearchPage(emptyList(), hasMore = false, fromPortal = false)
        }
    }

    private fun rankSearchResults(query: String, items: List<TvItem>): List<TvItem> {
        val needle = normalized(query.trim())
        if (needle.isEmpty() || items.size <= 1) return items
        return items.sortedWith(
            compareBy<TvItem>(
                { item ->
                    val name = item.searchName
                    when {
                        name == needle -> 0
                        name.startsWith(needle) -> 1
                        name.contains(" $needle") -> 2
                        name.contains(needle) -> 3
                        else -> 4
                    }
                },
                { item ->
                    when (item.kind) {
                        "series" -> 0
                        "movie" -> 1
                        else -> 2
                    }
                },
            )
        )
    }

    fun refresh() {
        task {
            val loaded = (listOf("live") + catalogs.keys).distinct()
            call("refresh")
            loadCatalog(loaded)
            notice = "Catálogo actualizado"
        }
    }

    fun refreshDaily() {
        if (busy || catalogJob?.isActive == true) return
        val disk = host.getSharedPreferences("native-tv", 0)
        if (
            disk.getString("catalogWindow", "") != CatalogSchedule.window() ||
                disk.getLong("catalogRevision", 0) != loadedCatalogRevision
        ) {
            catalogJob =
                scope.launch {
                    try {
                        loadCatalog((listOf("live") + catalogs.keys).distinct())
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                    }
                }
        }
    }

    fun selectProfile(profile: JSONObject, pin: String = "") {
        task {
            prefs =
                call(
                    "profiles",
                    json("action" to "select", "id" to profile.getString("id"), "pin" to pin),
                )
                    as JSONObject
            modal = ""
            homeApiJob?.cancel()
            synchronized(allowedMemo) { allowedMemo.clear() }
            invalidateUserCaches()
            randomSeriesIds = emptySet()
            randomSelectionEdited = false
            randomSession = false
            returningFocus.clear()
            recommendations.clear()
            tab = "home"
            route = "loading"
            finishStartup()
        }
    }

    fun finishStartup(retry: Boolean = false, offline: Boolean = false) {
        if (startupJob?.isActive == true) return
        val epoch = catalogEpoch
        startupJob =
            scope.launch {
                try {
                    if (retry) {
                        catalogJob?.join()
                        if (!catalogReady) loadCatalog()
                    } else catalogJob?.join()
                    if (!catalogReady) {
                        if (catalogError.isBlank()) catalogError = "No se pudo cargar el catálogo. Reintenta."
                        return@launch
                    }
                    if (epoch != catalogEpoch || route != "loading") return@launch
                    prefs = withContext(Dispatchers.IO) { host.store.prefs() }
                    if (!prefs.optBoolean("profileUnlocked", true)) {
                        route = "profiles"
                        return@launch
                    }
                    prepareHome()
                    catalogError = ""
                    route = "browse"
                    ensureCatalog("movie")
                    ensureCatalog("series")
                    startLiveExpansion(epoch)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    catalogError = "No se pudo preparar el inicio. Reintenta sin borrar tus datos."
                }
            }
    }

    private fun startLiveExpansion(epoch: Int) {
        if (liveExpansionJob?.isActive == true) return
        liveExpansionJob =
            scope.launch {
                try {
                    delay(1200)
                    if (withContext(Dispatchers.IO) { host.provider.needsLiveExpansion() }) {
                        liveExpanding = true
                        liveExpansionError = ""
                        withContext(Dispatchers.IO) {
                            host.provider.expandLiveCatalog(
                                { count -> host.ui.post { if (epoch == catalogEpoch) liveSignalCount = count } },
                                { host.single != null },
                            )
                        }
                        if (epoch == catalogEpoch) loadCatalog(listOf("live"))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    liveExpansionError = "La actualización no terminó. Los canales guardados siguen disponibles."
                } finally {
                    liveExpanding = false
                }
            }
    }

    fun profileAction(
        action: String,
        id: String = "",
        name: String = "",
        avatar: Int = 0,
        pin: String = "",
    ) {
        task {
            if (action in listOf("update", "delete"))
                call("profiles", json("action" to "authorize", "id" to id, "pin" to pin))
            prefs =
                call(
                    "profiles",
                    json(
                        "action" to action,
                        "id" to id,
                        "name" to name,
                        "avatar" to avatar,
                        "pin" to pin,
                    ),
                )
                    as JSONObject
            if (action == "delete") {
                synchronized(allowedMemo) { allowedMemo.clear() }
                invalidateUserCaches()
                returningFocus.clear()
            }
            modal = ""
        }
    }

    private var favCachePrefs: JSONObject? = null
    private var favCacheItems: List<TvItem> = emptyList()
    private var favCacheKeys: Set<String> = emptySet()
    private var favCacheLiveIds: Set<String> = emptySet()
    private var histCachePrefs: JSONObject? = null
    private var histCacheItems: List<TvItem> = emptyList()

    private fun invalidateUserCaches() {
        favCachePrefs = null
        histCachePrefs = null
    }

    private fun ensureFavoriteCache() {
        val current = prefs
        if (favCachePrefs === current) return
        val items = current.optJSONArray("favorites").objects().map(TvItem::saved)
        val keys = HashSet<String>(items.size)
        val liveIds = HashSet<String>()
        for (item in items) {
            keys.add(item.key)
            if (item.kind == "live") liveIds.add(liveIdentity(item))
        }
        favCacheItems = items
        favCacheKeys = keys
        favCacheLiveIds = liveIds
        favCachePrefs = current
    }

    fun favorite(item: TvItem): Boolean {
        ensureFavoriteCache()
        return if (item.kind == "live") {
            item.key in favCacheKeys || liveIdentity(item) in favCacheLiveIds
        } else {
            item.key in favCacheKeys
        }
    }

    fun blocked(item: TvItem): Boolean {
        if (prefs.optJSONObject("parental")?.optBoolean("enabled") != true) return false
        val category = categoryLabels(item.kind)[item.category] ?: ""
        return host.store.contentBlocked(item.data().put("categoryName", category))
    }

    fun allowed(kind: String): List<TvItem> {
        val all = catalogs[kind].orEmpty()
        if (prefs.optJSONObject("parental")?.optBoolean("enabled") != true) return all
        val stamp =
            "${System.identityHashCode(all)}:${prefs.optString("profileId")}:${prefs.optJSONObject("parental")}:${System.currentTimeMillis()/300000}"
        synchronized(allowedMemo) {
            allowedMemo[kind]
                ?.takeIf { it.first == stamp }
                ?.let {
                    return it.second
                }
            val filtered = all.filterNot { blocked(it) }
            allowedMemo[kind] = stamp to filtered
            return filtered
        }
    }

    suspend fun prepareHome() {
        val key = prefs.optString("profileId")
        val source = catalogs
        val movies = withContext(Dispatchers.Default) { allowed("movie") }
        val series = withContext(Dispatchers.Default) { allowed("series") }
        val currentHistory = history()
        val currentFavorites = favorites()

        val initialFeed =
            withContext(Dispatchers.Default) {
                HomeRecommendations.buildFeed(
                    movies = movies,
                    series = series,
                    history = currentHistory,
                    favorites = currentFavorites,
                    tmdbMovieSeed = homeApiData["movie"],
                    tmdbSeriesSeed = homeApiData["series"],
                    profileId = key,
                )
            }
        if (key == prefs.optString("profileId") && source === catalogs) {
            homeItems = initialFeed.hero
            apiHomeShelves = initialFeed.shelves
        }

        // Fetch at most 2 lightweight 24h-cached TMDB Estrenos seeds (1 movie, 1 series) in background.
        if (
            bridge == null &&
                !guestMode &&
                (movies.isNotEmpty() || series.isNotEmpty()) &&
                homeApiJob?.isActive != true &&
                (homeApiData["movie"] == null || homeApiData["series"] == null)
        ) {
            homeApiJob =
                scope.launch {
                    try {
                        var updated = false
                        for (kind in listOf("movie", "series")) {
                            if (homeApiData[kind] != null) continue
                            if (kind == "movie" && movies.isEmpty()) continue
                            if (kind == "series" && series.isEmpty()) continue
                            try {
                                val seed = api("home", json("kind" to kind))
                                if (seed.optJSONArray("lists")?.length() ?: 0 > 0) {
                                    homeApiData[kind] = seed
                                    updated = true
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {}
                        }
                        if (updated && key == prefs.optString("profileId") && source === catalogs) {
                            val enriched =
                                withContext(Dispatchers.Default) {
                                    HomeRecommendations.buildFeed(
                                        movies = allowed("movie"),
                                        series = allowed("series"),
                                        history = history(),
                                        favorites = favorites(),
                                        tmdbMovieSeed = homeApiData["movie"],
                                        tmdbSeriesSeed = homeApiData["series"],
                                        profileId = key,
                                    )
                                }
                            if (key == prefs.optString("profileId") && source === catalogs) {
                                homeItems = enriched.hero
                                apiHomeShelves = enriched.shelves
                            }
                        }
                    } finally {
                        homeApiJob = null
                    }
                }
        }
    }

    fun refreshLocalPrefs() {
        if (guestMode || freeSession || bridge != null) return
        task {
            prefs = withContext(Dispatchers.IO) { host.store.prefs() }
        }
    }

    fun recentLiveChannels(): List<TvItem> =
        prefs.optJSONArray("recentLive")
            .objects()
            .map(TvItem::saved)
            .filter { it.kind == "live" && it.id.matches(Regex("[0-9]+")) && !blocked(it) }

    fun lastLiveChannel(): TvItem? {
        val saved = prefs.optJSONObject("lastLive")?.let(TvItem::saved)
        if (saved != null && saved.id.matches(Regex("[0-9]+")) && !blocked(saved)) return saved
        return recentLiveChannels().firstOrNull()
    }

    fun rememberLiveChannel(item: TvItem) {
        if (item.kind != "live" || !item.id.matches(Regex("[0-9]+")) || guestMode || freeSession) return
        task {
            val idKey = liveIdentity(item)
            val existing = recentLiveChannels().filter { liveIdentity(it) != idKey }
            val nextRecent = (listOf(item) + existing).take(12)
            save(
                json(
                    "lastLive" to item.data().put("updated", System.currentTimeMillis()),
                    "recentLive" to JSONArray(nextRecent.map { it.data() }),
                )
            )
        }
    }

    fun updateLivePreviewRect(rectJson: JSONObject) {
        if (rectJson.optInt("width") <= 0 || rectJson.optInt("height") <= 0) return
        val serialized = rectJson.toString()
        if (serialized == previewRect.toString()) return
        previewRect = rectJson
        if (previewSession > 0 && player == null) {
            task { call("preview-layout", json("rect" to rectJson)) }
        }
    }

    fun toggleLivePreviewMute() {
        livePreviewMuted = !livePreviewMuted
        if (previewSession > 0 && player == null) {
            task { call("preview-volume", json("volume" to if (livePreviewMuted) 0.0 else 1.0)) }
        }
    }

    fun openMultiScreen(initial: TvItem? = null) {
        if (guestMode) {
            requireAccount()
            return
        }
        val seed0 = initial ?: livePreviewItem ?: lastLiveChannel() ?: allowed("live").firstOrNull()
        val livePool = recentLiveChannels() + favorites("live") + allowed("live")
        val seed1 =
            multiSlot1?.takeIf { it.id != seed0?.id }
                ?: livePool.firstOrNull { it.id != seed0?.id && liveIdentity(it) != seed0?.let(::liveIdentity) }
        task {
            stopPreview()
            if (player != null) {
                call("stop")
                player = null
            }
            multiSlot0 = seed0
            multiSlot1 = seed1
            multiAudioSlot = 0
            multiActive = true
            tab = "multi"
            route = "browse"
            modal = ""
        }
    }

    fun tuneMultiSlot(slot: Int, item: TvItem) {
        if (slot !in 0..1 || item.kind != "live") return
        if (blocked(item)) {
            modalData = item.data()
            modal = "unlock"
            return
        }
        if (slot == 0) {
            multiSlot0 = item
            multiSlot0State = "connecting"
        } else {
            multiSlot1 = item
            multiSlot1State = "connecting"
        }
        multiActive = true
        task {
            val rows = runCatching { liveSources(item) }.getOrDefault(emptyList())
            val resolved = rows.find { it.id == item.id } ?: rows.firstOrNull() ?: item
            if (slot == 0) multiSlot0 = resolved else multiSlot1 = resolved
            rememberLiveChannel(resolved)
            var waited = 0
            while (((if (slot == 0) multiSlot0Rect else multiSlot1Rect).optInt("width") <= 0) && waited < 1500) {
                delay(50)
                waited += 50
                if (tab != "multi" || !multiActive) return@task
            }
            val targetRect = if (slot == 0) multiSlot0Rect else multiSlot1Rect
            if (targetRect.optInt("width") <= 0) return@task
            try {
                call(
                    "multi-play",
                    json(
                        "slot" to slot,
                        "id" to resolved.id,
                        "kind" to "live",
                        "extension" to "ts",
                        "profileId" to prefs.optString("profileId"),
                        "item" to resolved.data(),
                        "rect" to targetRect,
                    ),
                )
                if (slot == 0) multiSlot0State = "playing" else multiSlot1State = "playing"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (slot == 0) multiSlot0State = "error" else multiSlot1State = "error"
            }
        }
    }

    fun updateMultiSlotRect(slot: Int, rectJson: JSONObject) {
        if (slot !in 0..1 || rectJson.optInt("width") <= 0 || rectJson.optInt("height") <= 0) return
        val prev = if (slot == 0) multiSlot0Rect else multiSlot1Rect
        if (prev.toString() == rectJson.toString()) return
        if (slot == 0) multiSlot0Rect = rectJson else multiSlot1Rect = rectJson
        if (multiActive && tab == "multi") {
            task { runCatching { call("multi-layout", json("slot" to slot, "rect" to rectJson)) } }
        }
    }

    fun selectMultiAudio(slot: Int) {
        if (slot !in 0..1) return
        multiAudioSlot = slot
        task {
            runCatching {
                call("multi-audio", json("slot" to slot, "profileId" to prefs.optString("profileId")))
            }
        }
    }

    fun swapMultiSlots() {
        val a = multiSlot0
        val b = multiSlot1
        multiSlot0 = b
        multiSlot1 = a
        multiAudioSlot = if (multiAudioSlot == 0) 1 else 0
        if (b != null) tuneMultiSlot(0, b)
        if (a != null) tuneMultiSlot(1, a)
        selectMultiAudio(multiAudioSlot)
    }

    fun exitMultiScreen(nextTab: String = "live") {
        multiActive = false
        multiSlot0State = "idle"
        multiSlot1State = "idle"
        task {
            runCatching { call("stop") }
            navigate(nextTab)
        }
    }

    fun tuneLivePreview(item: TvItem, specificSignal: Boolean = false) {
        if (item.kind != "live" || player != null) return
        if (blocked(item)) {
            modalData = item.data()
            modal = "unlock"
            return
        }
        val ticket = ++generation
        previewJob?.cancel()
        livePreviewEpgJob?.cancel()
        livePreviewItem = item
        livePreviewState = "connecting"
        previewVisible = false
        previewSession = -1
        livePreviewEpg = emptyList()
        previewJob =
            scope.launch {
                try {
                    val rows = runCatching { liveSources(item) }.getOrDefault(emptyList())
                    val resolved =
                        if (rows.isNotEmpty()) {
                            livePreviewSignals = rows
                            signals = rows
                            if (specificSignal) rows.find { it.id == item.id } ?: item
                            else rows.find { it.id == item.id } ?: rows.first()
                        } else {
                            livePreviewSignals = listOf(item)
                            signals = listOf(item)
                            item
                        }
                    if (ticket != generation || player != null || tab != "live" || route != "browse") return@launch
                    livePreviewItem = resolved
                    rememberLiveChannel(resolved)

                    // Fetch short EPG in background if available.
                    livePreviewEpgJob =
                        scope.launch {
                            try {
                                val d =
                                    call(
                                        "api",
                                        json(
                                            "action" to "get_short_epg",
                                            "params" to json("stream_id" to resolved.id, "limit" to 6),
                                        ),
                                    ) as? JSONObject
                                if (ticket == generation && livePreviewItem?.id == resolved.id) {
                                    livePreviewEpg =
                                        d?.optJSONArray("epg_listings").objects().map {
                                            JSONObject(it.toString())
                                                .put("title", decodeEPG(it.optString("title")))
                                                .put("description", decodeEPG(it.optString("description")))
                                        }
                                }
                            } catch (_: Exception) {}
                        }

                    // Wait briefly for the Compose preview box to report its bounds.
                    var waited = 0
                    while ((previewRect.optInt("width") <= 0 || previewRect.optInt("height") <= 0) && waited < 1500) {
                        delay(50)
                        waited += 50
                        if (ticket != generation || player != null || tab != "live" || route != "browse") return@launch
                    }
                    val targetRect =
                        if (previewRect.optInt("width") > 0 && previewRect.optInt("height") > 0) previewRect
                        else rect()

                    val result =
                        playbackMutex.runLocked {
                            if (ticket != generation || player != null || tab != "live" || route != "browse")
                                return@runLocked null
                            call(
                                "preview-start",
                                json(
                                    "id" to resolved.id,
                                    "kind" to "live",
                                    "extension" to "ts",
                                    "profileId" to prefs.optString("profileId"),
                                    "audible" to !livePreviewMuted,
                                    "rect" to targetRect,
                                ),
                            ) as? JSONObject
                        }
                    if (ticket == generation && player == null && tab == "live" && route == "browse") {
                        previewSession = result?.optLong("sessionId") ?: -1
                        if (previewSession < 0) livePreviewState = "error"
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (ticket == generation && player == null) {
                        livePreviewState = "error"
                    }
                }
            }
    }

    fun favorites(kind: String = ""): List<TvItem> {
        ensureFavoriteCache()
        val parentalOn = prefs.optJSONObject("parental")?.optBoolean("enabled") == true
        return favCacheItems.filter {
            (kind.isEmpty() || it.kind == kind) && (!parentalOn || !blocked(it))
        }
    }

    fun history(): List<TvItem> {
        val current = prefs
        val base =
            if (histCachePrefs === current) {
                histCacheItems
            } else {
                NativeTvPolicy.continuation(
                        current.optJSONArray("history"),
                        current.optJSONArray("continuationHidden"),
                    )
                    .objects()
                    .map(TvItem::saved)
                    .also {
                        histCacheItems = it
                        histCachePrefs = current
                    }
            }
        return if (current.optJSONObject("parental")?.optBoolean("enabled") == true) {
            base.filterNot { blocked(it) }
        } else {
            base
        }
    }

    suspend fun save(data: JSONObject) {
        data.put("profileId", prefs.optString("profileId"))
        prefs = call("preferences", data) as JSONObject
    }

    fun toggleFavorite(item: TvItem) {
        task {
            ensureFavoriteCache()
            val current = favCacheItems
            val isFav = favorite(item)
            val next =
                if (isFav) {
                    current.filter {
                        if (item.kind == "live") it.kind != "live" || liveIdentity(it) != liveIdentity(item)
                        else it.key != item.key
                    }
                } else {
                    current + item
                }
            save(json("favorites" to JSONArray(next.map { it.data() })))
        }
    }

    fun hide(item: TvItem) {
        task {
            withContext(Dispatchers.IO) {
                synchronized(host.store) {
                    val p = host.store.profile()
                    val key = if (item.episode) "series:${item.seriesId}" else item.key
                    val existing = p.optJSONArray("continuationHidden").objects().filter { it.optString("key") != key }
                    val trimmed = (existing + json("key" to key, "updated" to System.currentTimeMillis())).takeLast(160)
                    p.put("continuationHidden", JSONArray(trimmed))
                    host.store.save()
                }
            }
            prefs = withContext(Dispatchers.IO) { host.store.prefs() }
        }
    }

    fun navigate(next: String) {
        if (guestMode) {
            requireAccount()
            return
        }
        val ticket = ++generation
        ++footballRequest
        previewJob?.cancel()
        previewVisible = false
        detail = null
        fixture = null
        val wasMulti = multiActive && next != "multi"
        if (wasMulti) {
            multiActive = false
            multiSlot0State = "idle"
            multiSlot1State = "idle"
        }
        tab = next
        if (next in listOf("live", "movie", "series")) ensureCatalog(next)
        route = "browse"
        modal = ""
        task {
            if (ticket != generation) return@task
            if (wasMulti) runCatching { call("stop") }
            stopPreview()
            if (ticket != generation) return@task
            if (next == "sports") ensureSportsCatalog(force = true, silent = sportsEvents.isNotEmpty())
            if (next == "football") loadFootball()
            if (next == "recordings") reloadRecords()
            if (next == "downloads") download = call("download-status") as JSONObject
            if (next == "guide") {
                if (host.television) openGuide(allowed("live").firstOrNull())
                else guideChannel = null
            }
        }
    }

    fun open(item: TvItem) {
        if (item.episode) {
            play(item)
            return
        }
        if (blocked(item)) {
            modalData = item.data()
            modal = "unlock"
            return
        }
        if (item.kind == "live") {
            play(item)
            return
        }
        val ticket = ++generation
        previewJob?.cancel()
        previewVisible = false
        detail = item
        detailLoading = true
        detailError = ""
        metadata = JSONObject()
        episodes = emptyList()
        season = 1
        route = "detail"
        task {
            try {
                if (ticket != generation) return@task
                stopPreview()
                if (ticket != generation) return@task
                requireCatalog(item.kind)
                if (ticket != generation) return@task
                val data =
                    call(
                        "api",
                        json(
                            "action" to if (item.kind == "movie") "get_vod_info" else "get_series_info",
                            "params" to
                                json((if (item.kind == "movie") "vod_id" else "series_id") to item.id),
                        ),
                    )
                        as JSONObject
                val parsedEpisodes =
                    if (item.kind == "series")
                        withContext(Dispatchers.Default) { NativeEpisodeCatalog.parse(item, data) }
                    else emptyList()
                if (ticket != generation) return@task
                metadata = data.optJSONObject("info") ?: JSONObject()
                episodes = parsedEpisodes
                season = episodes.firstOrNull()?.season ?: 1
                // Enrich asynchronously with Nook+ TMDB public metadata (24h cached: synopsis, cast, trailers, backdrop).
                task {
                    try {
                        val result = api("resolve", json("kind" to item.kind, "title" to item.name, "year" to item.year))
                        if (ticket == generation && detail?.key == item.key) {
                            val match = result.optJSONObject("match")
                            if (match != null) {
                                metadata = mergeMetadata(metadata, match)
                                withContext(Dispatchers.IO) {
                                    if (host.provider != null && host.provider.selected >= 0) {
                                        runCatching {
                                            host.provider.database().enrich(
                                                host.provider.indexOwner(),
                                                item.kind,
                                                item.id,
                                                match,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
                if (item.kind == "movie" || parsedEpisodes.isNotEmpty()) {
                    val previewItem = if (item.kind == "series") parsedEpisodes.first() else item
                    previewJob =
                        scope.launch {
                            delay(3000)
                            if (
                                ticket == generation &&
                                    player == null &&
                                    detail?.key == item.key &&
                                    route == "detail" &&
                                    previewRect.length() > 0
                            ) {
                                try {
                                    playbackMutex.runLocked {
                                        if (
                                            ticket != generation ||
                                                player != null ||
                                                detail?.key != item.key ||
                                                route != "detail"
                                        )
                                            return@runLocked
                                        val result =
                                            call(
                                                "preview-start",
                                                json(
                                                    "id" to previewItem.id,
                                                    "kind" to previewItem.kind,
                                                    "seriesId" to previewItem.seriesId,
                                                    "profileId" to prefs.optString("profileId"),
                                                    "position" to 600,
                                                    "extension" to previewItem.extension,
                                                    "rect" to previewRect,
                                                ),
                                            )
                                                as? JSONObject
                                        if (ticket == generation && detail?.key == item.key && route == "detail") {
                                            previewSession = result?.optLong("sessionId") ?: -1
                                        }
                                    }
                                } catch (_: Exception) {}
                            }
                        }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (ticket == generation) {
                    detailError = e.message?.takeUnless { it.contains("://") } ?: "No se pudo cargar la ficha. Reintenta."
                }
            } finally {
                if (ticket == generation) detailLoading = false
            }
        }
    }

    suspend fun api(path: String, payload: JSONObject): JSONObject =
        withContext(Dispatchers.IO) { host.provider.metadata(path, payload) }

    suspend fun stopPreview() {
        previewJob?.cancel()
        previewJob = null
        livePreviewEpgJob?.cancel()
        livePreviewEpgJob = null
        previewSession = -1
        previewVisible = false
        livePreviewState = "idle"
        playbackMutex.runLocked { call("preview-stop") }
    }

    fun rect(): JSONObject {
        val rootW = host.root.width.coerceAtLeast(1)
        val rootH = host.root.height.coerceAtLeast(1)
        return if (miniPlayer && !pictureInPicture) {
            val density = host.resources.displayMetrics.density
            val isLandscape = rootW > rootH
            val targetW =
                if (isLandscape) (rootW * 0.36).toInt().coerceAtMost((rootH * 0.45 * 16 / 9).toInt())
                else (rootW * 0.56).toInt()
            val miniW = targetW.coerceAtLeast((160 * density).toInt()).coerceAtMost(rootW - (24 * density).toInt())
            val miniH = (miniW * 9 / 16).coerceAtLeast((90 * density).toInt())
            val marginEnd = (14 * density).toInt()
            val marginBottom = (if (isLandscape) 20 else 96).let { (it * density).toInt() }
            json(
                "x" to (rootW - miniW - marginEnd).coerceAtLeast(0),
                "y" to (rootH - miniH - marginBottom).coerceAtLeast(0),
                "width" to miniW,
                "height" to miniH,
                "viewportWidth" to rootW,
                "viewportHeight" to rootH,
            )
        } else if (guestMode && !guestFullscreen && !pictureInPicture && guestVideoRect.length() > 0)
            JSONObject(guestVideoRect.toString())
                .put("viewportWidth", rootW)
                .put("viewportHeight", rootH)
        else
            json(
                "x" to 0,
                "y" to 0,
                "width" to rootW,
                "height" to rootH,
                "viewportWidth" to rootW,
                "viewportHeight" to rootH,
            )
    }

    fun layoutGuestVideo(x: Float, y: Float, width: Float, height: Float) {
        if (!guestMode || width < 1 || height < 1) return
        val next = json("x" to x, "y" to y, "width" to width, "height" to height)
        if (next.toString() == guestVideoRect.toString()) return
        guestVideoRect = next
        if (player != null) task { call("native-layout", rect()) }
    }

    fun play(item: TvItem, fromStart: Boolean = false, fromRandom: Boolean = false) {
        if (item.sourceType == "sports") {
            playSportsItem(item)
            return
        }
        miniPlayer = false
        if (blocked(item)) {
            modalData = item.data()
            modal = "unlock"
            return
        }
        task {
            randomSession = fromRandom
            requireCatalog(item.kind)
            val resolvedItem =
                if (item.kind == "live" && !guestMode) {
                    val rows = runCatching { liveSources(item) }.getOrDefault(emptyList())
                    if (rows.isNotEmpty()) {
                        if (fixture == null || signals.none { it.id == item.id }) signals = rows
                        rows.find { it.id == item.id } ?: rows.first()
                    } else {
                        signals = listOf(item)
                        item
                    }
                } else item
            val ticket = ++generation
            nextJob?.cancel()
            nextSeconds = 0
            val promote =
                if (
                    (resolvedItem.kind == "movie" && detail?.key == resolvedItem.key) ||
                        (resolvedItem.kind == "live" && livePreviewItem?.id == resolvedItem.id)
                )
                    previewSession
                else -1
            if (promote >= 0) {
                previewJob?.cancel()
                previewJob = null
                previewSession = -1
                previewVisible = false
                livePreviewState = "idle"
            } else stopPreview()
            if (resolvedItem.kind == "live") rememberLiveChannel(resolvedItem)
            val previous = history().firstOrNull { it.key == resolvedItem.key }
            val resume =
                if (fromStart || previous?.completed == true) 0.0
                else previous?.position ?: resolvedItem.position
            player = resolvedItem
            activeSession = -1
            playbackPosition = resume
            playbackDuration = resolvedItem.duration
            playbackBuffered = 0.0
            playbackState = "connecting"
            playback = json("state" to "connecting")
            chrome = true
            val started =
                try {
                    playbackMutex.runLocked {
                        if (ticket != generation) return@runLocked null
                        call(
                            "native-playback",
                            json(
                                "kind" to resolvedItem.kind,
                                "id" to resolvedItem.id,
                                "item" to resolvedItem.data(),
                                "profileId" to prefs.optString("profileId"),
                                "extension" to resolvedItem.extension,
                                "position" to resume,
                                "promoteSession" to promote,
                                "guest" to guestMode,
                                "rect" to rect(),
                            ),
                        )
                            as? JSONObject
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (ticket == generation) {
                        playbackState = "error"
                        playback =
                            json(
                                "state" to "error",
                                "error" to
                                    (e.message?.takeUnless { it.contains("://") }
                                        ?: "No se pudo abrir el video. Vuelve a intentarlo."),
                            )
                        chrome = true
                    }
                    return@task
                }
            if (ticket != generation) return@task
            activeSession = started?.optLong("sessionId") ?: -1
            if (resolvedItem.episode && episodes.none { it.seriesId == resolvedItem.seriesId }) {
                task {
                    val data =
                        call(
                            "api",
                            json(
                                "action" to "get_series_info",
                                "params" to json("series_id" to resolvedItem.seriesId),
                            ),
                        )
                            as JSONObject
                    val queue =
                        withContext(Dispatchers.Default) { NativeEpisodeCatalog.parse(resolvedItem, data) }
                    if (player?.seriesId == resolvedItem.seriesId) episodes = queue
                }
            }
            activity()
        }
    }

    suspend fun stop() {
        val stoppedLive = player?.takeIf { it.kind == "live" }
        val stoppedVod = player?.takeIf { it.kind != "live" && it.kind != "recording" }
        val stoppedPos = playbackPosition
        val stoppedDur = playbackDuration
        miniPlayer = false
        liveDrawerOpen = false
        seekToast = ""
        ++generation
        nextJob?.cancel()
        nextSeconds = 0
        player = null
        guestFullscreen = false
        activeSession = -1
        playbackPosition = 0.0
        playbackDuration = 0.0
        playbackBuffered = 0.0
        playbackState = "stopped"
        playbackMutex.runLocked { call("stop") }
        host.ui.post { host.restoreOrientation() }
        if (stoppedVod != null && !guestMode && !freeSession && bridge == null && stoppedPos >= 1.0) {
            runCatching {
                val safeDur = if (stoppedDur > 0.0) stoppedDur else (stoppedPos + 120.0)
                val entry =
                    stoppedVod
                        .data()
                        .put("position", stoppedPos)
                        .put("duration", safeDur)
                        .put("completed", false)
                        .put("updated", System.currentTimeMillis())
                withContext(Dispatchers.IO) {
                    host.store.recordProgress(
                        host.store.state.optString("accountKey"),
                        prefs.optString("profileId"),
                        entry,
                    )
                }
            }
        }
        if (stoppedLive != null && stoppedLive.sourceType != "sports") {
            livePreviewItem = stoppedLive
            livePreviewState = "idle"
        }
        if (!guestMode && !freeSession) prefs = withContext(Dispatchers.IO) { host.store.prefs() }
    }

    fun activity() {
        chrome = true
        idleJob?.cancel()
        idleJob =
            scope.launch {
                delay(4000)
                if (modal.isEmpty() && player != null) chrome = false
            }
    }

    fun control(action: String, value: Any? = null) {
        task {
            call("native-control", json("action" to action, "value" to value))
            activity()
        }
    }

    fun event(type: String, data: Any?) {
        if (host.destroyed) return
        val value = data as? JSONObject ?: return
        when (type) {
            "native-status" -> {
                if (player == null) {
                    if (value.optLong("sessionId") == previewSession) {
                        val st = value.optString("state", "connecting")
                        livePreviewState = st
                        previewVisible =
                            st == "playing" &&
                                value.optInt("displayedFrames") > 0 &&
                                !value.optBoolean("resumePending")
                        val currentLive = livePreviewItem
                        if (
                            currentLive != null &&
                                currentLive.kind == "live" &&
                                st == "error" &&
                                value.optInt("attempt") >= 4 &&
                                livePreviewSignals.size > 1
                        ) {
                            val now = System.currentTimeMillis()
                            livePreviewFailed[currentLive.id] = now
                            val next =
                                livePreviewSignals.firstOrNull {
                                    it.id != currentLive.id &&
                                        now - (livePreviewFailed[it.id] ?: 0L) > 180_000L &&
                                        !blocked(it)
                                }
                            if (next != null) {
                                tuneLivePreview(next, specificSignal = true)
                            }
                        }
                    }
                    return
                }
                if (value.optLong("sessionId") != activeSession) return
                val nextPos = value.optDouble("position", playbackPosition).takeIf { it.isFinite() } ?: playbackPosition
                val nextDur = value.optDouble("duration", playbackDuration).takeIf { it.isFinite() } ?: playbackDuration
                val nextBuf = value.optDouble("bufferedSeconds", playbackBuffered).takeIf { it.isFinite() } ?: playbackBuffered
                val nextState = value.optString("state", playbackState)
                playbackPosition = nextPos
                playbackDuration = nextDur
                playbackBuffered = nextBuf
                playbackState = nextState
                val structuralChange =
                    value.has("audioTracks") ||
                        value.has("subtitleTracks") ||
                        nextState != playback.optString("state") ||
                        value.optString("error") != playback.optString("error") ||
                        value.optBoolean("dvr") != playback.optBoolean("dvr") ||
                        value.optBoolean("seekable") != playback.optBoolean("seekable") ||
                        value.optString("renderMode") != playback.optString("renderMode") ||
                        value.optInt("width") != playback.optInt("width") ||
                        value.optInt("height") != playback.optInt("height") ||
                        value.optString("codec") != playback.optString("codec")
                if (structuralChange) {
                    playback =
                        JSONObject(playback.toString()).apply {
                            value.keys().forEach { key -> put(key, value.get(key)) }
                        }
                } else {
                    playback.put("position", nextPos).put("duration", nextDur).put("bufferedSeconds", nextBuf)
                }
                if (player?.kind == "live" && value.optString("state") == "error" && value.optInt("attempt") >= 6 && signals.size > 1) {
                    val now=System.currentTimeMillis();failedLiveSources[player!!.id]=now
                    val next=signals.firstOrNull{it.id!=player!!.id&&now-(failedLiveSources[it.id]?:0)>300000&&!blocked(it)}
                    if(next!=null){notice="Esta señal no respondió. Probando otra señal disponible.";activeSession=-1;play(next);return}
                }
                if (
                    value.optString("state") == "ended" &&
                        player?.episode == true &&
                        nextJob?.isActive != true &&
                        endedSession != activeSession
                ) {
                    endedSession = activeSession
                    val current = player!!
                    val sequential = RandomEpisodePolicy.sequential(current, episodes)
                    if (sequential != null) {
                        val profile = prefs.optString("profileId")
                        task {
                            val pending = sequential.data().put("position", 0).put("completed", false)
                                .put("pendingNext", true).put("updated", System.currentTimeMillis() + 1)
                            if (bridge == null) {
                                withContext(Dispatchers.IO) {
                                    host.store.recordProgress(host.store.state.optString("accountKey"), profile, pending)
                                }
                                if (profile == prefs.optString("profileId"))
                                    prefs = withContext(Dispatchers.IO) { host.store.prefs() }
                                sync()
                            } else if (profile == prefs.optString("profileId")) {
                                val history = listOf(pending) + prefs.optJSONArray("history").objects()
                                    .filterNot { it.optString("id") == sequential.id && it.optString("kind") == "series" }
                                save(json("history" to JSONArray(history)))
                            }
                        }
                    }
                    val next = if(!randomSession&&seriesMix)RandomEpisodePolicy.pick(episodes.filter{it.seriesId==current.seriesId},current.key) else sequential
                    if (prefs.optBoolean("autoplay", true) && (randomSession && episodeMix || next != null)) {
                        val session = activeSession
                        nextSeconds = 5
                        nextJob =
                            scope.launch {
                                for (i in 5 downTo 1) {
                                    nextSeconds = i
                                    delay(1000)
                                }
                                nextSeconds = 0
                                if (activeSession != session || player?.key != current.key)
                                    return@launch
                                if (randomSession && episodeMix) random("series", true)
                                else next?.let { play(it, fromRandom = randomSession) }
                            }
                    }
                }
            }
            "download-status" -> download = value
            "recording-status" ->
                notice = if (value.optBoolean("running")) "Grabando" else "Grabación terminada"
        }
    }

    fun back() {
        if (trailerId.isNotEmpty()) {
            trailerId = ""
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (backInFlight || now - lastBackAt < 500) return
        lastBackAt = now
        backInFlight = true
        task {
            try {
                if (modal.isNotEmpty()) {
                    if (modal == "download-probe") downloadProbing = false
                    modal = ""
                    activity()
                    return@task
                }
                if (liveDrawerOpen) {
                    liveDrawerOpen = false
                    activity()
                    return@task
                }
                if (player != null) {
                    if (!host.television && !miniPlayer && host.pip?.playing() == true) {
                        minimizePlayer()
                        return@task
                    }
                    if (!host.television && miniPlayer) {
                        if (route == "detail") {
                            ++generation
                            stopPreview()
                            detail = null
                            route = "browse"
                        } else if (fixture != null) {
                            fixture = null
                        } else if (guideChannel != null) {
                            guideChannel = null
                        } else if (tab != "home") {
                            navigate("home")
                        } else {
                            host.finish()
                        }
                        return@task
                    }
                    if (guestMode && guestFullscreen) {
                        guestFullscreen = false
                        activity()
                        return@task
                    }
                    stop()
                    return@task
                }
                if (route == "detail") {
                    ++generation
                    stopPreview()
                    detail = null
                    route = "browse"
                    return@task
                }
                if (fixture != null) {
                    fixture = null
                    return@task
                }
                if (guideChannel != null && !host.television) {
                    guideChannel = null
                    return@task
                }
                if (route == "welcome") {
                    route = "profiles"
                    return@task
                }
                if (route == "loading") {
                    startupJob?.cancel()
                    route = "profiles"
                    return@task
                }
                if (route == "profiles") {
                    if (account.length() > 0 && prefs.optBoolean("profileUnlocked", true)) {
                        route = "loading"
                        finishStartup()
                    } else host.finish()
                    return@task
                }
                if (tab != "home") {
                    navigate("home")
                    return@task
                }
                host.finish()
            } finally {
                backInFlight = false
            }
        }
    }

    fun key(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (
            event.keyCode in
                listOf(
                    KeyEvent.KEYCODE_VOLUME_UP,
                    KeyEvent.KEYCODE_VOLUME_DOWN,
                    KeyEvent.KEYCODE_VOLUME_MUTE,
                )
        )
            return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.repeatCount > 0) return true
            back()
            return true
        }
        if (player != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    control("pause", playback.optString("state") != "paused")
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    control("pause", false)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    control("pause", true)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (player?.kind != "live") {
                        val pos = playbackPosition.takeIf { it.isFinite() } ?: 0.0
                        val dur = playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                        val delta = if (event.keyCode == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) 30.0 else -30.0
                        control("seek", (pos + delta).coerceIn(0.0, dur))
                    }
                    return true
                }
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                    val cur = player
                    if (cur?.sourceType == "sports" && signals.size > 1) {
                        val at = signals.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
                        val step = if (event.keyCode == KeyEvent.KEYCODE_CHANNEL_UP) 1 else -1
                        val nextIdx = (at + step + signals.size) % signals.size
                        play(signals[nextIdx])
                    } else if (cur?.kind == "live" && cur.sourceType != "sports") {
                        val list = allowed("live")
                        if (list.isNotEmpty()) {
                            val at = list.indexOfFirst { it.key == cur.key }
                            val step = if (event.keyCode == KeyEvent.KEYCODE_CHANNEL_UP) 1 else -1
                            val nextIndex = if (at < 0) 0 else (at + step + list.size) % list.size
                            play(list[nextIndex])
                        }
                    }
                    return true
                }
            }
            if (!chrome && !liveDrawerOpen && modal.isEmpty()) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (player?.sourceType == "sports") {
                            if (signals.size > 1) {
                                modal = "sports-signals"
                            } else {
                                activity()
                            }
                        } else if (player?.kind == "live") {
                            liveDrawerOpen = true
                            chrome = false
                        } else {
                            val pos = playbackPosition.takeIf { it.isFinite() } ?: 0.0
                            control("seek", (pos - 15.0).coerceAtLeast(0.0))
                            seekToast = "↶ −15 s"
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (player?.kind != "live") {
                            val pos = playbackPosition.takeIf { it.isFinite() } ?: 0.0
                            val dur = playbackDuration.takeIf { it.isFinite() && it > 0.0 } ?: Double.MAX_VALUE
                            control("seek", (pos + 15.0).coerceAtMost(dur))
                            seekToast = "+15 s ↷"
                        } else {
                            activity()
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (player?.kind != "live") {
                            val nextPaused = playbackState != "paused"
                            control("pause", nextPaused)
                            seekToast = if (nextPaused) "⏸ Pausado" else "▶ Reproduciendo"
                        } else {
                            activity()
                        }
                        return true
                    }
                    else -> {
                        activity()
                        return true
                    }
                }
            }
            if (!liveDrawerOpen) activity()
        }
        return false
    }

    var pictureInPicture by mutableStateOf(false)
    var miniPlayer by mutableStateOf(false)

    fun minimizePlayer() {
        if (host.television || player == null) return
        miniPlayer = true
        route = if (freeSession) "free" else if (guestMode) "guest" else "browse"
        chrome = false
        modal = ""
        host.ui.post { host.restoreOrientation() }
        task { call("native-layout", rect()) }
    }

    fun expandPlayer() {
        miniPlayer = false
        activity()
        task { call("native-layout", rect()) }
    }
    fun closeMiniPlayer() { task { stop() } }

    fun pipChanged(value: Boolean) {
        pictureInPicture = value
        chrome = !value
        modal = ""
    }

    fun resume(keepPlayback: Boolean = false) {
        if (route == "boot") return
        if (account.length() > 0 && !freeSession) refreshDaily()
        if (!keepPlayback && !freeSession) {
            player?.let { current ->
                task {
                    val local =
                        withContext(Dispatchers.IO) { host.store.prefs() }
                            .optJSONArray("history")
                            .objects()
                            .map(TvItem::saved)
                            .find { p -> p.key == current.key }
                    play(local ?: current)
                }
            }
        }
    }

    fun pause() {
        previewJob?.cancel()
        previewVisible = false
        previewSession = -1
        if (!pictureInPicture && !miniPlayer) activeSession = -1
    }

    fun close() {
        layoutListener?.let { listener -> runCatching { host.root?.removeOnLayoutChangeListener(listener) } }
        layoutListener = null
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            (backCallback as? android.window.OnBackInvokedCallback)?.let { cb ->
                runCatching { host.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb) }
            }
        }
        backCallback = null
        composedView?.disposeComposition()
        composedView = null
        scope.cancel()
    }

    fun setting(key: String, value: Any) {
        task {
            save(json(key to value))
            if (key == "subtitlesOff") call("subtitle-preference", json("off" to value))
        }
    }

    fun reloadLibrary() {
        task {
            stop()
            modal = ""
            detail = null
            fixture = null
            val loaded = (listOf("live") + catalogs.keys).distinct()
            call("refresh")
            withContext(Dispatchers.IO) { host.provider.bootstrapLive(host) }
            loadCatalog(loaded)
            notice = "Biblioteca recargada"
        }
    }

    fun logout() {
        reloadLibrary()
    }

    fun requireAccount() {
        notice = "Activa tu cuenta para acceder al catálogo completo y a la búsqueda."
        route = "login"
    }

    fun enterGuest() {
        guestMode = false
        route = "browse"
    }

    fun pin(action: String, old: String, next: String = "", targetProfileId: String = "") {
        task {
            if (action == "profile" && !prefs.optBoolean("profileUnlocked", true))
                throw Exception("Desbloquea el perfil primero.")
            if (action == "profile") {
                val id = targetProfileId.ifBlank { prefs.optString("profileId") }
                prefs =
                    call(
                        "profile-pin",
                        json(
                            "id" to id,
                            "oldPin" to old,
                            "newPin" to next,
                        ),
                    )
                        as JSONObject
            } else {
                val p = prefs.optJSONObject("parental") ?: JSONObject()
                prefs =
                    call(
                        "parental-change",
                        json(
                            "profileId" to prefs.optString("profileId"),
                            "pin" to old,
                            "newPin" to next,
                            "enabled" to true,
                            "blockAdult" to p.optBoolean("blockAdult", true),
                            "blockedChannels" to (p.optJSONArray("blockedChannels") ?: JSONArray()),
                            "blockedCategories" to
                                (p.optJSONObject("blockedCategories") ?: JSONObject()),
                        ),
                    )
                        as JSONObject
            }
            modal = ""
            sync()
        }
    }

    fun parentalBlock(item: TvItem?, kind: String = "", category: String = "", pin: String) {
        task {
            val p = prefs.optJSONObject("parental") ?: JSONObject()
            val channels =
                p.optJSONArray("blockedChannels")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }.toMutableSet()
                } ?: mutableSetOf()
            val cats = JSONObject(p.optJSONObject("blockedCategories")?.toString() ?: "{}")
            if (item != null) {
                if (!channels.add(item.id)) channels.remove(item.id)
            }
            if (category.isNotEmpty()) {
                val ids =
                    cats.optJSONArray(kind)?.let { a ->
                        (0 until a.length()).map { a.optString(it) }.toMutableSet()
                    } ?: mutableSetOf()
                if (!ids.add(category)) ids.remove(category)
                cats.put(kind, JSONArray(ids.toList()))
            }
            prefs =
                call(
                    "parental-change",
                    json(
                        "profileId" to prefs.optString("profileId"),
                        "pin" to pin,
                        "enabled" to true,
                        "blockAdult" to p.optBoolean("blockAdult", true),
                        "blockedChannels" to JSONArray(channels.toList()),
                        "blockedCategories" to cats,
                    ),
                )
                    as JSONObject
            modal = ""
            sync()
        }
    }

    fun unlock(pin: String) {
        task {
            val item = TvItem.saved(modalData)
            synchronized(allowedMemo) { allowedMemo.clear() }
            call(
                "parental-unlock",
                json(
                    "kind" to item.kind,
                    "id" to item.id,
                    "seriesId" to item.seriesId,
                    "episode" to item.episode,
                    "pin" to pin,
                ),
            )
            modal = ""
            open(item)
        }
    }

    fun randomSeriesPool(): List<TvItem> {
        val favs = favorites("series")
        val catalog = allowed("series").take(48)
        val seenKeys = HashSet<String>()
        val out = ArrayList<TvItem>(favs.size + catalog.size)
        for (item in favs + catalog) {
            val parsed = SeriesSeasonGrouping.parse(item.name)
            val dedupeKey = parsed.key.ifEmpty { item.id }
            if (seenKeys.add(dedupeKey)) {
                out.add(if (parsed.baseTitle.length >= 2) item.copy(name = parsed.baseTitle) else item)
            }
        }
        return out
    }

    fun randomSeries(): List<TvItem> {
        val pool = randomSeriesPool()
        return if (randomSelectionEdited) {
            pool.filter { it.id in randomSeriesIds }
        } else {
            favorites("series").ifEmpty { pool }
        }
    }

    fun toggleRandomSeries(item: TvItem) {
        if (!randomSelectionEdited) {
            randomSeriesIds = randomSeries().map { it.id }.toSet()
        }
        randomSelectionEdited = true
        randomSeriesIds =
            if (item.id in randomSeriesIds) randomSeriesIds - item.id else randomSeriesIds + item.id
    }

    fun toggleRandomMix() {
        if (randomSession) randomMix = !randomMix else seriesMix = !seriesMix
        nextJob?.cancel()
        nextSeconds = 0
        endedSession = -1
        notice =
            if (episodeMix) "Modo aleatorio activado"
            else "Modo aleatorio desactivado"
        activity()
    }

    fun playRandomEpisodeOfSeries(targetSeries: TvItem? = null) {
        val current = player
        val seriesRef =
            targetSeries
                ?: detail?.takeIf { it.kind == "series" }
                ?: current?.takeIf { it.episode }?.let {
                    TvItem("series", it.seriesId.ifBlank { it.id }, it.name, poster = it.poster)
                }
        val currentSeriesId = seriesRef?.id.orEmpty()
        val sameSeriesEps =
            if (currentSeriesId.isNotEmpty()) {
                episodes.filter { it.seriesId.isBlank() || it.seriesId == currentSeriesId }
            } else episodes
        if (sameSeriesEps.size > 1) {
            val chosen = RandomEpisodePolicy.pick(sameSeriesEps, current?.key)
            if (chosen != null) {
                notice = "Capítulo al azar: T${chosen.season} · E${chosen.number}"
                play(chosen, fromRandom = randomSession)
                return
            }
        }
        if (seriesRef == null || currentSeriesId.isEmpty()) {
            random("series")
            return
        }
        task {
            notice = "Buscando capítulo al azar…"
            val data =
                call(
                    "api",
                    json(
                        "action" to "get_series_info",
                        "params" to json("series_id" to currentSeriesId),
                    ),
                ) as JSONObject
            val loaded = withContext(Dispatchers.Default) { NativeEpisodeCatalog.parse(seriesRef, data) }
            if (loaded.isEmpty()) {
                notice = "Esta serie no tiene capítulos disponibles"
                return@task
            }
            episodes = loaded
            val chosen = RandomEpisodePolicy.pick(loaded, current?.key) ?: loaded.random()
            notice = "Capítulo al azar: T${chosen.season} · E${chosen.number}"
            play(chosen, fromRandom = randomSession)
        }
    }

    fun random(kind: String, continueSession: Boolean = false) {
        if (kind != "series") {
            val items = favorites(kind).ifEmpty { allowed(kind).take(40) }
            if (items.isEmpty()) {
                notice = "Aún no hay contenido disponible para elegir al azar"
                return
            }
            play(items.random())
            return
        }
        task {
            if (favorites("series").isEmpty() && catalogs["series"].isNullOrEmpty()) {
                ensureCatalog("series")
            }
            val chosenPool = randomSeries()
            if (chosenPool.isEmpty()) {
                notice =
                    if (randomSelectionEdited) "Selecciona al menos una serie para mezclar"
                    else "Aún no hay series cargadas. Espera un momento e intenta de nuevo."
                return@task
            }
            val profile = prefs.optString("profileId")
            val previous = if (continueSession) player else null
            if (!continueSession) notice = "Eligiendo capítulo al azar…"
            val attempts = chosenPool.shuffled().take(6)
            for (candidate in attempts) {
                try {
                    val data =
                        call(
                            "api",
                            json(
                                "action" to "get_series_info",
                                "params" to json("series_id" to candidate.id),
                            ),
                        ) as JSONObject
                    val all =
                        withContext(Dispatchers.Default) { NativeEpisodeCatalog.parse(candidate, data) }
                    if (
                        profile != prefs.optString("profileId") ||
                            (continueSession && player?.key != previous?.key)
                    ) {
                        return@task
                    }
                    val picked = RandomEpisodePolicy.pick(all, previous?.key)
                    if (picked != null) {
                        episodes = all
                        notice = "${candidate.name} · T${picked.season} · E${picked.number}"
                        play(picked, fromRandom = true)
                        return@task
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Try next series candidate automatically if one series fails to resolve.
                }
            }
            notice = "No se encontraron capítulos disponibles en las series seleccionadas"
        }
    }

    fun openGuide(item: TvItem?) {
        guideChannel = item
        programs = emptyList()
        if (item != null)
            task {
                val channel = item.key
                val d =
                    call(
                        "api",
                        json(
                            "action" to "get_short_epg",
                            "params" to json("stream_id" to item.id, "limit" to 30),
                        ),
                    )
                        as JSONObject
                if (guideChannel?.key == channel)
                    programs =
                        d.optJSONArray("epg_listings").objects().map {
                            JSONObject(it.toString())
                                .put("title", decodeEPG(it.optString("title")))
                                .put("description", decodeEPG(it.optString("description")))
                        }
            }
    }

    fun decodeEPG(s: String) =
        try {
            String(android.util.Base64.decode(s, android.util.Base64.DEFAULT), Charsets.UTF_8)
                .takeIf { !it.contains('\uFFFD') && it.none { c -> c.code < 9 } } ?: s
        } catch (_: Exception) {
            s
        }

    suspend fun reloadRecords() {
        records =
            (call("recordings") as JSONArray).objects().filter {
                it.optString("profileId", prefs.optString("profileId")) ==
                    prefs.optString("profileId")
            }
    }

    fun recording(action: String, job: JSONObject) {
        val jobId = job.optString("id")
        if (jobId.isBlank()) return
        task {
            if (action == "delete") {
                call("record-delete", json("id" to jobId))
                reloadRecords()
            } else {
                val ticket = ++generation
                nextJob?.cancel()
                nextSeconds = 0
                miniPlayer = false
                stopPreview()
                val recItem = TvItem("recording", jobId, job.optString("name", "Grabación"))
                player = recItem
                activeSession = -1
                playbackPosition = 0.0
                playbackDuration = 0.0
                playbackBuffered = 0.0
                playbackState = "connecting"
                playback = json("state" to "connecting")
                chrome = true
                try {
                    val started =
                        playbackMutex.runLocked {
                            if (ticket != generation) return@runLocked null
                            call("record-open", json("id" to jobId, "rect" to rect())) as? JSONObject
                        }
                    if (ticket != generation) return@task
                    activeSession = started?.optLong("sessionId") ?: -1
                    activity()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (ticket == generation) {
                        player = null
                        playbackState = "error"
                    }
                    throw e
                }
            }
        }
    }

    private var downloadProbing = false

    fun probeDownload(item: TvItem) {
        if (downloadProbing) return
        downloadProbing = true
        modal = "download-probe"
        task {
            try {
                requireCatalog(item.kind)
                val quoted = call("download-probe", json("item" to item.data())) as JSONObject
                if (modal == "download-probe") {
                    modalData = quoted
                    modal = "download"
                }
            } finally {
                downloadProbing = false
                if (modal == "download-probe") modal = ""
            }
        }
    }

    fun startDownload(quality: String, size: Double) {
        task {
            val data = modalData
            modal = ""
            download =
                call(
                    "download-start",
                    json(
                        "token" to data.getString("token"),
                        "quality" to quality,
                        "targetMB" to size,
                    ),
                )
                    as JSONObject
        }
    }

    fun record(minutes: Int) {
        player?.let {
            task {
                modal = ""
                val safePos = playbackPosition.takeIf { p -> p.isFinite() && p >= 0.0 } ?: 0.0
                val result =
                    call(
                        "record-start",
                        json(
                            "item" to it.data(),
                            "minutes" to minutes,
                            "position" to safePos,
                        ),
                    )
                notice =
                    if ((result as? JSONObject)?.optBoolean("canceled") == true)
                        "Grabación cancelada"
                    else "Grabación iniciada en el destino elegido"
            }
        }
    }

    fun schedule(start: Long, minutes: Int, quality: String, size: Double, title: String) {
        val item = guideChannel ?: signals.firstOrNull()
        if (item == null) {
            notice = "Selecciona primero un canal disponible para programar la grabación."
            modal = ""
            return
        }
        task {
            call(
                "record-schedule",
                json(
                    "profileId" to prefs.optString("profileId"),
                    "item" to item.data(),
                    "name" to title,
                    "start" to start,
                    "end" to start + minutes * 60000L,
                    "quality" to quality,
                    "targetMB" to size,
                ),
            )
            modal = ""
            notice = "Grabación programada"
        }
    }

    fun trailer(url: String) {
        task {
            stopPreview()
            trailerId = TrailerEmbed.videoId(url)
        }
    }

    suspend fun loadFootball() {
        football = emptyList()
    }

    fun associated(f: JSONObject): List<TvItem> {
        val league = f.optJSONObject("league")?.optInt("id") ?: 0
        val p = prefs.optJSONObject("football") ?: JSONObject()
        val manual =
            (p.optJSONObject("leagueMappings")?.optJSONArray(league.toString()) ?: JSONArray())
                .let { a -> (0 until a.length()).map { a.optString(it) } }
        val single = p.optJSONObject("mappings")?.optString(f.optString("id"))
        return allowed("live")
            .filter { it.id == single || it.id in manual }
            .distinctBy { it.id }
            .filter { item ->
                val discarded = p.optJSONArray("discarded") ?: JSONArray()
                (0 until discarded.length()).none {
                    discarded.optString(it) == "${f.optString("id")}:${item.id}"
                }
            }
    }

    fun openFixture(f: JSONObject) {
        fixture = f
        signals = associated(f).take(2)
        footballDetail = JSONObject()
        standings = JSONObject()
        if (f.optBoolean("agenda")) return
        task {
            try {
                val d = api("football/detail", json("id" to f.optLong("id")))
                if (fixture?.optLong("id") == f.optLong("id")) footballDetail = d
            } catch (_: Exception) {}
        }
    }

    suspend fun loadPPV() {
        val ids =
            categories["live"]
                .orEmpty()
                .filter {
                    Regex("ppv|pay per view|eventos|events", RegexOption.IGNORE_CASE)
                        .containsMatchIn(it.optString("category_name"))
                }
                .map { it.optString("category_id") }
                .toSet()
        val channels = allowed("live").filter { it.category in ids }
        val verified =
            withContext(Dispatchers.IO) {
                channels.take(35).filter { channel ->
                    try {
                        val epg =
                            host.provider.api(
                                "get_short_epg",
                                json("stream_id" to channel.id, "limit" to "10"),
                            ) as JSONObject
                        epg.optJSONArray("epg_listings").objects().any { program ->
                            val start = program.optLong("start_timestamp") * 1000
                            start > 0 &&
                                DownloadPolicy.day() ==
                                    java.text
                                        .SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                                        .format(Date(start))
                        }
                    } catch (_: Exception) {
                        false
                    }
                }
            }
        ppv = verified
    }

    suspend fun similarTitles(item: TvItem, metadata: JSONObject): List<TvItem> {
        val titles = metadata.optJSONArray("similar").objects().map { it.optString("title") }
        if (titles.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val available = allowed(item.kind)
            val names = titles.map(::normalized).toSet()
            available
                .asSequence()
                .filter { it.key != item.key && it.searchName in names }
                .take(20)
                .toList()
        }
    }

    fun hero(item: TvItem) {
        if (bridge != null || item.kind == "live" || heroMetadata.containsKey(item.key)) return
        task {
            try {
                val match =
                    api("resolve", json("kind" to item.kind, "title" to item.name, "year" to item.year))
                        .optJSONObject("match") ?: return@task
                heroMetadata =
                    (heroMetadata + mapOf(item.key to match))
                        .entries
                        .toList()
                        .takeLast(16)
                        .associate { it.toPair() }
            } catch (_: Exception) {}
        }
    }

    fun parentalEnabled(enabled: Boolean, pin: String) {
        task {
            val p = prefs.optJSONObject("parental") ?: JSONObject()
            prefs =
                call(
                    "parental-change",
                    json(
                        "profileId" to prefs.optString("profileId"),
                        "pin" to pin,
                        "enabled" to enabled,
                        "blockAdult" to p.optBoolean("blockAdult", true),
                        "blockedChannels" to (p.optJSONArray("blockedChannels") ?: JSONArray()),
                        "blockedCategories" to
                            (p.optJSONObject("blockedCategories") ?: JSONObject()),
                    ),
                )
                    as JSONObject
            modal = ""
            sync()
        }
    }

    fun footballPreference(key: String, value: Any) {
        task {
            val p = JSONObject(prefs.optJSONObject("football")?.toString() ?: "{}")
            p.put(key, value).put("updated", System.currentTimeMillis())
            save(json("football" to p))
        }
    }

    fun followFootball(key: String, item: JSONObject) {
        val current = prefs.optJSONObject("football")?.optJSONArray(key).objects()
        val id = item.optLong("id")
        footballPreference(
            key,
            JSONArray(
                if (current.any { it.optLong("id") == id })
                    current.filter { it.optLong("id") != id }
                else (current + item).takeLast(50)
            ),
        )
    }

    fun footballStandings() {
        val f = fixture ?: return
        task {
            val l = f.optJSONObject("league") ?: return@task
            val result =
                api(
                    "football/standings",
                    json("id" to l.optLong("id"), "season" to l.optInt("season")),
                )
            if (fixture?.optLong("id") == f.optLong("id")) standings = result
        }
    }

    fun testNetwork() {
        modal = "network"
        networkJob?.cancel()
        diagnostics = "Probando conexión con el servidor XUPER TV…"
        networkJob =
            scope.launch {
                val start = System.currentTimeMillis()
                try {
                    withContext(Dispatchers.IO) {
                        host.provider.portal.call(
                            "getNextColumns",
                            json("columnCode" to "masnew_live", "pageNum" to 1, "pageSize" to 1, "version" to ""),
                        )
                    }
                    diagnostics = "Servidor XUPER TV disponible · ${System.currentTimeMillis() - start} ms"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    diagnostics = e.message ?: "No se pudo conectar con el portal."
                }
            }
    }

    fun mapLeague(channel: TvItem) {
        val f = fixture ?: return
        task {
            val p = JSONObject(prefs.optJSONObject("football")?.toString() ?: "{}")
            if (modalData.optBoolean("fixtureOnly")) {
                val mapping = p.optJSONObject("mappings") ?: JSONObject()
                mapping.put(f.optString("id"), channel.id)
                p.put("mappings", mapping).put("channelMappings",(p.optJSONObject("channelMappings")?:JSONObject()).put(f.optString("id"),liveIdentity(channel))).put("updated", System.currentTimeMillis())
                save(json("football" to p))
                signals = associated(f).take(2)
                modal = ""
                return@task
            }
            val mapping = p.optJSONObject("leagueMappings") ?: JSONObject()
            val id = f.optJSONObject("league")?.optString("id").orEmpty()
            if (id.isBlank()) {
                notice = "Este evento no tiene una liga asociada."
                modal = ""
                return@task
            }
            val list =
                mapping.optJSONArray(id)?.let { a ->
                    (0 until a.length()).map { a.optString(it) }.toMutableSet()
                } ?: mutableSetOf()
            val added = list.add(channel.id)
            if (!added) list.remove(channel.id)
            val canonical = p.optJSONObject("leagueChannelMappings") ?: JSONObject()
            val keys = canonical.optJSONArray(id).let { a -> if (a == null) mutableSetOf<String>() else (0 until a.length()).map { a.optString(it) }.toMutableSet() }
            val key = liveIdentity(channel)
            if (added) keys.add(key) else keys.remove(key)
            canonical.put(id, JSONArray(keys.toList()))
            p.put("leagueChannelMappings", canonical)
            mapping.put(id, JSONArray(list.toList()))
            p.put("leagueMappings", mapping).put("updated", System.currentTimeMillis())
            save(json("football" to p))
            signals = associated(f).take(2)
            modal = ""
        }
    }

    /* =========================== PARTIDOS (GEE SPORTS NATIVE) =========================== */

    fun ensureSportsCatalog(force: Boolean = false, silent: Boolean = false) {
        val fresh = !force && sportsEvents.isNotEmpty() && (System.currentTimeMillis() - sportsLoadedAt) < 30_000L
        if (fresh || sportsLoading) return
        task {
            if (!silent) sportsLoading = true
            if (!silent) sportsError = ""
            try {
                val data = call("sports-catalog", json("force" to force)) as JSONObject
                sportsEvents = data.optJSONArray("events").objects()
                sportsCategories = data.optJSONArray("eventCategories").objects()
                sportsChannelGroups = data.optJSONArray("sportsChannels").objects()
                sportsLoadedAt = System.currentTimeMillis()
                sportsError = ""
                if (data.optBoolean("stale") && !silent) {
                    notice = "Mostrando agenda guardada; actualiza para ver cambios recientes."
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!silent || sportsEvents.isEmpty()) {
                    sportsError =
                        e.message?.takeUnless { it.contains("://") }
                            ?: "No se pudieron cargar los partidos. Reintenta en unos segundos."
                }
            } finally {
                if (!silent) sportsLoading = false
            }
        }
    }

    fun loadSportsChannelGroup(group: JSONObject, force: Boolean = false) {
        task {
            sportsActiveGroup = group
            sportsChannelsLoading = true
            sportsError = ""
            try {
                val arr = call("sports-channels", json("category" to group, "force" to force)) as JSONArray
                sportsChannels = arr.objects()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                sportsChannels = emptyList()
                notice = e.message?.takeUnless { it.contains("://") } ?: "No se pudieron cargar los canales de este grupo."
            } finally {
                sportsChannelsLoading = false
            }
        }
    }

    fun openSportsEvent(event: JSONObject) {
        val eventId = event.optString("id").ifBlank { "ev-${System.currentTimeMillis()}" }
        val title = event.optString("title").ifBlank { event.optString("eventName", "Partido en vivo") }
        val logo = event.optString("eventLogo").ifBlank { event.optString("teamAFlag") }
        task {
            sportsResolvingId = eventId
            try {
                val arr = call("sports-resolve", json("item" to event)) as JSONArray
                val list = arr.objects()
                if (list.isEmpty()) {
                    notice = "Aún no hay señales activas para este partido."
                    return@task
                }
                launchSportsStreams(eventId, title, logo, list, 0)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                notice =
                    e.message?.takeUnless { it.contains("://") }
                        ?: "Aún no hay señales disponibles para este partido."
            } finally {
                if (sportsResolvingId == eventId) sportsResolvingId = ""
            }
        }
    }

    fun openSportsChannel(channel: JSONObject) {
        val chId = channel.optString("id").ifBlank { "sch-${System.currentTimeMillis()}" }
        val title = channel.optString("name").ifBlank { "Canal deportivo" }
        val logo = channel.optString("logo")
        task {
            sportsResolvingId = chId
            try {
                val arr = call("sports-resolve", json("item" to channel)) as JSONArray
                val list = arr.objects()
                if (list.isEmpty()) {
                    notice = "Este canal deportivo no tiene señal activa en este momento."
                    return@task
                }
                launchSportsStreams(chId, title, logo, list, 0)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                notice =
                    e.message?.takeUnless { it.contains("://") }
                        ?: "No se pudo abrir este canal deportivo."
            } finally {
                if (sportsResolvingId == chId) sportsResolvingId = ""
            }
        }
    }

    private fun launchSportsStreams(
        baseId: String,
        title: String,
        logo: String,
        streams: List<JSONObject>,
        startIndex: Int,
    ) {
        sportsStreamMap.clear()
        sportsActiveTitle = title
        sportsActiveStreams = streams
        val signalItems =
            streams.mapIndexed { idx, stream ->
                val sigName = stream.optString("name").ifBlank { "Señal ${idx + 1}" }
                val sigId = "sports:$baseId:$idx"
                sportsStreamMap[sigId] = stream
                TvItem(
                    kind = "live",
                    id = sigId,
                    name = if (streams.size > 1) "$title · $sigName" else title,
                    poster = logo,
                    category = sigName,
                    quality = if (stream.optJSONObject("drm") != null) "HD · DRM" else "HD",
                    sourceType = "sports",
                    sourceId = baseId,
                    originalName = sigName,
                )
            }
        signals = signalItems
        // Prefer first direct stream (instant playback) if startIndex == 0, else honor chosen index
        val directIdx =
            if (startIndex == 0) {
                streams.indexOfFirst { s ->
                    val rawUrl = s.optString("url").trim()
                    val tApi = s.opt("tokenApi")
                    val isEmbed =
                        (tApi is JSONObject && tApi.optString("type").equals("embed", ignoreCase = true)) ||
                            (tApi is String && tApi.contains("\"embed\"", ignoreCase = true))
                    rawUrl.isNotEmpty() && !isEmbed
                }
            } else -1
        val initialIdx = if (directIdx >= 0) directIdx else startIndex.coerceIn(0, signalItems.lastIndex)
        playSportsItem(signalItems[initialIdx], autoFallback = true)
    }

    fun playSportsItem(item: TvItem, autoFallback: Boolean = false) {
        val stream = sportsStreamMap[item.id]
        if (stream == null) {
            notice = "La señal seleccionada expiró. Vuelve a abrir el partido."
            return
        }
        miniPlayer = false
        task {
            val ticket = ++generation
            nextJob?.cancel()
            nextSeconds = 0
            stopPreview()

            val orderedCandidates =
                if (autoFallback && signals.size > 1) {
                    val startAt = signals.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                    (0 until signals.size).map { offset -> signals[(startAt + offset) % signals.size] }
                } else {
                    listOf(item)
                }

            var lastError = "No se pudo abrir esta señal. Prueba otra opción disponible."
            for ((attemptIdx, candidate) in orderedCandidates.withIndex()) {
                if (ticket != generation) return@task
                val candStream = sportsStreamMap[candidate.id] ?: continue
                player = candidate
                activeSession = -1
                playbackPosition = 0.0
                playbackDuration = 0.0
                playbackBuffered = 0.0
                playbackState = "connecting"
                playback = json("state" to "connecting")
                chrome = true
                modal = ""
                if (attemptIdx > 0) {
                    notice = "Probando señal ${attemptIdx + 1}/${orderedCandidates.size}: ${candidate.originalName.ifBlank { candidate.category }}"
                }
                val started =
                    try {
                        playbackMutex.runLocked {
                            if (ticket != generation) return@runLocked null
                            call(
                                "sports-play",
                                json(
                                    "stream" to candStream,
                                    "item" to candidate.data(),
                                    "profileId" to prefs.optString("profileId"),
                                    "rect" to rect(),
                                ),
                            ) as? JSONObject
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        lastError =
                            e.message?.takeUnless { it.contains("://") }
                                ?: "No se pudo abrir esta señal. Prueba otra opción disponible."
                        null
                    }
                if (ticket != generation) return@task
                if (started != null) {
                    activeSession = started.optLong("sessionId", -1L)
                    activity()
                    return@task
                }
            }
            if (ticket == generation) {
                playbackState = "error"
                playback = json("state" to "error", "error" to lastError)
                chrome = true
            }
        }
    }
}

private suspend fun <T> kotlinx.coroutines.sync.Mutex.runLocked(block: suspend () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
