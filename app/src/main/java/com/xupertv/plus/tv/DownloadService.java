package com.xupertv.plus.tv;
import android.app.*;import android.content.*;import android.os.*;
public final class DownloadService extends Service {
 static final String CHANNEL="xuper-downloads";static DownloadService current;PowerManager.WakeLock wake;
 @Override public void onCreate(){super.onCreate();current=this;if(Build.VERSION.SDK_INT>=26)((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel(CHANNEL,"Descargas MP4",NotificationManager.IMPORTANCE_LOW));MediaForeground.start(this,220,notification(0));wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"xuper:download");wake.acquire(6*60*60*1000L);}
 Notification notification(int progress){Intent intent=new Intent(this,MainActivity.class);PendingIntent open=PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);return b.setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("XUPER TV · Descargando MP4").setContentText("Guardando vídeo · "+progress+"%").setContentIntent(open).setOngoing(true).setProgress(100,progress,progress==0).build();}
 void update(int progress){((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(220,notification(progress));}
 @Override public int onStartCommand(Intent intent,int flags,int startId){if(DownloadManager.current==null||!DownloadManager.current.running)stopSelf();return START_NOT_STICKY;}
 @Override public void onTimeout(int startId,int fgsType){if(DownloadManager.current!=null)try{DownloadManager.current.cancel();}catch(Exception ignored){}stopSelf();}
 @Override public void onDestroy(){current=null;if(wake!=null&&wake.isHeld())wake.release();stopForeground(true);super.onDestroy();}
 @Override public IBinder onBind(Intent intent){return null;}
}
