package com.xupertv.plus.tv;

import android.app.UiModeManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

/** Fire OS advertises its own television feature; it need not advertise Leanback. */
final class DevicePlatform {
    static boolean matchesFireTv(boolean feature, String manufacturer, String model) {
        return feature || ("Amazon".equalsIgnoreCase(manufacturer) && model != null && model.startsWith("AFT"));
    }

    static boolean isFireTv(Context context) {
        return BuildConfig.FIRE_TV || matchesFireTv(
            context.getPackageManager().hasSystemFeature("amazon.hardware.fire_tv"),
            Build.MANUFACTURER, Build.MODEL);
    }

    static boolean isTelevision(Context context) {
        UiModeManager ui = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        return BuildConfig.GOOGLE_TV || isFireTv(context)
            || (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
            || (ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION)
            || context.getPackageManager().hasSystemFeature("android.hardware.type.television")
            || context.getPackageManager().hasSystemFeature("android.software.leanback");
    }

    static String releaseChannel(Context context, boolean television) {
        return isFireTv(context) ? "android-firetv" : television ? "android" : "android-mobile";
    }
}
