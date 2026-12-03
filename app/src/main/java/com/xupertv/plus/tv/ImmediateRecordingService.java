package com.xupertv.plus.tv;
import android.app.*;import android.content.*;import android.os.*;
public final class ImmediateRecordingService extends Service {
 PowerManager.WakeLock wake;
 @Override public void onCreate(){super.onCreate();if(Build.VERSION.SDK_INT>=26)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel("xuper-live-recording","Grabación en vivo",NotificationManager.IMPORTANCE_LOW));PendingIntent open=PendingIntent.getActivity(this,421,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"xuper-live-recording"):new Notification.Builder(this);MediaForeground.start(this,222,b.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("XUPER TV · Grabando en vivo").setContentText("Guardando MP4 en el destino elegido").setContentIntent(open).setOngoing(true).build());wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"xuper:live-recording");wake.acquire(4*60*60*1000L);}
 @Override public int onStartCommand(Intent i,int f,int id){if(RecordManager.current==null||!RecordManager.current.running)stopSelf();return START_NOT_STICKY;}
 @Override public void onTimeout(int id,int type){if(RecordManager.current!=null)RecordManager.current.stop();stopSelf();}
 @Override public void onDestroy(){if(wake!=null&&wake.isHeld())wake.release();stopForeground(true);super.onDestroy();}
 @Override public IBinder onBind(Intent i){return null;}
}
