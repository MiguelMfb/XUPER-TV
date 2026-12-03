package com.xupertv.plus.tv

import android.app.Application
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XuperAuditRegressionTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var c: NativeTvController

    @Before
    fun setup() {
        val host = Robolectric.buildActivity(MainActivity::class.java).get()
        host.store = Store(StoreTest.Memory())
        host.root = android.widget.FrameLayout(RuntimeEnvironment.getApplication())
        c = NativeTvController(host)
        c.prefs = host.store.prefs()
        c.account = XuperPortal().localEntry().getJSONObject("account")
        c.catalogs = mapOf("live" to emptyList(), "movie" to emptyList(), "series" to emptyList())
        c.catalogReady = true
    }

    @After
    fun cleanup() {
        c.close()
        c.host.workers.shutdownNow()
    }

    @Test
    fun buildConfigDoesNotForceGoogleTvOnPhones() {
        assertFalse("GOOGLE_TV must not be hardcoded true", BuildConfig.GOOGLE_TV)
    }

    @Test
    fun helperPoliciesFixYearTitlesSeasonsGenresFlagsAndModalTitles() {
        assertEquals("1917", HomeRecommendations.name("1917"))
        assertEquals("1984", HomeRecommendations.name("1984"))
        assertNotEquals(HomeRecommendations.name("1917"), HomeRecommendations.name("2012"))

        val epData =
            JSONObject()
                .put(
                    "episodes",
                    JSONObject()
                        .put("Temporada 2", JSONArray().put(JSONObject().put("id", "901").put("title", "Cap 1").put("episode_num", 1)))
                )
        val parsed = NativeEpisodeCatalog.parse(TvItem("series", "55", "Serie"), epData)
        assertEquals(1, parsed.size)
        assertEquals(2, parsed[0].season)

        val filter = DiscoveryFilters(genre = "Acción")
        assertTrue(filter.accepts(TvItem("movie", "1", "Peli", genres = "Acción, Aventura")))
        assertTrue(filter.accepts(TvItem("movie", "2", "Peli", genres = "|accion|drama|")))

        assertEquals("INT", xuperFlag("INT"))
        assertEquals("TV", xuperFlag("invalid"))
        assertEquals("Editar perfil", xuperModalTitle("profile-edit"))
        assertEquals("Búfer de reproducción", xuperModalTitle("buffer"))
        assertEquals("Categorías bloqueadas", xuperModalTitle("parental-categories"))
        assertEquals("Licencias y créditos", xuperModalTitle("licenses"))
    }

    @Test
    fun liveCatalogIndexSearchIsCaseInsensitiveAndHandlesPlusAliases() {
        val dir = File(RuntimeEnvironment.getApplication().cacheDir, "live-audit-${System.nanoTime()}").apply { mkdirs() }
        val catalogIndex = CatalogIndex(dir)
        val file = File(dir, "live.json")
        file.writeText("[{\"stream_id\":\"77\",\"name\":\"WIN Sports COL HD\",\"category_id\":\"9\",\"container_extension\":\"ts\"}]")
        catalogIndex.importFile("local:0", "live", file, null)
        val taxonomy = LiveTaxonomy.load(RuntimeEnvironment.getApplication())
        val liveIdx = LiveCatalogIndex(catalogIndex, taxonomy)
        liveIdx.refresh("local:0", mapOf("9" to "Deportes Colombia"))
        val found = liveIdx.page("local:0", "", "", "win sports", 0, 20, JSONObject())
        assertEquals(1, found.length())
        assertEquals("77", found.getJSONObject(0).getString("id"))
        catalogIndex.close()
    }

    @Test
    fun controllerKeyHandlingGuardsNanSeekAndVodChannelKeys() {
        c.player = TvItem("movie", "42", "Película")
        c.playback = JSONObject().put("state", "connecting")
        // Must not throw JSONException on missing position (NaN).
        assertTrue(c.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)))
        // Channel Up on a movie must not replace VOD playback.
        c.catalogs = c.catalogs + ("live" to listOf(TvItem("live", "1", "Canal 1")))
        assertTrue(c.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CHANNEL_UP)))
        assertEquals("movie", c.player?.kind)
        assertEquals("42", c.player?.id)
    }

    @Test
    fun tvSettingsProfilesPlayerAndModalsUseSpanishXuperBranding() {
        c.route = "browse"
        c.tab = "settings"
        compose.setContent { NativeNookApp(c) }
        compose.mainClock.advanceTimeBy(300)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        compose.onNodeWithTag("tv-settings").performScrollToNode(hasText("Acerca de XUPER TV"))
        compose.onNodeWithText("Acerca de XUPER TV").assertExists()
        compose.onNodeWithTag("tv-settings").performScrollToNode(hasText("Recargar biblioteca"))
        compose.onNodeWithText("Recargar biblioteca").assertExists()

        // Verify Player keeps next-episode countdown visible even when HUD is hidden.
        compose.runOnIdle {
            c.player = TvItem("series", "10", "Cap 1", seriesId = "5", episode = true)
            c.chrome = false
            c.nextSeconds = 4
        }
        compose.waitForIdle()
        compose.onNodeWithText("Siguiente episodio en 4s").assertIsDisplayed()

        // Verify Spanish modal title and clean XUPER TV credits.
        compose.runOnIdle {
            c.player = null
            c.nextSeconds = 0
            c.modal = "licenses"
        }
        compose.waitForIdle()
        compose.onNodeWithText("XUPER TV Android · Versión", substring = true).assertIsDisplayed()
    }

    @Test
    fun streamPathEncodingAndProxyRedirectsWorkForSpecialLiveChannelCodes() {
        val encoded = XuperStreams.encodePathSegments("cyx_Canal +23 ☆")
        assertFalse("Path must not contain raw spaces", encoded.contains(" "))
        assertTrue("Path should preserve safe prefix", encoded.startsWith("cyx_Canal%20"))

        val upstream = java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
        val redirectServer = java.net.ServerSocket(0, 4, java.net.InetAddress.getByName("127.0.0.1"))
        val targetUrl = "http://127.0.0.1:${upstream.localPort}/live/final.m3u8"
        val receivedAuth = java.util.concurrent.atomic.AtomicBoolean(false)
        val t1 = Thread {
            try {
                redirectServer.accept().use { s ->
                    val br = java.io.BufferedReader(java.io.InputStreamReader(s.getInputStream()))
                    while (true) {
                        val line = br.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    s.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: $targetUrl\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            } catch (_: Throwable) {}
        }.apply { isDaemon = true; start() }
        val t2 = Thread {
            try {
                upstream.accept().use { s ->
                    val br = java.io.BufferedReader(java.io.InputStreamReader(s.getInputStream()))
                    while (true) {
                        val line = br.readLine() ?: break
                        if (line.contains("Content-License: lic-123")) receivedAuth.set(true)
                        if (line.isEmpty()) break
                    }
                    val body = "#EXTM3U\n#EXTINF:4,\nseg.ts\n".toByteArray()
                    s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    s.getOutputStream().write(body)
                }
            } catch (_: Throwable) {}
        }.apply { isDaemon = true; start() }

        val proxy = XuperMediaProxy()
        try {
            val local = proxy.register("http://127.0.0.1:${redirectServer.localPort}/live/start.m3u8", mapOf("Content-License" to "lic-123"))
            val manifest = java.net.URL(local).openStream().use { String(it.readAllBytes()) }
            assertTrue(manifest.contains("#EXTM3U"))
            assertTrue("Redirected upstream must still receive Content-License", receivedAuth.get())
        } finally {
            proxy.close()
            redirectServer.close()
            upstream.close()
            t1.join(1000)
            t2.join(1000)
        }
    }

    @Test
    fun playerRemoteLeftOpensLiveSideDrawerAndVodSeekSetsToast() {
        c.player = TvItem("live", "99", "Canal Noticias")
        c.chrome = false
        c.liveDrawerOpen = false
        assertTrue(c.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)))
        assertTrue("Left arrow on hidden-HUD Live TV must open side channel drawer", c.liveDrawerOpen)

        c.liveDrawerOpen = false
        c.player = TvItem("movie", "42", "Película")
        c.playbackPosition = 100.0
        c.playbackDuration = 600.0
        c.chrome = false
        assertTrue(c.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)))
        assertEquals("+15 s ↷", c.seekToast)
    }

    @Test
    fun mobileAppRendersHomeSettingsAndModalsWithoutCrash() {
        c.route = "browse"
        c.tab = "home"
        c.homeItems = listOf(TvItem("movie", "1", "Aventura Nocturna", year = 2025, rating = 8.4))
        compose.setContent { NativeMobileApp(c) }
        compose.mainClock.advanceTimeBy(300)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        compose.onNodeWithTag("mobile-home").assertExists()
        compose.onAllNodesWithText("Películas")[0].assertExists()
        compose.onAllNodesWithText("Series")[0].assertExists()

        // Open mobile settings & verify XUPER TV branding.
        compose.runOnIdle { c.tab = "settings" }
        compose.waitForIdle()
        compose.onNodeWithTag("mobile-settings").performScrollToNode(hasText("Acerca de XUPER TV"))
        compose.onNodeWithText("Acerca de XUPER TV").assertExists()

        // Open mobile channels & profile-edit modals (previously crashed/English/missing avatar).
        compose.runOnIdle {
            c.modalData = JSONObject().put("id", "principal").put("name", "Principal").put("avatar", 2)
            c.modal = "profile-edit"
        }
        compose.waitForIdle()
        compose.onNodeWithText("Editar perfil").assertIsDisplayed()
        compose.onNodeWithText("Avatar").assertIsDisplayed()
    }

    @Test
    fun livePreviewPromotionNookMetadataNormalizationAndRecommendationsWork() {
        // 1. Live preview promotion matches same channel & session
        val current = JSONObject().put("kind", "live").put("id", "17").put("profileId", "principal")
        val next = JSONObject().put("kind", "live").put("id", "17").put("profileId", "principal").put("promoteSession", 9L)
        assertTrue(PreviewPromotion.matches(current, next, 9L, true, false))
        assertFalse(PreviewPromotion.matches(current, next, 10L, true, false))

        // 2. NookMetadataClient normalizes titles, picks best match, and parses trailers/cast/plot
        assertEquals("avatar fuego y ceniza", NookMetadataClient.normalizeTitle("Avatar: Fuego y ceniza (2025) 4K LATINO"))
        assertEquals("_VdVwVw0ou0", NookMetadataClient.extractYoutubeKey("https://www.youtube.com/watch?v=_VdVwVw0ou0"))
        val sampleDetail =
            JSONObject()
                .put(
                    "meta",
                    JSONObject()
                        .put("id", 83533)
                        .put("title", "Avatar: Fuego y ceniza")
                        .put("plot", "Sinopsis oficial de Pandora.")
                        .put("backdrop", "https://image.tmdb.org/t/p/w780/backdrop.jpg")
                        .put("director", "James Cameron")
                        .put("cast", JSONArray().put(JSONObject().put("name", "Sam Worthington").put("character", "Jake").put("photo", "")))
                        .put("trailers", JSONArray().put(JSONObject().put("name", "Tráiler").put("key", "_VdVwVw0ou0"))),
                )
        val normalized = NookMetadataClient.normalizeDetail(sampleDetail, "movie")
        assertNotNull(normalized)
        assertEquals("Sinopsis oficial de Pandora.", normalized!!.getString("plot"))
        assertEquals("https://www.youtube.com/watch?v=_VdVwVw0ou0", normalized.getJSONArray("trailers").getJSONObject(0).getString("url"))
        assertEquals(1, normalized.getJSONArray("cast").length())

        // 3. Hybrid Recommendation Engine builds Estrenos + Personalized shelves locally
        val movies =
            listOf(
                TvItem("movie", "1", "Avatar: Fuego y ceniza", category = "10", year = 2025, rating = 8.4),
                TvItem("movie", "2", "Clásico Antiguo", category = "20", year = 1995, rating = 6.2),
            )
        val series = listOf(TvItem("series", "3", "Breaking Bad", category = "30", year = 2008, rating = 9.3))
        val feed =
            HomeRecommendations.buildFeed(
                movies = movies,
                series = series,
                history = emptyList(),
                favorites = listOf(movies.first()),
                tmdbMovieSeed = null,
                tmdbSeriesSeed = null,
                profileId = "principal",
            )
        assertTrue(feed.hero.isNotEmpty())
        assertTrue(feed.shelves.keys.any { it.contains("Estrenos") })
        assertTrue(feed.shelves.keys.any { it.contains("Recomendado") })
    }

    @Test
    fun catalogScreenPlacesCategoriesOnTheRightOfPostersAndGlobalSearchMergesPortalSeries() {
        // 1. Verify Netflix TV Movies screen puts categories rail on the RIGHT of poster tiles
        c.categories =
            mapOf(
                "movie" to
                    listOf(
                        JSONObject().put("category_id", "10").put("category_name", "Acción"),
                        JSONObject().put("category_id", "20").put("category_name", "Comedia"),
                    )
            )
        c.catalogs =
            mapOf(
                "movie" to listOf(TvItem("movie", "1", "Dune: Parte Dos", category = "10", year = 2024, rating = 8.6)),
                "series" to listOf(TvItem("series", "2", "Breaking Bad", category = "30", year = 2008, rating = 9.5)),
                "live" to listOf(TvItem("live", "3", "ESPN HD", category = "40")),
            )
        c.route = "browse"
        c.tab = "movie"
        compose.setContent { NativeNookApp(c) }
        compose.mainClock.advanceTimeBy(300)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        val railBounds = compose.onNodeWithTag("tv-categories-right-rail").getUnclippedBoundsInRoot()
        val tileBounds = compose.onAllNodesWithTag("catalog-tile")[0].getUnclippedBoundsInRoot()
        assertTrue(
            "Right-side category rail (${railBounds.left}) must sit to the right of movie posters (${tileBounds.right})",
            railBounds.left >= tileBounds.right,
        )

        // 2. Verify XuperCatalog.search (v3/searchByName) finds cloud series like Los Simpson & South Park and remembers IDs
        val dir = File(RuntimeEnvironment.getApplication().cacheDir, "xuper-search-${System.nanoTime()}").apply { mkdirs() }
        val portal =
            XuperPortal { path, body ->
                when (path) {
                    "v3/snToken" -> JSONObject().put("snToken", "tok").put("sn", "sn1")
                    "v8/active" -> JSONObject().put("userId", "u1").put("userToken", "ut1")
                    "v3/searchByName" ->
                        JSONObject()
                            .put("totalSize", 2)
                            .put(
                                "searchItemList",
                                JSONArray().put(
                                    JSONObject().put(
                                        "itemList",
                                        JSONArray()
                                            .put(
                                                JSONObject()
                                                    .put("contentId", "SIMPSON_RAW_01")
                                                    .put("name", "Los Simpson")
                                                    .put("programType", "teleplay")
                                                    .put("volumnCount", 35)
                                                    .put("score", "8.7")
                                            )
                                            .put(
                                                JSONObject()
                                                    .put("contentId", "SIMPSON_MOVIE_02")
                                                    .put("name", "Los Simpson: La película")
                                                    .put("programType", "movie")
                                                    .put("score", "7.4")
                                            ),
                                    )
                                ),
                            )
                    else -> JSONObject()
                }
            }
        val xuperCat = XuperCatalog(portal, dir)
        val searchOut = xuperCat.search("simpson", 1, 50)
        val found = searchOut.getJSONArray("items")
        assertEquals(2, found.length())
        assertEquals("series", found.getJSONObject(0).getString("kind"))
        assertEquals("Los Simpson", found.getJSONObject(0).getString("name"))
        assertEquals("movie", found.getJSONObject(1).getString("kind"))
        assertEquals("SIMPSON_RAW_01", xuperCat.raw(found.getJSONObject(0).getString("id")))
    }

    @Test
    fun seriesSeasonGroupingMoreHubAndInAppUpdaterWorkCleanly() {
        // 1. Multi-season series grouping collapses separate season rows into 1 series and preserves all sibling IDs
        val rawSeries =
            JSONArray()
                .put(JSONObject().put("series_id", "101").put("name", "Los Simpson Temporada 2").put("cover", ""))
                .put(JSONObject().put("series_id", "100").put("name", "Los Simpson Temporada 1").put("cover", "https://img/s1.jpg").put("rating", "8.7"))
                .put(JSONObject().put("series_id", "102").put("name", "Los Simpson T35").put("cover", ""))
                .put(JSONObject().put("series_id", "200").put("name", "South Park S01").put("cover", "https://img/sp.jpg"))
                .put(JSONObject().put("series_id", "201").put("name", "South Park Season 26").put("cover", ""))
        val groups = LinkedHashMap<String, MutableSet<String>>()
        val grouped = SeriesSeasonGrouping.groupCatalogSeries(rawSeries, groups)
        assertEquals(2, grouped.length())
        assertEquals("Los Simpson", grouped.getJSONObject(0).getString("name"))
        assertEquals("100", grouped.getJSONObject(0).getString("series_id"))
        assertEquals(setOf("100", "101", "102"), groups["100"])
        assertEquals("South Park", grouped.getJSONObject(1).getString("name"))
        assertEquals(setOf("200", "201"), groups["200"])

        // 2. Full-screen "Más" hub renders cleanly with profile banner and Multi-screen tile
        c.route = "browse"
        c.tab = "more"
        compose.setContent { NativeNookApp(c) }
        compose.mainClock.advanceTimeBy(300)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        compose.waitForIdle()
        compose.onNodeWithTag("tv-more-hub").assertIsDisplayed()
        compose.onNodeWithText("Multipantalla").assertExists()
        compose.onNodeWithText("Actualizaciones").assertDoesNotExist()

        // 4. Verify 2-channel MultiScreenView renders both slots and audio toggle without overlap
        compose.runOnIdle {
            c.multiActive = true
            c.multiSlot0 = TvItem("live", "1", "ESPN")
            c.multiSlot1 = TvItem("live", "2", "WIN Sports")
            c.tab = "multi"
        }
        compose.waitForIdle()
        compose.onNodeWithTag("tv-multiscreen").assertIsDisplayed()
        compose.onNodeWithText("Audio: Pantalla 1").assertExists()
        compose.onNodeWithText("Audio: Pantalla 2").assertExists()

        // 5. Verify Iconic VOD Player does NOT show "Grabar" (only Live TV may record)
        //    and Series Player exposes native icon controls for Next Episode + Random Episode
        compose.runOnIdle {
            c.multiActive = false
            c.tab = "home"
            c.player = TvItem("movie", "42", "Película de prueba")
            c.chrome = true
            c.playbackState = "playing"
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Grabar").assertDoesNotExist()
        compose.onNodeWithContentDescription("Pausar").assertExists()

        val ep1 = TvItem("series", "101", "Episodio 1", seriesId = "50", season = 1, number = 1, episode = true)
        val ep2 = TvItem("series", "102", "Episodio 2", seriesId = "50", season = 1, number = 2, episode = true)
        compose.runOnIdle {
            c.episodes = listOf(ep1, ep2)
            c.player = ep1
            c.chrome = true
            c.playbackState = "playing"
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Siguiente episodio").assertExists()
        compose.onNodeWithContentDescription("Capítulo al azar").assertExists()
        compose.onNodeWithContentDescription("Modo aleatorio: Desactivado").assertExists()
        compose.onNodeWithContentDescription("Episodios").assertExists()
        compose.onNodeWithContentDescription("Grabar").assertDoesNotExist()

        compose.runOnIdle { c.toggleRandomMix() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Modo aleatorio: Activado").assertExists()
    }

    @Test
    fun multiYearSeriesDeduplicateAndRandomSeriesWorksWithoutFavorites() {
        // 1. Multi-year / multi-season / quality-tagged duplicates collapse into 1 clean series per title
        val rows = JSONArray()
            .put(JSONObject().put("series_id", "s1").put("name", "Los Simpson (1989)").put("category_id", "10").put("cover", "https://img/simp1.jpg"))
            .put(JSONObject().put("series_id", "s2").put("name", "Los Simpson (1995)").put("category_id", "11"))
            .put(JSONObject().put("series_id", "s3").put("name", "Los Simpsons Temporada 20 (2008) LATINO").put("category_id", "10"))
            .put(JSONObject().put("series_id", "s4").put("name", "Los Simpson 2022 HD").put("category_id", "12"))
            .put(JSONObject().put("series_id", "sp1").put("name", "South Park (1997)").put("category_id", "10").put("cover", "https://img/sp.jpg"))
            .put(JSONObject().put("series_id", "sp2").put("name", "South Park Temporada 25 (2022)").put("category_id", "10"))
            .put(JSONObject().put("series_id", "y1").put("name", "1899").put("category_id", "15"))
            .put(JSONObject().put("series_id", "y2").put("name", "1923 (2022)").put("category_id", "15"))
        val groups = LinkedHashMap<String, MutableSet<String>>()
        val grouped = SeriesSeasonGrouping.groupCatalogSeries(rows, groups)
        assertEquals(4, grouped.length())
        assertEquals("Los Simpson", grouped.getJSONObject(0).getString("name"))
        assertEquals(4, groups[grouped.getJSONObject(0).getString("series_id")]?.size)
        assertEquals("South Park", grouped.getJSONObject(1).getString("name"))
        assertEquals(2, groups[grouped.getJSONObject(1).getString("series_id")]?.size)
        assertEquals("1899", grouped.getJSONObject(2).getString("name"))
        assertEquals("1923", grouped.getJSONObject(3).getString("name"))

        // 2. Random Series works even when user has ZERO favorites (falls back to deduplicated series catalog)
        c.catalogs = mapOf(
            "series" to listOf(
                TvItem("series", "s1", "Los Simpson (1989)"),
                TvItem("series", "s2", "Los Simpson (1995)"),
                TvItem("series", "sp1", "South Park (1997)"),
            )
        )
        val pool = c.randomSeriesPool()
        assertEquals(2, pool.size)
        assertEquals(2, c.randomSeries().size)
        c.toggleRandomSeries(pool[0])
        assertEquals(1, c.randomSeries().size)
    }

    @Test
    fun partidosTabAppearsAfterInicioAndRendersMatchesAndPlayerSignals() {
        val now = System.currentTimeMillis()
        c.route = "browse"
        c.tab = "sports"
        c.sportsLoadedAt = now
        c.sportsEvents = listOf(
            JSONObject()
                .put("id", "ev-col-arg")
                .put("title", "Colombia vs Argentina")
                .put("eventName", "Eliminatorias Conmebol")
                .put("teamAName", "Colombia")
                .put("teamBName", "Argentina")
                .put("category", "Football")
                .put("categoryLabel", "Fútbol")
                .put("startMs", now - 600_000L)
                .put("endMs", now + 3_600_000L)
                .put("status", "live"),
        )
        c.sportsCategories = listOf(
            JSONObject().put("key", "Football").put("label", "Fútbol").put("count", 1).put("liveCount", 1),
        )
        c.sportsChannelGroups = listOf(
            JSONObject().put("id", "grp-1").put("name", "Canales Liga").put("api", "https://example.com/m3u"),
        )

        compose.setContent { NativeNookApp(c) }
        compose.mainClock.advanceTimeBy(300)
        ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
        compose.waitForIdle()

        // Partidos tab exists in TvNav and screen renders match card cleanly without GeeSports branding
        compose.onNodeWithTag("tv-navigation").assertExists()
        compose.onNodeWithTag("tv-sports-screen").assertExists()
        compose.onNodeWithText("Colombia").assertIsDisplayed()
        compose.onNodeWithText("Argentina").assertIsDisplayed()
        compose.onNodeWithText("1 EN VIVO").assertIsDisplayed()
        compose.onNodeWithText("GeeSports", substring = true, ignoreCase = true).assertDoesNotExist()

        // Sports player HUD shows signal selector and hides IPTV-only channel guide
        compose.runOnIdle {
            val sig1 = TvItem("live", "sports:ev-col-arg:0", "Colombia vs Argentina · ESPN HD", sourceType = "sports", originalName = "ESPN HD")
            val sig2 = TvItem("live", "sports:ev-col-arg:1", "Colombia vs Argentina · Win+", sourceType = "sports", originalName = "Win+", quality = "HD · DRM")
            c.signals = listOf(sig1, sig2)
            c.player = sig1
            c.chrome = true
            c.playbackState = "playing"
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Elegir señal (1/2)").assertExists()
        compose.onNodeWithContentDescription("Guía de canales").assertDoesNotExist()

        // Opening signal modal shows both options
        compose.runOnIdle { c.modal = "sports-signals" }
        compose.waitForIdle()
        compose.onNodeWithText("Seleccionar señal del partido").assertIsDisplayed()
        compose.onNodeWithText("1. ESPN HD").assertIsDisplayed()
        compose.onNodeWithText("2. Win+ · DRM").assertIsDisplayed()
    }
}
