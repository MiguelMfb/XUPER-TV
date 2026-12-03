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
    @Test public void movieCatalogHydratesFullVodIndexAndExpandsAllAndGenres()throws Exception {
        java.util.List<String> searchCalls=new java.util.ArrayList<>();
        XuperCatalog catalog=new XuperCatalog(portal((path,body)->{
            if(path.equals("getNextColumns")){
                String code=body.optString("columnCode");
                if(code.equals("masnew_movies")){
                    return new JSONObject().put("recommendList",new JSONArray()
                        .put(new JSONObject().put("columnId","10").put("name","Acción").put("assetList",new JSONArray()
                            .put(new JSONObject().put("contentId","MOV_SHELF_1").put("name","Shelf Movie").put("programType","movie")))));
                }
                if(code.equals("masnew_free")){
                    return new JSONObject().put("recommendList",new JSONArray()
                        .put(new JSONObject().put("columnId","11").put("name","Gratis").put("assetList",new JSONArray()
                            .put(new JSONObject().put("contentId","MOV_FREE_1").put("name","Free Movie").put("programType","movie")))));
                }
                return new JSONObject().put("recommendList",new JSONArray());
            }
            if(path.equals("v3/searchByName")){
                String val=body.optString("value");
                String flt=body.optString("filter");
                int p=body.optInt("pageNum");
                searchCalls.add(val+":"+flt+":p"+p);
                assertFalse("v3/searchByName must never send empty value on XUPER portal",val.isEmpty());
                JSONArray items=new JSONArray();
                if(p==1){
                    items.put(new JSONObject().put("contentId","MOV_SHARD_"+val+"_1").put("name","Action "+val).put("programType","movie").put("tags","Action, Thriller"));
                    items.put(new JSONObject().put("contentId","MOV_SHARD_"+val+"_2").put("name","Comedy "+val).put("programType","movie").put("tags","Comedy"));
                }else{
                    items.put(new JSONObject().put("contentId","MOV_DEEP_"+val+"_p"+p).put("name","Deep "+val+" "+p).put("programType","movie").put("tags","Drama"));
                }
                return new JSONObject().put("totalSize",23447).put("searchItemList",new JSONArray().put(new JSONObject().put("itemList",items)));
            }
            return new JSONObject();
        }),Files.createTempDirectory("xuper-full-vod").toFile());

        JSONArray initial=catalog.list("movie",null,false);
        assertTrue("Initial movie catalog should hydrate shelf + extra roots + search shards",initial.length()>=12);

        JSONObject allPage1=catalog.expandCategory("movie","","Todas",1);
        assertTrue("Todas expansion should report more pages from full index",allPage1.getBoolean("hasMore"));
        assertEquals(1,allPage1.getJSONArray("items").length());
        assertEquals("Deep a 2",allPage1.getJSONArray("items").getJSONObject(0).getString("name"));

        JSONObject genrePage1=catalog.expandCategory("movie","10","Acción",1);
        assertTrue("Genre expansion should report more pages",genrePage1.getBoolean("hasMore"));
        assertEquals(1,genrePage1.getJSONArray("items").length());
        assertEquals("Action a",genrePage1.getJSONArray("items").getJSONObject(0).getString("name"));
        assertTrue(searchCalls.contains("a:movie:p1"));
        assertTrue(searchCalls.contains("a:movie:p2"));
    }
}
