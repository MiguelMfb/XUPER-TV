package com.xupertv.plus.tv;
import android.app.job.*;import android.content.*;import android.os.PersistableBundle;import java.io.File;import java.util.TimeZone;import java.util.concurrent.*;import org.json.JSONObject;
public final class CatalogRefreshService extends JobService {
 static final int JOB_ID=59312;private final ExecutorService worker=Executors.newSingleThreadExecutor();private volatile boolean stopped;private volatile int generation;private Future<?> running;
 static boolean needsCompleteRefresh(Context context){return !CatalogSchedule.window().equals(context.getSharedPreferences("native-tv",0).getString("catalogCompleteWindow",""));}
 static void rescheduleAfterSuccess(Context context){try{((JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB_ID);schedule(context);}catch(Exception ignored){}}
 static void schedule(Context context){schedule(context,false);}
 static void schedule(Context context,boolean catchUp){try{long now=System.currentTimeMillis();JobScheduler scheduler=(JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);long boundary=CatalogSchedule.next(now,TimeZone.getDefault());JobInfo existing=scheduler.getPendingJob(JOB_ID);if(existing!=null&&Math.abs(existing.getExtras().getLong("boundary")-boundary)<1000&&!(catchUp&&needsCompleteRefresh(context)&&existing.getMinLatencyMillis()>0))return;PersistableBundle extras=new PersistableBundle();extras.putLong("boundary",boundary);scheduler.schedule(new JobInfo.Builder(JOB_ID,new ComponentName(context,CatalogRefreshService.class)).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(catchUp&&needsCompleteRefresh(context)?0:Math.max(0,boundary-now)).setExtras(extras).build());}catch(Exception ignored){}}
 @Override public boolean onStartJob(JobParameters params){stopped=false;final int ticket=++generation;running=worker.submit(()->{boolean retry=false;File staging=null;try{
  Context context=getApplicationContext();Store store=new Store(context);JSONObject saved=store.saved();if(saved==null)return;String window=CatalogSchedule.window();android.content.SharedPreferences prefs=context.getSharedPreferences("native-tv",0);if(!needsCompleteRefresh(context))return;
  Provider existing=new Provider(context.getFilesDir());existing.restoreSession(store.state.optString("lastServer","auto"),saved.getString("username"),saved.getString("password"));
  staging=new File(context.getFilesDir(),"catalog-stage-"+java.util.UUID.randomUUID());Provider fresh=new Provider(staging);fresh.completeCatalog=true;reuseSession(existing,fresh);
  // Sequential streaming parsers keep background memory small on Fire TV Lite.
  for(String action:CatalogSnapshot.ACTIONS){if(stopped||ticket!=generation||Thread.currentThread().isInterrupted())return;copyOrFetch(existing,fresh,action);JSONObject credentials=new Store(context).saved();if(credentials==null||!existing.sessionOwner(credentials.optString("username"),credentials.optString("password")).equals(existing.sessionOwner(fresh.username,fresh.password)))return;copyCacheFile(new File(fresh.catalogDir,Provider.IDS[fresh.selected]+"-"+action+".json"),new File(existing.catalogDir,Provider.IDS[fresh.selected]+"-"+action+".json"));}
  JSONObject current=new Store(context).saved();if(stopped||ticket!=generation||Thread.currentThread().isInterrupted()||current==null||!CatalogSnapshot.owner(current.optString("username")).equals(CatalogSnapshot.owner(fresh.username)))return;
  File catalog=new File(context.getFilesDir(),"catalog");catalog.mkdirs();CatalogSnapshot.publish(catalog,fresh.catalogDir,fresh.username,fresh.selected);
  prefs.edit().putString("catalogCompleteWindow",window).putString("catalogWindow",window).putLong("catalogRevision",System.currentTimeMillis()).putLong("catalogCheckedAt",System.currentTimeMillis()).commit();
 }catch(Exception e){retry=true;}finally{if(staging!=null){CatalogSnapshot.cleanup(new File(staging,"catalog"));staging.delete();}if(!stopped&&ticket==generation){jobFinished(params,retry);if(!retry)rescheduleAfterSuccess(getApplicationContext());}}});return true;}
 static void reuseSession(Provider existing,Provider fresh){fresh.selected=existing.selected;fresh.username=existing.username;fresh.password=existing.password;}
 static void copyOrFetch(Provider existing,Provider fresh,String action)throws Exception{
  File cached=existing.cachedFile(fresh.selected,action);long age=System.currentTimeMillis()-cached.lastModified();
  if(cached.isFile()&&age>=0&&age<Provider.CATALOG_TTL){copyCacheFile(cached,new File(fresh.catalogDir,Provider.IDS[fresh.selected]+"-"+action+".json"));return;}
  if(java.util.Arrays.asList("get_live_streams","get_vod_streams","get_series").contains(action)){
   fresh.downloadCatalog(action,new File(fresh.catalogDir,Provider.IDS[fresh.selected]+"-"+action+".json"),null);
  }else{Object data=fresh.read(fresh.selected,fresh.username,fresh.password,action,new JSONObject());fresh.cacheCatalog(fresh.selected,action,data);}
 }
 static void copyCacheFile(File cached,File target)throws Exception{android.util.AtomicFile atomic=new android.util.AtomicFile(target);java.io.FileOutputStream out=null;try{out=atomic.startWrite();try(java.io.InputStream in=new java.io.FileInputStream(cached)){byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);}atomic.finishWrite(out);target.setLastModified(cached.lastModified());}catch(Exception e){if(out!=null)atomic.failWrite(out);throw e;}}
 @Override public boolean onStopJob(JobParameters params){stopped=true;generation++;if(running!=null)running.cancel(true);return true;}
 @Override public void onDestroy(){stopped=true;worker.shutdownNow();super.onDestroy();}
}
