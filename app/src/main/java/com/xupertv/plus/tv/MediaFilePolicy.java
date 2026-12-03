package com.xupertv.plus.tv;
import java.io.File;
import com.arthenica.ffmpegkit.*;
final class MediaFilePolicy {
 static boolean valid(File file){try{if(file==null||!file.isFile()||file.length()<1000)return false;MediaInformation info=FFprobeKit.getMediaInformation(file.getAbsolutePath()).getMediaInformation();if(info==null||Double.parseDouble(info.getDuration())<=0)return false;for(StreamInformation stream:info.getStreams())if("video".equals(stream.getType()))return true;return false;}catch(Throwable ignored){return false;}}
}
