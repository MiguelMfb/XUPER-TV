package com.xupertv.plus.tv;
import android.app.Activity;
import android.os.*;
import android.graphics.Color;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.content.Context;
import android.net.Uri;
import android.webkit.*;
import android.widget.FrameLayout;
import org.json.*;
import org.videolan.libvlc.*;
import org.videolan.libvlc.util.VLCVideoLayout;
import org.videolan.libvlc.interfaces.IMedia;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager;
import androidx.media3.exoplayer.drm.FrameworkMediaDrm;
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.ui.AspectRatioFrameLayout;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public final class MainActivity extends androidx.activity.ComponentActivity {
    final Handler ui=new Handler(Looper.getMainLooper());final ExecutorService workers=Executors.newFixedThreadPool(6);
    PipController pip;DeviceCapabilityManager capability;int qualityHeight=Integer.MAX_VALUE;RecordingLibrary recordingLibrary;RecordManager recorder;DownloadManager downloads;Provider provider;GeeSportsClient geeSports;Store store;WebView web;FrameLayout root;NativeSlot single;final TreeMap<Integer,NativeSlot> screens=new TreeMap<>();
    NativeTvController nativeTv;AndroidImageCache imageCache;NookSplashView splash; boolean television;android.app.AlertDialog mobileLaunchDialog;boolean mobileLaunchReady=false;final Runnable mobileLaunchTimeout=()->{if(!television&&!mobileLaunchReady&&!this.destroyed)showMobileLaunchError();};
    long serial=0;boolean full=false,destroyed=false,suspended=false,ready=false;int audible=0;
    @Override public void onCreate(Bundle state){super.onCreate(state);television=DevicePlatform.isTelevision(this);try{setRequestedOrientation(television?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER);imageCache=new AndroidImageCache(getCacheDir());capability=new DeviceCapabilityManager(this);provider=new Provider(getFilesDir(),false);geeSports=new GeeSportsClient(getCacheDir(),new SportsEmbedResolver(this));recordingLibrary=new RecordingLibrary(this);workers.execute(recordingLibrary::cleanup);workers.execute(()->LiveDVR.cleanup(getCacheDir()));recorder=RecordManager.attach(this);pip=new PipController(this);downloads=DownloadManager.attach(this);try{store=new Store(this);}catch(Exception e){throw new IllegalStateException("No se pudieron abrir los datos locales.");}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);setContentView(root);immersive();if(!television)root.setOnApplyWindowInsetsListener((view,insets)->{applyTouchInsets(insets);return insets;});
        nativeTv=new NativeTvController(this);nativeTv.mount(root);ready=true;workers.execute(()->CatalogRefreshService.schedule(this));
        }catch(Throwable error){BootDiagnostics.record(this,error);android.util.Log.e("XuperBoot","Initialization: "+error.getClass().getSimpleName());showMobileLaunchError();}
    }
    void showMobileLaunchError(){if(destroyed||isFinishing()||mobileLaunchDialog!=null&&mobileLaunchDialog.isShowing())return;if(splash!=null)splash.dismiss();mobileLaunchDialog=new android.app.AlertDialog.Builder(this).setTitle("No se pudo abrir XUPER TV").setMessage("No se pudo cargar la interfaz. Reintenta; tus perfiles y tu biblioteca local se conservan.").setPositiveButton("Reintentar",(dialog,which)->recreate()).setNeutralButton("Diagnóstico",(dialog,which)->new android.app.AlertDialog.Builder(this).setTitle("Diagnóstico de inicio").setMessage(BootDiagnostics.read(this)).setPositiveButton("Reintentar",(d,w)->recreate()).setNegativeButton("Cerrar",(d,w)->finish()).show()).setNegativeButton("Cerrar",(dialog,which)->finish()).setCancelable(false).create();mobileLaunchDialog.show();}
    void applyTouchInsets(WindowInsets insets){if(television||insets==null||web==null)return;float density=getResources().getDisplayMetrics().density;int top=0,bottom=0;if(Build.VERSION.SDK_INT>=30){android.graphics.Insets cuts=insets.getInsets(WindowInsets.Type.displayCutout());android.graphics.Insets gestures=insets.getInsets(WindowInsets.Type.systemGestures());top=cuts.top;bottom=gestures.bottom;}else if(Build.VERSION.SDK_INT>=28&&insets.getDisplayCutout()!=null)top=insets.getDisplayCutout().getSafeInsetTop();js("document.documentElement.style.setProperty('--xuper-safe-top','"+(top/density)+"px');document.documentElement.style.setProperty('--xuper-safe-bottom','"+(bottom/density)+"px')");}
    boolean virtualDevice(){return Build.FINGERPRINT.contains("generic")||Build.MODEL.contains("sdk_gphone")||Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish");}
    void immersive(){View decor=getWindow().getDecorView();if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);WindowInsetsController c=getWindow().getInsetsController();if(c!=null){c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);c.hide(WindowInsets.Type.systemBars());}}if(Build.VERSION.SDK_INT>=29)getWindow().setNavigationBarContrastEnforced(false);decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);}
    void js(String code){ui.post(()->{if(!destroyed&&web!=null)web.evaluateJavascript(code,null);});}
    void emit(String type,Object data){if(nativeTv!=null){ui.post(()->nativeTv.event(type,data));return;}js("window.__nookEvent?.("+JSONObject.quote(type)+","+(data==null?"null":data.toString())+")");}
    <T>T main(Callable<T> action) throws Exception {if(Looper.myLooper()==Looper.getMainLooper())return action.call();FutureTask<T> task=new FutureTask<>(action);ui.post(task);return task.get(45,TimeUnit.SECONDS);}
    final class Bridge {
        @JavascriptInterface public void request(String id,String action,String json){if(!id.matches("[0-9]+"))return;workers.execute(()->{JSONObject out=new JSONObject();try{Object data=dispatch(action,new JSONObject(json));out.put("ok",true).put("data",data==null?JSONObject.NULL:data);}catch(Throwable e){try{String text=e.getMessage();if(e instanceof ExecutionException&&e.getCause()!=null)text=e.getCause().getMessage();if(text==null||text.contains("http")||text.contains("java."))text="No se pudo completar la operación. Comprueba la conexión o prueba otro servidor.";out.put("ok",false).put("error",text).put("code","ANDROID");}catch(Exception ignored){}}js("window.__nookReply?.("+id+","+out.toString()+")");});}
        @JavascriptInterface public String formFactor(){return television?"tv":getResources().getConfiguration().smallestScreenWidthDp>=600?"tablet":"phone";}
        @JavascriptInterface public void launchState(String status){if(television)return;ui.post(()->{if("ready".equals(status)){mobileLaunchReady=true;ui.removeCallbacks(mobileLaunchTimeout);if(mobileLaunchDialog!=null)mobileLaunchDialog.dismiss();if(splash!=null)splash.dismiss();}else if("error".equals(status))showMobileLaunchError();});}
        @JavascriptInterface public void keyboard(){ui.post(()->((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(web,InputMethodManager.SHOW_IMPLICIT));}
        @JavascriptInterface public void finishApp(){ui.post(()->finish());}
    }
    Object dispatch(String action,JSONObject d) throws Exception {
        if(Arrays.asList("native-playback","preview-start","multi-play").contains(action)&&!d.has("localUri")){
            String kind=action.equals("multi-play")?"live":d.optString("kind","movie");
            if(kind.equals("series")&&!provider.xuper.episodeParents.containsKey(d.getString("id"))){JSONObject item=d.optJSONObject("item");String parent=item==null?d.optString("seriesId"):item.optString("seriesId");if(!parent.isEmpty())provider.api("get_series_info",new JSONObject().put("series_id",parent));}
            provider.stream(kind,d.getString("id"),kind.equals("live")?"ts":d.optString("extension","mp4"));
        }
        switch(action){
            case "pip-enter":return main(()->pip.enter());
            case "recordings":recordingLibrary.cleanup();return recordingLibrary.read();
            case "record-delete":{store.assertProfile(store.profile().getString("id"));JSONObject job=recordingLibrary.find(d.getString("id"));if(!job.optString("profileId",store.profile().getString("id")).equals(store.profile().getString("id")))throw new Exception("Esta grabación pertenece a otro perfil.");recordingLibrary.delete(d.getString("id"));return true;}
            case "record-schedule":{if(Build.VERSION.SDK_INT>=31&&!((android.app.AlarmManager)getSystemService(ALARM_SERVICE)).canScheduleExactAlarms()){main(()->{try{startActivity(new android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+getPackageName())));}catch(android.content.ActivityNotFoundException ignored){}return true;});throw new Exception("Permite Alarmas y recordatorios para XUPER TV y vuelve a programar el programa.");}JSONObject item=provider.content("live",d.getJSONObject("item").getString("id"));store.assertProfile(d.getString("profileId"));store.assertContent(item);d.put("item",item);return recordingLibrary.schedule(d);}
            case "record-open":return main(()->{JSONObject job=recordingLibrary.find(d.getString("id"));if(!job.optString("profileId",store.profile().getString("id")).equals(store.profile().getString("id")))throw new Exception("Esta grabación pertenece a otro perfil.");store.assertProfile(store.profile().getString("id"));JSONObject data=new JSONObject().put("kind","recording").put("id","0").put("localUri",job.getString("uri")).put("position",0).put("rect",d.getJSONObject("rect")).put("item",new JSONObject().put("name",job.optString("name","Grabación")).put("id","0").put("kind","recording"));stopAll();single=new NativeSlot(-1,data);single.start();return single.result();});
            case "capabilities":return capability.describe();
            case "force-low":capability.force(d.optBoolean("value"));return capability.describe();
            case "native-quality":qualityHeight=d.optInt("maxHeight",720);return true;
            case "download-probe":{JSONObject item=d.getJSONObject("item");assertDownload(item);String identity=downloadIdentity(),kind=item.getString("kind"),id=item.getString("id"),extension=item.optString("extension","mp4");JSONObject source=MediaSource.metadata(new JSONObject(),item);if(kind.equals("movie")){JSONObject info=(JSONObject)provider.api("get_vod_info",new JSONObject().put("vod_id",id));source=MediaSource.metadata(info,item);if(info.optJSONObject("movie_data")!=null)extension=info.getJSONObject("movie_data").optString("container_extension",extension);}else{JSONObject info=(JSONObject)provider.api("get_series_info",new JSONObject().put("series_id",item.getString("seriesId")));JSONObject episodes=info.optJSONObject("episodes");JSONObject found=null;if(episodes!=null)for(Iterator<String> keys=episodes.keys();keys.hasNext();){JSONArray list=episodes.optJSONArray(keys.next());if(list!=null)for(int i=0;i<list.length();i++)if(list.getJSONObject(i).optString("id").equals(id))found=list.getJSONObject(i);}if(found==null)throw new Exception("El capítulo no pertenece a esta serie.");source=MediaSource.metadata(found,item);extension=found.optString("container_extension",extension);}if(!identity.equals(downloadIdentity()))throw new Exception("La cuenta o perfil cambió.");return downloads.inspect(item,provider.stream(kind,id,extension),identity,source);}
            case "download-start":{JSONObject item=downloads.quote(d.getString("token"),downloadIdentity()).getJSONObject("item");assertDownload(item);return downloads.start(this,d,()->{assertDownload(item);return null;});}
            case "download-status":return downloads.snapshot();
            case "download-cancel":return downloads.cancel();
            case "sync-state":return store.snapshot();
            case "sync-apply":{JSONObject prefs=store.syncApply(d);if(!store.activeUnlocked())main(()->{stopAll();return true;});return prefs;}
            case "bootstrap":return new JSONObject().put("qa",(getApplicationInfo().flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0).put("deviceId",store.state.getString("deviceId")).put("platform",television?"Android TV":"Android · móvil y tablet").put("formFactor",television?"tv":"touch").put("servers",provider.servers()).put("prefs",store.prefs()).put("saved",store.saved()).put("vlcAvailable",true).put("version",BuildConfig.VERSION_NAME+" · Android").put("versionCode",BuildConfig.VERSION_CODE).put("imageBase",television?"https://nook.local/image?url=":"");
            case "login":return dispatch("restore-session",new JSONObject());
            case "restore-session":{JSONObject result=provider.localEntry();store.bindAccount("local");store.rememberProfileSession(store.profile());return result;}
            case "profile-pin":return store.setPin(d);
            case "parental-change":{store.parentalChange(d);downloads.cancel();recorder.stop();main(()->{stopAll();return true;});return store.prefs();}
            case "parental-verify":store.verifyParental(d.optString("pin"));return true;
            case "parental-check":{JSONObject item=d.optBoolean("episode")?provider.episodeContent(d.getString("id"),d.optString("seriesId")):provider.content(d.getString("kind"),d.getString("id"));return new JSONObject().put("blocked",store.contentBlocked(item));}
            case "parental-unlock":return store.unlockContent(d.optBoolean("episode")?provider.episodeContent(d.getString("id"),d.optString("seriesId")):provider.content(d.getString("kind"),d.getString("id")),d.optString("pin"));
            case "api":return provider.api(d.getString("action"),d.optJSONObject("params")==null?new JSONObject():d.getJSONObject("params"));
            case "portal-search":return provider.searchPortal(d.optString("query"),d.optString("kind","all"),d.optInt("page",1));
            case "category-expand":return provider.expandCategory(d.optString("kind","movie"),d.optString("categoryId"),d.optString("categoryName"),d.optInt("page",1));
            case "test-servers":{JSONArray a=new JSONArray();String u=d.optString("username",provider.username),p=d.optString("password",provider.password);for(int i=0;i<Provider.IDS.length;i++){try{a.put(provider.probe(i,u,p).put("ok",true));}catch(Exception e){a.put(new JSONObject().put("ok",false).put("server",provider.server(i)).put("error","Este servidor no está disponible o no acepta la cuenta."));}}return a;}
            case "switch-server":{main(()->{stopAll();return true;});JSONObject result=provider.login(d.getString("id"),provider.username,provider.password);synchronized(store){store.state.put("lastServer",Provider.IDS[provider.selected]);store.save();}return result;}
            case "preferences":return store.update(d);
            case "profiles":{if(Arrays.asList("select","delete").contains(d.optString("action")))main(()->{stopAll();return true;});return store.profiles(d);}
            case "record-start":{if(downloads.running||downloads.preparing)throw new Exception("Termina la descarga antes de grabar.");JSONObject item=d.getJSONObject("item");store.assertProfile(store.profile().getString("id"));store.assertContent(parentalContent(item.getString("kind"),item.getString("id"),item.optString("seriesId")));int active=main(()->(single==null?0:1)+screens.size());if(active>=3)throw new Exception("Grabar usa una conexión. Cierra una pantalla para respetar el máximo de 3.");return recorder.start(d.getJSONObject("item"),d.getInt("minutes"),d.optDouble("position",0));}
            case "record-stop":recorder.stop();return true;
            case "native-visible":return main(()->{boolean visible=d.optBoolean("visible");ArrayList<NativeSlot> slots=new ArrayList<>(screens.values());if(single!=null)slots.add(single);for(NativeSlot x:slots){if(x.viewport!=null)x.viewport.setVisibility(visible?View.VISIBLE:View.INVISIBLE);if(x.view!=null)x.view.setVisibility(visible?View.VISIBLE:View.INVISIBLE);}return true;});
            case "subtitle-preference":return main(()->{boolean off=d.optBoolean("off");if(off){if(single!=null)single.track(true,-1);for(NativeSlot x:screens.values())x.track(true,-1);}return true;});
            case "refresh":provider.clearCatalog();return true;
            case "logout":downloads.cancel();recorder.stop();main(()->{stopAll();return true;});store.clearCredentials();provider.selected=-1;provider.username="";provider.password="";return true;
            case "stop":return main(()->{stopAll();return true;});
            case "preview-stop":return main(()->{if(single!=null&&single.preview){single.close();single=null;}return true;});
            case "preview-layout":return main(()->{if(single!=null&&single.preview)single.layout(d.getJSONObject("rect"));return true;});
            case "preview-volume":return main(()->{if(single!=null&&single.preview){float v=(float)Math.max(0.0,Math.min(1.0,d.optDouble("volume",1.0)));single.volume=v;single.setVolume(v);return true;}return false;});
            case "preview-start":{JSONObject verified=parentalContent(d.getString("kind"),d.getString("id"),d.optString("seriesId"));return main(()->{store.assertProfile(d.getString("profileId"));store.assertContent(verified);if(single!=null&&single.preview){single.close();single=null;}if(single!=null||!screens.isEmpty()||recorder.running||downloads.running||downloads.preparing)return false;boolean isLive=d.optString("kind").equals("live");d.put("preview",true).put("position",isLive?0:Math.max(0,Math.min(600,d.optDouble("position",600))));single=new NativeSlot(-1,d);try{single.start();return single.result();}catch(Exception e){single.close();single=null;throw e;}});}
            case "native-playback":{JSONObject verified=parentalContent(d.getString("kind"),d.getString("id"),d.getJSONObject("item").optString("seriesId"));return main(()->{store.assertProfile(d.getString("profileId"));store.assertContent(verified);if(single!=null&&single.canPromote(d)){single.promote(d);if(pip!=null)pip.update();return single.result();}stopAll();single=new NativeSlot(-1,d);try{single.start();if(pip!=null)pip.update();return single.result();}catch(Exception e){single.close();single=null;throw e;}});}
            case "native-layout":return main(()->{if(single!=null)single.layout(d);return true;});
            case "native-status":return main(()->single==null?new JSONObject().put("state","stopped"):single.status(true));
            case "native-control":return main(()->{if(single==null)return false;String c=d.getString("action");double v=d.optDouble("value",0);switch(c){case "pause":if(!single.live)single.pause(d.optBoolean("value"));break;case "seek":if(!single.live)single.queueSeek(Math.min(single.duration(),v));break;case "go-live":if(single.exo!=null){single.exo.seekToDefaultPosition();single.pause(false);}else if(single.player!=null&&single.dvrURL!=null){single.queueSeek(Math.max(0,single.duration()-6));single.pause(false);}break;case "volume":return false;case "audio":single.track(false,(int)v);break;case "subtitle":single.track(true,(int)v);break;default:return false;}return true;});
            case "fullscreen":return main(()->{full=!full;immersive();emit("window-mode",new JSONObject().put("fullscreen",full));return full;});
            case "multi-play":return main(()->{store.assertProfile(d.getString("profileId"));store.assertContent(parentalContent("live",d.getString("id"),""));int slot=slot(d);if(single!=null){single.close();single=null;}if((recorder.running?1:0)+(downloads.running?1:0)+screens.size()>=3&&!screens.containsKey(slot))throw new Exception("La descarga o grabación ocupa una conexión; mantén el máximo de 2 pantallas.");d.put("kind","live").put("extension","ts");NativeSlot previous=screens.remove(slot);if(previous!=null)previous.close();if(screens.isEmpty())audible=slot;NativeSlot x=new NativeSlot(slot,d);screens.put(slot,x);try{x.start();audio();return x.result();}catch(Exception e){screens.remove(slot);x.close();throw e;}});
            case "multi-layout":return main(()->{NativeSlot x=screens.get(slot(d));if(x!=null)x.layout(d.getJSONObject("rect"));return true;});
            case "multi-remove":return main(()->{store.assertProfile(d.getString("profileId"));int slot=slot(d);NativeSlot x=screens.remove(slot);if(x!=null)x.close();if(audible==slot&&!screens.isEmpty())audible=screens.firstKey();audio();return true;});
            case "multi-audio":return main(()->{store.assertProfile(d.getString("profileId"));int slot=slot(d);if(!screens.containsKey(slot))throw new Exception("Elige una pantalla activa.");audible=slot;audio();return slot;});
            case "multi-volume":return main(()->{store.assertProfile(d.getString("profileId"));for(NativeSlot x:screens.values()){x.volume=(float)d.optDouble("volume",.8);x.setVolume(x.slot==audible?x.volume:0);}return true;});
            case "multi-status":return main(()->multiStatus());
            case "sports-catalog":return geeSports.loadCatalog(d.optBoolean("force",false));
            case "sports-channels":return geeSports.loadChannels(d.getJSONObject("category"),d.optBoolean("force",false));
            case "sports-resolve":return geeSports.resolveStreams(d.getJSONObject("item"));
            case "sports-play":{
                JSONObject resolvedJson=geeSports.resolveStream(d.getJSONObject("stream"));
                ResolvedSource source=ResolvedSource.sports(resolvedJson);
                JSONObject item=d.getJSONObject("item");
                JSONObject rect=d.getJSONObject("rect");
                String profile=d.optString("profileId",store.profile().optString("id"));
                return main(()->{
                    stopAll();
                    JSONObject input=new JSONObject()
                            .put("kind","live")
                            .put("id",item.optString("id","sports"))
                            .put("item",item)
                            .put("position",0)
                            .put("profileId",profile)
                            .put("rect",rect);
                    single=new NativeSlot(-1,input,source);
                    try{single.start();if(pip!=null)pip.update();return single.result();}
                    catch(Exception e){single.close();single=null;throw e;}
                });
            }
            case "suspend-state":return store.prefs();
            case "window":if(d.optString("action").equals("close"))main(()->{finish();return true;});return true;
            default:throw new Exception("Operación no permitida.");
        }
    }
    int slot(JSONObject d) throws Exception {int s=d.getInt("slot");if(s<0||s>=2)throw new Exception("Máximo 2 pantallas.");return s;}
    String downloadIdentity()throws Exception{return provider.selected+":"+provider.username+":"+store.profile().getString("id");}
    void assertDownload(JSONObject item)throws Exception{String kind=item.optString("kind"),id=item.optString("id");if(provider.selected<0||!id.matches("[0-9]+")||!(kind.equals("movie")||kind.equals("series")&&item.optBoolean("episode")))throw new Exception("Elige una película o un capítulo.");store.assertProfile(store.profile().getString("id"));store.assertContent(parentalContent(kind,id,item.optString("seriesId")));if(recorder.running||recorder.destination!=null&&!recorder.destination.isDone())throw new Exception("Termina la grabación antes de descargar.");if(main(()->(single==null?0:1)+screens.size())>=3)throw new Exception("Descargar usa una conexión. Cierra una pantalla para respetar el máximo de 3.");}
    JSONObject parentalContent(String kind,String id,String seriesId)throws Exception{if(!store.parentalPolicy().optBoolean("enabled"))return new JSONObject();return kind.equals("series")?provider.episodeContent(id,seriesId):provider.content(kind,id);}
    void audio(){for(NativeSlot x:screens.values())x.setVolume(x.slot==audible?x.volume:0);}
    JSONArray multiStatus() throws Exception {JSONArray a=new JSONArray();for(NativeSlot x:screens.values())a.put(x.status(false).put("slot",x.slot).put("audible",x.slot==audible));return a;}
    void toggleOrientation(){if(television)return;int cur=getResources().getConfiguration().orientation;setRequestedOrientation(cur==android.content.res.Configuration.ORIENTATION_LANDSCAPE?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);}
    void restoreOrientation(){if(television)return;setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER);}
    void stopAll(){if(single!=null){single.saveProgress();single.close();single=null;}for(NativeSlot x:screens.values())x.close();screens.clear();polling=false;ui.removeCallbacks(poll);if(pip!=null)pip.update();}
    int ticks=0;boolean polling=false;
    void ensurePolling(){if(destroyed||polling||(single==null&&screens.isEmpty()))return;polling=true;ui.postDelayed(poll,600);}
    final Runnable poll=new Runnable(){public void run(){if(destroyed){polling=false;return;}if(single==null&&screens.isEmpty()){polling=false;return;}try{ticks++;if(single!=null){single.recover();if(ticks%8==0)single.saveProgressAsync();emit("native-status",single.status(ticks%5==0));if(pip!=null&&ticks%3==0)pip.update();}for(NativeSlot x:screens.values())x.recover();if(!screens.isEmpty())emit("multi-status",multiStatus());}catch(Exception ignored){}if(!destroyed&&(single!=null||!screens.isEmpty()))ui.postDelayed(this,600);else polling=false;}};
    // Media3 owns the video surface and codec lifecycle. VLC is a software fallback
    // for codecs unsupported by a TV. The WebView only draws navigation/controls.
    final ExecutorService decoderCleanup=Executors.newFixedThreadPool(2,r->{Thread thread=new Thread(r,"nook-decoder-cleanup");thread.setDaemon(true);return thread;});
    final class NativeSlot {
        final int slot;final JSONObject input;final boolean live;boolean preview;final long session;
        View miniControls;android.widget.ImageView watermark;int bugVideoWidth,bugVideoHeight;float bugPixelRatio=1;
        FrameLayout viewport;ExoPlayer exo;SurfaceView surface;TextureView texture;AspectRatioFrameLayout frame;
        LibVLC engine;MediaPlayer player;Media media;VLCVideoLayout view;
        String state="connecting",backend="media3";long started,lastAt,lastTime,retryAt,healthyAt;
        String decoder="",codec="",lastError="";int bitrate=0;float fps=0;long firstFrameMs=0,bandwidth=0,previewVisibleAt=0;int dropped=0;int attempts=0,buffer,lastFrames=0;float volume;boolean closed=false,firstFrame=false,software=false,textureFallback=false;
        LiveDVR dvr;String dvrURL;boolean dvrAttempted=false,dvrStarting=false,pausedWanted=false;double seekTarget=0;int seekFrames=-1;long tracksAppliedAt=0;
        final ResolvedSource resolved;
        NativeSlot(int slot,JSONObject input)throws Exception{this(slot,input,null);}
        NativeSlot(int slot,JSONObject input,ResolvedSource resolved) throws Exception {this.resolved=resolved;this.slot=slot;this.input=input;preview=input.optBoolean("preview");live=slot>=0||input.optString("kind").equals("live");session=++serial;JSONObject prefs=store.prefs();buffer=Math.max(2000,Math.min(30000,prefs.optInt("bufferMs",10000)));volume=preview?(input.optBoolean("audible",live)?1f:0f):1f;software=!preview&&prefs.optString("renderMode").equals("compatible");}
        String url() throws Exception {if(resolved!=null)return resolved.url;if(dvrURL!=null)return dvrURL;if(input.has("localUri"))return input.getString("localUri");return provider.stream(live?"live":input.optString("kind","movie"),input.getString("id"),live?"ts":input.optString("extension","mp4"));}
        boolean canPromote(JSONObject next){return PreviewPromotion.matches(input,next,session,preview,closed)&&exo!=null&&!software&&!state.equals("error")&&!state.equals("stopped");}
        void promote(JSONObject next)throws Exception{
            preview=false;previewVisibleAt=0;input.put("preview",false);input.put("item",next.getJSONObject("item"));input.put("position",next.optDouble("position",0));
            exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,qualityHeight).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,store.prefs().optBoolean("subtitlesOff",true)).build());
            volume=1f;setVolume(1f);pause(false);if(!live)queueSeek(next.optDouble("position",0));layout(next.getJSONObject("rect"));
        }
        void start() throws Exception {
            releasePlayers();closed=false;state="connecting";started=lastAt=System.currentTimeMillis();lastTime=0;lastFrames=0;firstFrame=false;seekTarget=live?0:input.optDouble("position",0);seekFrames=-1;
            ensurePolling();
            if(software&&(resolved==null||!resolved.hasDrm())){startVLC();return;}
            backend="media3";viewport=new FrameLayout(MainActivity.this);frame=new AspectRatioFrameLayout(MainActivity.this);frame.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);if(!television||preview||slot>=0||textureFallback||input.optBoolean("guest")){texture=new TextureView(MainActivity.this);texture.setFocusable(false);frame.addView(texture,new FrameLayout.LayoutParams(-1,-1));}else{surface=new SurfaceView(MainActivity.this);surface.setFocusable(false);if(Build.VERSION.SDK_INT>=34)surface.setSurfaceLifecycle(SurfaceView.SURFACE_LIFECYCLE_FOLLOWS_ATTACHMENT);frame.addView(surface,new FrameLayout.LayoutParams(-1,-1));}viewport.addView(frame,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));root.addView(viewport,0,new FrameLayout.LayoutParams(1,1));layout(input.getJSONObject("rect"));
            String ua="VLC/3.0.23";
            Map<String,String> extraHeaders=new LinkedHashMap<>();
            if(resolved!=null){
                for(Map.Entry<String,String> entry:resolved.headers.entrySet()){
                    if("user-agent".equalsIgnoreCase(entry.getKey()))ua=entry.getValue();
                    else extraHeaders.put(entry.getKey(),entry.getValue());
                }
            }
            DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setUserAgent(ua).setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15000).setReadTimeoutMs(25000);
            if(!extraHeaders.isEmpty())http.setDefaultRequestProperties(extraHeaders);
            DefaultRenderersFactory renderers=new DefaultRenderersFactory(MainActivity.this).setEnableDecoderFallback(true);
            // A small bounded allocation per screen keeps three streams viable on low-memory TVs.
            DefaultLoadControl load=new DefaultLoadControl.Builder().setBufferDurationsMs(live?buffer:5000,live?Math.max(buffer,15000):20000,live?Math.min(buffer,4000):1000,live?Math.min(buffer,7000):2500).setTargetBufferBytes(capability.bufferBytes()).setPrioritizeTimeOverSizeThresholds(false).build();
            DefaultMediaSourceFactory mediaSourceFactory=new DefaultMediaSourceFactory(http,new androidx.media3.extractor.DefaultExtractorsFactory().setTsExtractorFlags(androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS));
            if(resolved!=null&&"clearkey".equals(resolved.drmScheme)&&(!resolved.drmClearKeys.isEmpty()||!resolved.drmClearKeyJson.isEmpty())){
                String ckJson=!resolved.drmClearKeyJson.isEmpty()?resolved.drmClearKeyJson:GeeSportsClient.buildClearKeyJson(resolved.drmClearKeys);
                LocalMediaDrmCallback drmCallback=new LocalMediaDrmCallback(ckJson.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                DefaultDrmSessionManager drmManager=new DefaultDrmSessionManager.Builder().setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID,FrameworkMediaDrm.DEFAULT_PROVIDER).setMultiSession(true).setPlayClearSamplesWithoutKeys(true).build(drmCallback);
                mediaSourceFactory.setDrmSessionManagerProvider(unused->drmManager);
            }
            exo=new ExoPlayer.Builder(MainActivity.this,renderers).setMediaSourceFactory(mediaSourceFactory).setLoadControl(load).setReleaseTimeoutMs(300).setDetachSurfaceTimeoutMs(300).build();if(texture!=null)exo.setVideoTextureView(texture);else exo.setVideoSurfaceView(surface);
            exo.setTrackSelectionParameters(exo.getTrackSelectionParameters().buildUpon().setMaxVideoSize(Integer.MAX_VALUE,preview?720:qualityHeight).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,(preview||store.prefs().optBoolean("subtitlesOff",true))).build());
            exo.addListener(listenerFor(exo));
            exo.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener(){
 @Override public void onVideoDecoderInitialized(EventTime t,String name,long at,long elapsed){decoder=name;}
 @Override public void onVideoInputFormatChanged(EventTime t,Format f,androidx.media3.exoplayer.DecoderReuseEvaluation reuse){codec=f.sampleMimeType;bitrate=Math.max(0,f.bitrate);fps=Math.max(0,f.frameRate);}
 @Override public void onDroppedVideoFrames(EventTime t,int count,long elapsed){dropped+=count;}
 @Override public void onBandwidthEstimate(EventTime t,int elapsed,long bytes,long estimate){bandwidth=estimate;}
 @Override public void onPlayerError(EventTime t,PlaybackException error){lastError=error.getErrorCodeName();}
 });
            String sourceURL=url();
            boolean isHlsLive=live&&sourceURL.toLowerCase(Locale.ROOT).contains(".m3u8");
            MediaItem sourceItem=isHlsLive?new MediaItem.Builder().setUri(sourceURL).setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8).build():MediaItem.fromUri(sourceURL);
            if(live&&dvrURL!=null){exo.setMediaSource(new androidx.media3.exoplayer.hls.HlsMediaSource.Factory(http).setExtractorFactory(new androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory(androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,true)).createMediaSource(sourceItem));}else {if(resolved!=null){MediaItem.Builder builder=new MediaItem.Builder().setUri(sourceURL);if(resolved.mime!=null&&!resolved.mime.isEmpty())builder.setMimeType(resolved.mime);if(!resolved.drmLicenseUrl.isEmpty()){UUID drmUuid="clearkey".equals(resolved.drmScheme)?C.CLEARKEY_UUID:"playready".equals(resolved.drmScheme)?C.PLAYREADY_UUID:C.WIDEVINE_UUID;MediaItem.DrmConfiguration.Builder drmBuilder=new MediaItem.DrmConfiguration.Builder(drmUuid).setLicenseUri(resolved.drmLicenseUrl).setMultiSession(true);if(!resolved.drmHeaders.isEmpty())drmBuilder.setLicenseRequestHeaders(resolved.drmHeaders);builder.setDrmConfiguration(drmBuilder.build());}java.util.List<MediaItem.SubtitleConfiguration> subs=new java.util.ArrayList<>();for(int n=0;n<resolved.subtitles.length();n++){JSONObject row=resolved.subtitles.getJSONObject(n);subs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(row.getString("url"))).setMimeType(row.optString("format").equals("srt")?androidx.media3.common.MimeTypes.APPLICATION_SUBRIP:androidx.media3.common.MimeTypes.TEXT_VTT).setLanguage(row.optString("language","und")).setLabel(row.optString("label","Subtítulos")).build());}builder.setSubtitleConfigurations(subs);sourceItem=builder.build();}exo.setMediaItem(sourceItem);}if(seekTarget>0)exo.seekTo((long)(seekTarget*1000));exo.prepare();setVolume(slot>=0&&slot!=audible?0:volume);exo.setPlayWhenReady(!pausedWanted);
        }
        Player.Listener listenerFor(final ExoPlayer sourcePlayer){return new Player.Listener(){
                @Override public void onPlaybackStateChanged(int value){if(closed||exo!=sourcePlayer)return;state=value==Player.STATE_ENDED?"ended":value==Player.STATE_BUFFERING?"buffering":value==Player.STATE_READY?(exo.getPlayWhenReady()?"playing":"paused"):"connecting";if(value==Player.STATE_ENDED){seekTarget=0;saveProgress();}}
                @Override public void onIsPlayingChanged(boolean playing){if(closed||exo!=sourcePlayer)return;if(exo.getPlaybackState()==Player.STATE_READY)state=playing?"playing":"paused";}
                @Override public void onRenderedFirstFrame(){if(closed||exo!=sourcePlayer)return;firstFrame=true;firstFrameMs=System.currentTimeMillis()-started;lastAt=System.currentTimeMillis();}
                @Override public void onVideoSizeChanged(VideoSize size){if(closed||exo!=sourcePlayer)return;if(frame!=null&&size.height>0)frame.setAspectRatio((float)size.width*size.pixelWidthHeightRatio/size.height);bugVideoWidth=size.width;bugVideoHeight=size.height;bugPixelRatio=size.pixelWidthHeightRatio;updateWatermark();}
                @Override public void onPlayerError(PlaybackException error){if(closed||exo!=sourcePlayer)return;if(dvrURL!=null&&error.errorCode==PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW&&exo!=null){pausedWanted=false;exo.seekToDefaultPosition();exo.prepare();exo.play();return;}if(!closed)ui.post(()->{if(closed||exo!=sourcePlayer)return;if(live&&(error.errorCode==PlaybackException.ERROR_CODE_DECODER_INIT_FAILED||error.errorCode==PlaybackException.ERROR_CODE_DECODING_FAILED||error.errorCode==PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)){dropDVR();fallback();}else if(live)state="error";else fallback();});}
            };}
        void fallback(){if(closed||software||(resolved!=null&&resolved.hasDrm()))return;if(preview&&!live){close();state="stopped";return;}try{double point=position();if(!live&&point>0)input.put("position",point);software=true;start();emit("playback-fallback",new JSONObject().put("engine","VLC compatible"));}catch(Exception e){state="error";}}
        void startVLC() throws Exception {
            backend="libvlc-android";engine=new LibVLC(MainActivity.this,new ArrayList<>(Arrays.asList("--quiet","--stats","--no-video-title-show","--no-osd","--http-reconnect","--avcodec-hw=any")));
            viewport=new FrameLayout(MainActivity.this);view=new VLCVideoLayout(MainActivity.this);view.setFocusable(false);viewport.addView(view,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));root.addView(viewport,0,new FrameLayout.LayoutParams(1,1));
            media=new Media(engine,android.net.Uri.parse(url()));media.setHWDecoderEnabled(true,false);media.addOption(":network-caching="+(live?buffer:5000));media.addOption(":http-reconnect");media.addOption(":http-user-agent=VLC/3.0.23");if(resolved!=null)for(java.util.Map.Entry<String,String> header:resolved.headers.entrySet()){if(header.getKey().equalsIgnoreCase("User-Agent"))media.addOption(":http-user-agent="+header.getValue());else if(header.getKey().equalsIgnoreCase("Referer"))media.addOption(":http-referrer="+header.getValue());}if(live)media.addOption(":live-caching="+buffer);
            if(preview||store.prefs().optBoolean("subtitlesOff",true))media.addOption(":sub-track=-1");
            player=new MediaPlayer(engine);player.setMedia(media);layout(input.getJSONObject("rect"));player.attachViews(view,null,true,false);
            final MediaPlayer vlcSource=player;
            player.setEventListener(event->{if(closed||player!=vlcSource)return;switch(event.type){case MediaPlayer.Event.Opening:state="connecting";break;case MediaPlayer.Event.Buffering:if(!player.isPlaying())state="buffering";break;case MediaPlayer.Event.Playing:state="playing";break;case MediaPlayer.Event.Paused:state="paused";break;case MediaPlayer.Event.Stopped:if(!state.equals("ended"))state="stopped";break;case MediaPlayer.Event.EndReached:state="ended";seekTarget=0;saveProgress();break;case MediaPlayer.Event.EncounteredError:state="error";break;}});
            setVolume(slot>=0&&slot!=audible?0:volume);player.play();
        }
        void layout(JSONObject r) throws Exception {View target=viewport;View display=web==null?root:web;if(target==null||display.getWidth()==0||display.getHeight()==0)return;double sx=display.getWidth()/r.getDouble("viewportWidth"),sy=display.getHeight()/r.getDouble("viewportHeight");int x=Math.max(0,(int)Math.round(r.getDouble("x")*sx)),y=Math.max(0,(int)Math.round(r.getDouble("y")*sy));int w=Math.max(1,Math.min(display.getWidth()-x,(int)Math.round(r.getDouble("width")*sx))),h=Math.max(1,Math.min(display.getHeight()-y,(int)Math.round(r.getDouble("height")*sy)));boolean mini=!television&&nativeTv!=null&&nativeTv.getMiniPlayer()&&!nativeTv.getPictureInPicture();if(slot<0&&!preview&&!mini&&!input.optBoolean("guest")){x=0;y=0;w=display.getWidth();h=display.getHeight();}FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;target.setLayoutParams(p);target.setElevation(mini?32*getResources().getDisplayMetrics().density:0);updateMiniControls(mini);input.put("rect",r);updateWatermark();if(player!=null){player.getVLCVout().setWindowSize(w,h);player.setAspectRatio(null);player.setScale(0);}}

        void updateMiniControls(boolean mini){
            if(!mini){if(miniControls!=null){viewport.removeView(miniControls);miniControls=null;}return;}
            if(miniControls!=null)return;
            android.widget.LinearLayout bar=new android.widget.LinearLayout(MainActivity.this);bar.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);bar.setBackgroundColor(0xB3070912);
            String[] glyphs={"⤢","⧉","✕"};String[] labels={"Ampliar","Picture in Picture","Cerrar video"};
            float d=getResources().getDisplayMetrics().density;
            int size=(int)(36*d);
            for(int i=0;i<3;i++){final int action=i;if(action==1&&(pip==null||!pip.supported()))continue;android.widget.Button button=new android.widget.Button(MainActivity.this);button.setText(glyphs[i]);button.setTextColor(android.graphics.Color.WHITE);button.setTextSize(14f);button.setPadding(0,0,0,0);button.setBackgroundColor(android.graphics.Color.TRANSPARENT);button.setContentDescription(labels[i]);button.setOnClickListener(v->{if(action==0)nativeTv.expandPlayer();else if(action==1)pip.enter();else nativeTv.closeMiniPlayer();});bar.addView(button,new android.widget.LinearLayout.LayoutParams(size,size));}
            miniControls=bar;viewport.addView(bar,new FrameLayout.LayoutParams(-1,size,Gravity.TOP));
        }
        void updateWatermark(){
            // Clean video surface: no Nook+ watermark overlay in XUPER TV+.
            if(watermark!=null){viewport.removeView(watermark);watermark=null;}
        }
        JSONObject result() throws Exception {return new JSONObject().put("sessionId",session).put("slot",slot).put("bufferMs",buffer).put("engine",backend).put("embedded",true);}
        double position(){return Math.max(0,exo!=null?exo.getCurrentPosition():player!=null?player.getTime():0)/1000.0;}
        double duration(){long value=exo!=null?exo.getDuration():player!=null?player.getLength():0;return Math.max(0,value)/1000.0;}
        void pause(boolean paused){pausedWanted=paused;if(exo!=null)exo.setPlayWhenReady(!paused);if(player!=null){if(paused)player.pause();else player.play();}}
        void setVolume(float value){if(exo!=null)exo.setVolume(value);if(player!=null)player.setVolume((int)(value*100));}
        void queueSeek(double target){if(live)return;seekTarget=Math.max(.001,target);seekFrames=-1;if(exo!=null)exo.seekTo((long)(seekTarget*1000));}
        JSONArray trackList(MediaPlayer.TrackDescription[] list) throws Exception {JSONArray a=new JSONArray();if(list!=null)for(MediaPlayer.TrackDescription t:list)a.put(new JSONObject().put("id",t.id).put("name",t.name));return a;}
        JSONArray exoTracks(int type) throws Exception {JSONArray a=new JSONArray();int id=0;for(Tracks.Group g:exo.getCurrentTracks().getGroups())if(g.getType()==type)for(int n=0;n<g.length;n++){Format f=g.getTrackFormat(n);a.put(new JSONObject().put("id",id++).put("name",f.label!=null?f.label:f.language!=null?f.language:"Pista "+id));}return a;}
        int selectedTrack(int type){int id=0;for(Tracks.Group g:exo.getCurrentTracks().getGroups())if(g.getType()==type)for(int n=0;n<g.length;n++,id++)if(g.isTrackSelected(n))return id;return -1;}
        void track(boolean subtitle,int value){if(player!=null){if(subtitle)player.setSpuTrack(value);else player.setAudioTrack(value);}if(exo!=null){int type=subtitle?C.TRACK_TYPE_TEXT:C.TRACK_TYPE_AUDIO,id=0;TrackSelectionParameters.Builder p=exo.getTrackSelectionParameters().buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,value<0&&subtitle);for(Tracks.Group g:exo.getCurrentTracks().getGroups())if(g.getType()==type)for(int n=0;n<g.length;n++,id++)if(id==value)p.setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(),n));exo.setTrackSelectionParameters(p.build());}}
        JSONObject status(boolean tracks) throws Exception {
            if(state.equals("ended")&&endedProgressAt==0)endedProgressAt=System.currentTimeMillis();
            int pictures=0,decoded=0,lost=0,width=0,height=0,audioFrames=0;
            if(exo!=null){androidx.media3.exoplayer.DecoderCounters counters=exo.getVideoDecoderCounters();if(counters!=null){counters.ensureUpdated();pictures=counters.renderedOutputBufferCount;decoded=counters.queuedInputBufferCount;lost=counters.droppedBufferCount;}VideoSize size=exo.getVideoSize();width=size.width;height=size.height;if(seekTarget>0&&firstFrame&&Math.abs(position()-seekTarget)<3)seekTarget=0;}
            else if(media!=null&&player!=null){IMedia.Stats stats=media.getStats();if(stats!=null){pictures=stats.displayedPictures;decoded=stats.decodedVideo;lost=stats.lostPictures;audioFrames=stats.playedAbuffers;if(seekTarget>0&&player.isPlaying()&&player.isSeekable()&&pictures>2){if(seekFrames<0){seekFrames=pictures;player.setTime((long)(seekTarget*1000));}else if(Math.abs(position()-seekTarget)<3&&pictures>seekFrames+2)seekTarget=0;}}Media.VideoTrack video=player.getCurrentVideoTrack();if(video!=null){width=video.width;height=video.height;bugVideoWidth=width;bugVideoHeight=height;bugPixelRatio=video.sarDen>0?(float)video.sarNum/video.sarDen:1;updateWatermark();}if(pictures>0)firstFrame=true;}
            if(pictures!=lastFrames){lastFrames=pictures;lastAt=System.currentTimeMillis();}lastTime=(long)(position()*1000);
            JSONObject s=result().put("state",retryAt>0?"buffering":state).put("attempt",attempts).put("playing",exo!=null?exo.isPlaying():player!=null&&player.isPlaying()).put("position",position()).put("duration",duration()).put("dvr",live&&dvrURL!=null).put("seekable",(!live||dvrURL!=null)&&(exo!=null?exo.isCurrentMediaItemSeekable():player!=null&&player.isSeekable())).put("elapsedMs",System.currentTimeMillis()-started).put("stalledMs",System.currentTimeMillis()-lastAt).put("renderMode",software?"compatible":"smooth").put("displayedFrames",pictures).put("decodedFrames",decoded).put("playedAudio",audioFrames).put("lostFrames",lost).put("width",width).put("height",height).put("resumePending",seekTarget>0);
            boolean adaptive=false;if(exo!=null)for(Tracks.Group g:exo.getCurrentTracks().getGroups())if(g.getType()==C.TRACK_TYPE_VIDEO&&g.length>1)adaptive=true;
            s.put("adaptive",adaptive).put("codec",codec).put("decoder",decoder).put("fps",fps).put("bitrate",bitrate).put("bandwidth",bandwidth).put("droppedFrames",Math.max(dropped,lost)).put("firstFrameMs",firstFrameMs).put("decoderError",lastError).put("bufferedSeconds",exo!=null?exo.getTotalBufferedDuration()/1000.0:0).put("memoryPressure",capability.pressure());
            if(preview&&!live&&previewVisibleAt==0&&pictures>0&&seekTarget==0&&position()>=599)previewVisibleAt=System.currentTimeMillis();
            if(preview&&!live&&((previewVisibleAt>0&&System.currentTimeMillis()-previewVisibleAt>=30000)||System.currentTimeMillis()-started>90000||capability.pressure()||dropped>25)){close();state="stopped";}
            if(tracks){s.put("audioTracks",exo!=null?exoTracks(C.TRACK_TYPE_AUDIO):trackList(player==null?null:player.getAudioTracks())).put("subtitleTracks",exo!=null?exoTracks(C.TRACK_TYPE_TEXT):trackList(player==null?null:player.getSpuTracks())).put("audioTrack",exo!=null?selectedTrack(C.TRACK_TYPE_AUDIO):player==null?-1:player.getAudioTrack()).put("subtitleTrack",exo!=null?selectedTrack(C.TRACK_TYPE_TEXT):player==null?-1:player.getSpuTrack());}
            if(state.equals("error")&&attempts>=6)s.put("error","No se pudo recuperar la imagen. Prueba otro canal o servidor.");return s;
        }
        volatile boolean refreshingRetry=false;
        void recover() throws Exception {
            if(closed||dvrStarting||refreshingRetry||state.equals("paused")||!live&&state.equals("ended"))return;status(false);long now=System.currentTimeMillis();
            boolean black=live?PlaybackRecoveryPolicy.black(state,firstFrame,now-started,now-lastAt,buffer):state.equals("playing")&&now-lastAt>Math.max(20000,buffer+10000),opening=live?PlaybackRecoveryPolicy.opening(state,now-started,buffer):Arrays.asList("connecting","buffering").contains(state)&&now-started>buffer+35000,failed=state.equals("error");
            if(!live&&(black||opening||failed)&&!software){fallback();return;}
            if(live&&(black||opening||failed)&&attempts<6&&retryAt==0){attempts++;retryAt=now+1500*attempts;}
            if(retryAt>0&&now>=retryAt){
                retryAt=0;buffer=Math.min(30000,buffer+5000);
                if(live){
                    if(dvrURL!=null)dropDVR();
                    textureFallback=true;
                    if(attempts>=2&&!software&&black&&(resolved==null||!resolved.hasDrm()))software=true;
                    final String id=input.optString("id");
                    if(resolved==null&&!input.has("localUri")&&!id.isEmpty()){
                        refreshingRetry=true;state="connecting";
                        workers.execute(()->{
                            try{provider.streams.invalidate("live:"+id);provider.stream("live",id,"ts");}catch(Exception ignored){}
                            ui.post(()->{refreshingRetry=false;if(!closed&&single==NativeSlot.this){try{start();}catch(Exception e){state="error";}}});
                        });
                        return;
                    }
                }
                start();
            }
            if(firstFrame&&now-lastAt<2000){if(healthyAt==0)healthyAt=now;if(now-healthyAt>60000)attempts=0;}else healthyAt=0;
        }
        long endedProgressAt=0;
        JSONObject progressItem()throws Exception{if(preview||resolved!=null||input.has("localUri")||live||seekTarget>0||!input.has("item"))return null;double pos=position(),dur=duration();if(dur<=0){double savedDur=input.getJSONObject("item").optDouble("duration",0);dur=savedDur>0?savedDur:(pos>=1?pos+120:0);}if(dur<=0||(pos<1&&!state.equals("ended")))return null;if(state.equals("ended")&&endedProgressAt==0)endedProgressAt=System.currentTimeMillis();return new JSONObject(input.getJSONObject("item").toString()).put("position",state.equals("ended")?0:pos).put("duration",dur).put("completed",state.equals("ended")).put("updated",state.equals("ended")?endedProgressAt:System.currentTimeMillis());}
        void saveProgress(){try{JSONObject item=progressItem();if(item!=null)store.recordProgress(store.state.optString("accountKey"),input.getString("profileId"),item);}catch(Exception ignored){}}
        void saveProgressAsync(){try{JSONObject item=progressItem();if(item==null)return;final String accountKey=store.state.optString("accountKey"),profileId=input.getString("profileId");workers.execute(()->{try{store.recordProgress(accountKey,profileId,item);if(nativeTv!=null)ui.post(()->nativeTv.refreshLocalPrefs());}catch(Exception ignored){}});}catch(Exception ignored){}}

        void dropDVR(){LiveDVR previous=dvr;dvr=null;dvrURL=null;if(previous!=null)previous.close();}
        void releasePlayers(){miniControls=null;watermark=null;bugVideoWidth=bugVideoHeight=0;
            if(exo!=null){ExoPlayer previous=exo;exo=null;try{previous.release();}catch(RuntimeException ignored){}}
            frame=null;surface=null;texture=null;
            final MediaPlayer previousPlayer=player;player=null;final Media previousMedia=media;media=null;final LibVLC previousEngine=engine;engine=null;
            if(previousPlayer!=null){previousPlayer.setEventListener(null);try{previousPlayer.setVolume(0);previousPlayer.detachViews();}catch(RuntimeException ignored){}}
            view=null;if(viewport!=null){root.removeView(viewport);viewport=null;}
            if(previousPlayer!=null||previousMedia!=null||previousEngine!=null)decoderCleanup.execute(()->{try{if(previousPlayer!=null){previousPlayer.stop();previousPlayer.release();}}catch(RuntimeException ignored){}try{if(previousMedia!=null)previousMedia.release();}catch(RuntimeException ignored){}try{if(previousEngine!=null)previousEngine.release();}catch(RuntimeException ignored){}});
        }
        void close(){closed=true;if(dvr!=null)dvr.close();releasePlayers();}
    }

    @Override protected void onActivityResult(int request,int result,android.content.Intent data){super.onActivityResult(request,result,data);if(request==701)recorder.result(result,data);if(request==702)downloads.result(result,data);}
    boolean keyboardVisible(){if(root==null)return false;if(Build.VERSION.SDK_INT>=30&&root.getRootWindowInsets()!=null)return root.getRootWindowInsets().isVisible(WindowInsets.Type.ime());android.graphics.Rect r=new android.graphics.Rect();root.getWindowVisibleDisplayFrame(r);return root.getRootView().getHeight()-r.bottom>root.getRootView().getHeight()/4;}
    long remoteAt=0;
    // Android 13+ uses the registered OnBackInvokedCallback. KEYCODE_BACK below is only for older TV remotes.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public boolean dispatchKeyEvent(KeyEvent event){int code=event.getKeyCode();if(nativeTv!=null){if(nativeTv.key(event))return true;return super.dispatchKeyEvent(event);}if(keyboardVisible()&&(code==KeyEvent.KEYCODE_DPAD_UP||code==KeyEvent.KEYCODE_DPAD_DOWN||code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT||code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_BACK))return super.dispatchKeyEvent(event);String key=null;switch(code){case KeyEvent.KEYCODE_DPAD_UP:key="Up";break;case KeyEvent.KEYCODE_DPAD_DOWN:key="Down";break;case KeyEvent.KEYCODE_DPAD_LEFT:key="Left";break;case KeyEvent.KEYCODE_DPAD_RIGHT:key="Right";break;case KeyEvent.KEYCODE_DPAD_CENTER:case KeyEvent.KEYCODE_ENTER:key="Enter";break;case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:key="PlayPause";break;case KeyEvent.KEYCODE_MEDIA_PLAY:key="Play";break;case KeyEvent.KEYCODE_MEDIA_PAUSE:key="Pause";break;case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:key="Forward";break;case KeyEvent.KEYCODE_MEDIA_REWIND:key="Rewind";break;case KeyEvent.KEYCODE_CHANNEL_UP:key="ChannelUp";break;case KeyEvent.KEYCODE_CHANNEL_DOWN:key="ChannelDown";break;case KeyEvent.KEYCODE_MEDIA_NEXT:key="Next";break;case KeyEvent.KEYCODE_BACK:if(Build.VERSION.SDK_INT<33)key="Back";break;}if(key!=null&&ready){if(event.getAction()==KeyEvent.ACTION_DOWN&&(event.getRepeatCount()==0||Arrays.asList("Up","Down","Left","Right").contains(key))&&System.currentTimeMillis()-remoteAt>60){remoteAt=System.currentTimeMillis();js("window.nookRemote?.("+JSONObject.quote(key)+")");}return true;}return super.dispatchKeyEvent(event);}
    @Override protected void onPause(){if(!television&&pip!=null&&pip.eligible()){if(single!=null)single.saveProgressAsync();super.onPause();return;}if(nativeTv!=null)nativeTv.pause();if(single!=null)single.saveProgress();suspended=single!=null||!screens.isEmpty();stopAll();if(web!=null){web.onPause();web.pauseTimers();}super.onPause();}
    @Override protected void onUserLeaveHint(){super.onUserLeaveHint();if(pip!=null&&android.os.Build.VERSION.SDK_INT<31)pip.enter();}
    @Override public void onPictureInPictureModeChanged(boolean enabled,android.content.res.Configuration configuration){super.onPictureInPictureModeChanged(enabled,configuration);if(pip!=null)pip.changed(enabled);}
    @Override protected void onStop(){if(!television&&!(android.os.Build.VERSION.SDK_INT>=26&&isInPictureInPictureMode())&&!(pip!=null&&pip.entering)){if(nativeTv!=null)nativeTv.pause();if(single!=null)single.saveProgressAsync();suspended=single!=null;stopAll();}super.onStop();}
    @Override protected void onResume(){super.onResume();if(web!=null){web.onResume();web.resumeTimers();}immersive();if(nativeTv!=null){nativeTv.resume(!television&&single!=null&&!single.preview);return;}js("typeof refreshCatalogIfDue==='function' && void refreshCatalogIfDue()");js("typeof checkMoviePreview==='function' && checkMoviePreview()");if(suspended){suspended=false;js("window.nookResume?.()");}}
    @Override protected void onDestroy(){destroyed=true;if(nativeTv!=null)nativeTv.close();ui.removeCallbacks(mobileLaunchTimeout);if(mobileLaunchDialog!=null)mobileLaunchDialog.dismiss();if(downloads!=null)downloads.detach(this);if(pip!=null)pip.close();if(recorder!=null&&!recorder.running)recorder.stop();if(recorder!=null&&recorder.destination!=null)recorder.destination.complete(null);ui.removeCallbacks(poll);stopAll();if(provider!=null&&(recorder==null||!recorder.running)&&(downloads==null||!downloads.running))provider.streams.proxy.close();if(geeSports!=null)geeSports.close();workers.shutdownNow();decoderCleanup.shutdown();if(web!=null){web.removeJavascriptInterface("AndroidBridge");web.destroy();}super.onDestroy();}
}
