package com.xupertv.plus.tv;
import android.content.*;
public final class CatalogClockReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){String action=intent.getAction();if(Intent.ACTION_BOOT_COMPLETED.equals(action)||Intent.ACTION_TIME_CHANGED.equals(action)||Intent.ACTION_TIMEZONE_CHANGED.equals(action)||Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)){android.app.job.JobScheduler scheduler=(android.app.job.JobScheduler)context.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(scheduler!=null)scheduler.cancel(CatalogRefreshService.JOB_ID);CatalogRefreshService.schedule(context,true);}}
}
