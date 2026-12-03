package com.xupertv.plus.tv;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import org.json.JSONObject;
import java.util.*;

/** Exercises the installed release controller and decoder without remote clicks. */
public final class LiveHardwareInstrumentation extends Instrumentation {
    interface Check {boolean run()throws Exception;}
    interface Ui {void run()throws Exception;}
    MainActivity activity;
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    void report(String message){Bundle result=new Bundle();result.putString("stream",message+"\n");sendStatus(2,result);}
    void ui(Ui action)throws Exception{final Exception[] failure={null};runOnMainSync(()->{try{action.run();}catch(Exception e){failure[0]=e;}});if(failure[0]!=null)throw failure[0];}
    void await(long timeout,Check condition)throws Exception{long deadline=SystemClock.elapsedRealtime()+timeout;while(SystemClock.elapsedRealtime()<deadline){if(condition.run())return;Thread.sleep(250);}if(!condition.run())throw new AssertionError("Tiempo agotado esperando la condición en Android TV");}
    @Override public void onStart(){
        try{
            long coldStart=SystemClock.elapsedRealtime();
            activity=(MainActivity)startActivitySync(new Intent(getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            await(60000,()->{String[] route={""};ui(()->route[0]=activity.nativeTv.getRoute());return route[0].equals("browse");});
            report("LOCAL_BOOT_MS="+(SystemClock.elapsedRealtime()-coldStart));
            long entry=SystemClock.elapsedRealtime();ui(()->activity.nativeTv.navigate("live"));
            List<TvItem> available=new ArrayList<>();ui(()->{List<TvItem> rows=activity.nativeTv.getCatalogs().get("live");if(rows!=null)available.addAll(rows);});
            if(available.isEmpty())throw new AssertionError("No se preparó la lista de TV");
            report("TV_SECTION_OK entryMs="+(SystemClock.elapsedRealtime()-entry)+" initialRows="+available.size()+" totalSignals="+activity.provider.liveCount());
            List<TvItem> channels=new ArrayList<>();for(TvItem item:available){String name=item.getName().toUpperCase(Locale.ROOT);if(name.contains("WIN")||name.contains("CARACOL")||name.contains("RCN")){channels.add(item);if(channels.size()==2)break;}}
            if(channels.isEmpty())channels.add(available.get(0));
            for(TvItem channel:channels){
                ui(()->activity.nativeTv.play(channel,false,false));
                JSONObject[] last={new JSONObject()};long[] lastReport={0};
                await(60000,()->{ui(()->last[0]=activity.single==null?new JSONObject():activity.single.status(false));if(SystemClock.elapsedRealtime()-lastReport[0]>5000){lastReport[0]=SystemClock.elapsedRealtime();report("PLAYER_STATE="+last[0].optString("state")+" frames="+last[0].optInt("displayedFrames")+" decoderError="+last[0].optString("decoderError"));}return last[0].optInt("displayedFrames")>30&&last[0].optString("state").equals("playing");});
                double firstPosition=last[0].optDouble("position");Thread.sleep(8000);ui(()->last[0]=activity.single.status(false));
                if(last[0].optDouble("position")<=firstPosition+3)throw new AssertionError("El vídeo dejó de avanzar");
                report("PLAYBACK_OK name="+channel.getName()+" state="+last[0].optString("state")+" frames="+last[0].optInt("displayedFrames")+" decoder="+last[0].optString("decoder")+" size="+last[0].optInt("width")+"x"+last[0].optInt("height"));
                activity.dispatch("stop",new JSONObject());ui(()->{activity.nativeTv.setPlayer(null);activity.nativeTv.navigate("live");});
            }
            report("HARDWARE_CHECK_PASSED");Bundle result=new Bundle();result.putString("result","passed");finish(-1,result);
        }catch(Throwable error){report("HARDWARE_CHECK_FAILED "+error.getClass().getSimpleName()+" "+error.getMessage());Bundle result=new Bundle();result.putString("result","failed");finish(1,result);}
    }
}
