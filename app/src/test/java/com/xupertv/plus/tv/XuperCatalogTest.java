package com.xupertv.plus.tv;
import java.io.*;
import java.nio.file.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class XuperCatalogTest {
    @Test public void completeCatalogRetainsChannelsFromLaterPagesWhenEarlierPageIsAlreadyKnown()throws Exception {
        XuperCatalog catalog=new XuperCatalog(portal((path,body)->{
            if(path.equals("getNextColumns"))return new JSONObject().put("recommendList",new JSONArray()
                .put(new JSONObject().put("columnId","1").put("name","Todos"))
                .put(new JSONObject().put("columnId","2").put("name","Deportes")));
            long category=body.getLong("columnId");int page=body.getInt("pageNum"),size=body.getInt("pageSize");
            JSONArray rows=new JSONArray();
            if(page==1)for(int i=0;i<size;i++)rows.put(new JSONObject().put("channelCode","shared_"+i).put("name","Compartido "+i));
            if(category==2&&page==2)rows.put(new JSONObject().put("channelCode","only_later").put("name","Canal posterior"));
            return new JSONObject().put("channelList",rows);
        }),Files.createTempDirectory("xuper-overlap").toFile());
        JSONArray result=catalog.list("live",null,true);
        boolean found=false;for(int i=0;i<result.length();i++)if(result.getJSONObject(i).getString("name").equals("Canal posterior"))found=true;
        assertTrue("Se perdió la segunda página de una categoría solapada",found);
    }
    XuperPortal portal(XuperPortal.Transport catalog){return new XuperPortal((path,body)->{
        if(path.equals("v3/snToken"))return new JSONObject().put("snToken","fixture").put("sn","fixture");
        if(path.equals("v8/active"))return new JSONObject().put("userId","fixture").put("userToken","fixture");
        return catalog.post(path,body);
    });}
    @Test public void nativeIdentitySurvivesReopeningTheLocalCatalog()throws Exception {
        File folder=Files.createTempDirectory("xuper-ids").toFile();
        XuperCatalog first=new XuperCatalog(portal((p,b)->new JSONObject()),folder);
        String id=first.remember("94E86BA06F934CBE800870E2A1E327D0");first.saveAliases();
        assertEquals("4690323598811397",id);
        assertEquals("94E86BA06F934CBE800870E2A1E327D0",new XuperCatalog(portal((p,b)->new JSONObject()),folder).raw(id));
    }
    @Test public void cachedCatalogRestoresIdentityMappingsBeforePlayback()throws Exception {
        File folder=Files.createTempDirectory("xuper-recovery").toFile();File source=new File(folder,"cached.json");
        Files.write(source.toPath(),"[{\"stream_id\":\"4690323598811397\",\"xuper_id\":\"94E86BA06F934CBE800870E2A1E327D0\"}]".getBytes("UTF-8"));
        XuperCatalog catalog=new XuperCatalog(portal((p,b)->new JSONObject()),folder);catalog.recover(source);
        assertEquals("94E86BA06F934CBE800870E2A1E327D0",catalog.raw("4690323598811397"));
    }
    @Test public void repeatedProviderPagesStopWithoutDuplicatingChannels()throws Exception {
        int[] pages={0};JSONArray page=new JSONArray();for(int i=0;i<250;i++)page.put(new JSONObject().put("channelCode","channel_"+i).put("name","Canal "+i));
        XuperCatalog catalog=new XuperCatalog(portal((path,body)->{
            if(path.equals("getNextColumns"))return new JSONObject().put("recommendList",new JSONArray().put(new JSONObject().put("columnId","76182").put("name","ChannelList")));
            pages[0]++;return new JSONObject().put("channelList",page);
        }),Files.createTempDirectory("xuper-pages").toFile());
        assertEquals(250,catalog.list("live",null,true).length());
        assertEquals(2,pages[0]);
    }
    @Test public void unavailableCategoryKeepsEarlierAndLaterChannelsAndReportsIncomplete()throws Exception {
        XuperCatalog catalog=new XuperCatalog(portal((path,body)->{
            if(path.equals("getNextColumns"))return new JSONObject().put("recommendList",new JSONArray()
                .put(new JSONObject().put("columnId","1").put("name","Primera"))
                .put(new JSONObject().put("columnId","2").put("name","Fallida"))
                .put(new JSONObject().put("columnId","3").put("name","Última")));
            long column=body.getLong("columnId");if(column==2)throw new IOException("Temporalmente no disponible");
            return new JSONObject().put("channelList",new JSONArray().put(new JSONObject().put("channelCode","raw_"+column).put("name","Canal "+column)));
        }),Files.createTempDirectory("xuper-partial").toFile());
        java.util.List<Integer> published=new java.util.ArrayList<>();
        JSONArray result=catalog.list("live",null,true,rows->published.add(rows.length()));
        assertEquals(2,result.length());assertEquals(java.util.Arrays.asList(1,2),published);assertFalse(catalog.liveComplete);
        assertEquals("Canal 3",result.getJSONObject(1).getString("name"));
    }
}
