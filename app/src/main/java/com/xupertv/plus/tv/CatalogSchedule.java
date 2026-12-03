package com.xupertv.plus.tv;
import java.util.*;
final class CatalogSchedule {
 static long next(long now,TimeZone zone){Calendar c=Calendar.getInstance(zone);c.setTimeInMillis(now);int hour=c.get(Calendar.HOUR_OF_DAY);c.set(Calendar.MINUTE,0);c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);if(hour<12)c.set(Calendar.HOUR_OF_DAY,12);else{c.add(Calendar.DATE,1);c.set(Calendar.HOUR_OF_DAY,0);}return c.getTimeInMillis();}
 static String window(long now,TimeZone zone){Calendar c=Calendar.getInstance(zone);c.setTimeInMillis(now);return String.format(Locale.ROOT,"%04d-%02d-%02d-%s",c.get(Calendar.YEAR),c.get(Calendar.MONTH)+1,c.get(Calendar.DAY_OF_MONTH),c.get(Calendar.HOUR_OF_DAY)<12?"00":"12");}
 static String window(){return window(System.currentTimeMillis(),TimeZone.getDefault());}
}
