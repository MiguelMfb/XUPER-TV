package com.xupertv.plus.tv;
import android.app.Notification;
import android.app.Service;
import android.content.pm.ServiceInfo;
import android.os.Build;

/** Network file transfers use dataSync, without reserving a second processing budget. */
final class MediaForeground {
    static void start(Service service,int id,Notification notification) {
        if(Build.VERSION.SDK_INT>=29) service.startForeground(id,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else service.startForeground(id,notification);
    }
}
