package com.xupertv.plus.tv

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[29],application=Application::class)
class LiveSectionRegressionTest {
    @Test fun cleanInstallationHasAQueryableChannelCatalogBeforeAnyNetworkRequest(){
        val context=RuntimeEnvironment.getApplication()
        val directory=java.io.File(context.cacheDir,"bundled-live-${System.nanoTime()}").apply{mkdirs()}
        val provider=Provider(directory,false)
        provider.bootstrapLive(context)
        assertTrue("El primer acceso todavía depende de una descarga",provider.indexedReady("live"))
        val rows=provider.catalogPage("live","","",0,128)
        assertEquals(128,rows.length())
        assertFalse(provider.xuper.raw(rows.getJSONObject(0).getString("id")).isEmpty())
    }
    @Test fun installedAssetsAllowOpeningTheLiveChannelOrganization(){
        val taxonomy=LiveTaxonomy.load(RuntimeEnvironment.getApplication())
        val row=taxonomy.normalize(JSONObject().put("kind","live").put("id","17").put("name","WIN Sports COL HD"),"Deportes Colombia")
        assertEquals("CO",row.getString("countryCode"))
        assertTrue(row.getString("canonicalKey").isNotEmpty())
    }
}
