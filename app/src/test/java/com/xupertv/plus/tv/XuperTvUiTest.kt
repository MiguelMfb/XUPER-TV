package com.xupertv.plus.tv

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.input.key.Key
import org.json.JSONArray
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** JVM Compose tests: no physical TV, ADB or desktop input. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],application=Application::class,qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class XuperTvUiTest {
    @get:Rule val compose=createComposeRule()
    private lateinit var c:NativeTvController
    @Before fun setup(){
        val host=Robolectric.buildActivity(MainActivity::class.java).get()
        host.store=Store(StoreTest.Memory())
        host.root=android.widget.FrameLayout(RuntimeEnvironment.getApplication())
        c=NativeTvController(host)
        c.prefs=host.store.prefs()
        c.account=XuperPortal().localEntry().getJSONObject("account")
        c.catalogs=mapOf("live" to emptyList(),"movie" to emptyList(),"series" to emptyList())
        c.catalogReady=true
    }
    @After fun cleanup(){c.close();c.host.workers.shutdownNow()}
    private fun render(tab:String="home"){
        c.route="browse";c.tab=tab
        compose.setContent{NativeNookApp(c)}
        compose.mainClock.advanceTimeBy(400)
        ShadowLooper.idleMainLooper(250,TimeUnit.MILLISECONDS)
        compose.waitForIdle()
    }
    @Test fun homeKeepsTheNativeLayoutWithoutLoginOrPayment(){
        c.homeItems=listOf(TvItem("movie","1","Horizontes"))
        render()
        compose.onNodeWithTag("tv-home").assertExists()
        compose.onNodeWithText("Usuario").assertDoesNotExist()
        compose.onNodeWithText("Contraseña").assertDoesNotExist()
        compose.onNodeWithText("Entrar").assertDoesNotExist()
        val preview=System.getProperty("xuper.preview","") ?: ""
        if(preview.isNotBlank()) {
            lateinit var bitmap:android.graphics.Bitmap
            compose.runOnIdle {
                val activity=androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).first()
                val view=activity.window.decorView
                bitmap=android.graphics.Bitmap.createBitmap(view.width,view.height,android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
            }
            java.io.FileOutputStream(preview).use { out -> bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out) }
        }
    }
    @Test fun coldBootOpensTheCachedLibraryWithoutCredentialsOrCloud(){
        val directory=java.io.File(RuntimeEnvironment.getApplication().cacheDir,"boot-fixture-${System.nanoTime()}").apply{mkdirs()}
        c.host.provider=Provider(directory,false)
        val cache=java.io.File(directory,"catalog")
        for(kind in listOf("live","movie","series")){
            val prefix=if(kind=="movie") "vod" else kind
            java.io.File(cache,"xuper-get_${prefix}_categories.json").writeText("[{\"category_id\":\"1\",\"category_name\":\"Biblioteca\"}]")
            val action=if(kind=="series") "get_series" else "get_${prefix}_streams"
            val raw=JSONObject().put(if(kind=="live") "channelCode" else "contentId","fixture_$kind").put("name","Contenido $kind")
            java.io.File(cache,"xuper-$action.json").writeText(NativeCore.mapAssets(kind,JSONArray().put(raw).toString(),"1"))
        }
        c.account=JSONObject()
        compose.setContent{NativeNookApp(c)}
        c.task{c.boot()}
        compose.waitUntil(15000){ShadowLooper.idleMainLooper();c.route=="browse"}
        assertEquals("local",c.account.getString("username"))
        compose.onNodeWithTag("tv-home").assertExists()
        compose.onNodeWithText("Usuario").assertDoesNotExist()
        compose.onNodeWithText("Contraseña").assertDoesNotExist()
    }
    @Test fun continuationGroupsEpisodesUsingTheLocalHistory(){
        c.prefs.put("history",JSONArray().put(TvItem("series","11","Episodio anterior",seriesId="42",episode=true,updated=100).data()).put(TvItem("series","12","Episodio pendiente",seriesId="42",episode=true,updated=200,position=220.0,duration=900.0).data()))
        render()
        assertEquals(listOf("12"),c.history().map{it.id})
        compose.onNodeWithTag("tv-home").performScrollToNode(hasText("Continuar viendo"))
        compose.onNodeWithText("Continuar viendo").assertIsDisplayed()
    }
    @Test fun largeCatalogCreatesOnlyVisibleCards(){
        c.catalogs=c.catalogs+("movie" to (1..10000).map{TvItem("movie",it.toString(),"Título $it")})
        render("movie")
        assertTrue(compose.onAllNodesWithTag("catalog-tile").fetchSemanticsNodes().size in 1..40)
    }
    @Test fun remoteFocusReturnsToTheSelectedCatalogCard(){
        c.catalogs=c.catalogs+("movie" to (1..30).map{TvItem("movie",it.toString(),"Título $it")})
        c.returningFocus["movie"]="movie:15"
        render("movie")
        compose.onNodeWithText("Título 15").assertIsDisplayed().assertIsFocused()
    }
    @Test fun homeHeadingRemainsBelowTheNavigation(){
        render()
        val navigation=compose.onNodeWithTag("tv-navigation").fetchSemanticsNode().boundsInRoot
        val heading=compose.onNodeWithText("Tu universo").fetchSemanticsNode().boundsInRoot
        assertTrue("El menú tapa el encabezado de Inicio",heading.top>=navigation.bottom)
    }
    @Test fun liveScreenLoadsPackagedTaxonomyAndOffersTheActualStream(){
        val directory=java.io.File(RuntimeEnvironment.getApplication().cacheDir,"live-ui-${System.nanoTime()}").apply{mkdirs()}
        c.host.provider=Provider(directory,false)
        val file=java.io.File(c.host.provider.catalogDir,"fixture.json")
        file.writeText("[{\"stream_id\":\"17\",\"name\":\"WIN Sports COL HD\",\"category_id\":\"9\",\"container_extension\":\"ts\"}]")
        c.host.provider.database().importFile(c.host.provider.indexOwner(),"live",file,null)
        c.categories=mapOf("live" to listOf(JSONObject().put("category_id","9").put("category_name","Deportes Colombia")))
        c.catalogs=c.catalogs+("live" to listOf(TvItem("live","17","WIN Sports COL HD",category="9")))
        render("live")
        compose.onNodeWithTag("live-editorial-tv").assertIsDisplayed()
        compose.waitUntil(10000){compose.onAllNodes(hasText("WIN Sports",substring=true,ignoreCase=true)).fetchSemanticsNodes().isNotEmpty()}
        val rows=kotlinx.coroutines.runBlocking{c.livePage("","","",0)}
        assertEquals("17",rows.items.single().id)
        assertEquals("17",kotlinx.coroutines.runBlocking{c.liveSources(rows.items.single())}.single().id)
    }
    @Test fun rustSearchFindsAccentedTitles(){
        c.catalogs=c.catalogs+("movie" to listOf(TvItem("movie","1","Árbol de la vida"),TvItem("movie","2","Mar abierto")))
        c.searchKind="movie";render("search")
        compose.onNodeWithTag("tv-search-query").performTextInput("arbol")
        compose.mainClock.advanceTimeBy(700)
        ShadowLooper.idleMainLooper(400,TimeUnit.MILLISECONDS)
        compose.waitUntil(5000){compose.onAllNodesWithTag("catalog-tile").fetchSemanticsNodes().size==1}
        compose.onNodeWithText("Árbol de la vida").assertExists()
        compose.onNodeWithText("Mar abierto").assertDoesNotExist()
    }
}
