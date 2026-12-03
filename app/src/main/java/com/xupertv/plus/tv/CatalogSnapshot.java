package com.xupertv.plus.tv;
import java.io.*;import java.util.*;import org.json.*;
/** Immutable generations prevent half-updated categories and streams. */
final class CatalogSnapshot {
 static final String[] ACTIONS={"get_live_categories","get_live_streams","get_vod_categories","get_vod_streams","get_series_categories","get_series"};
 static String owner(String user)throws Exception{return ProfilePin.hex(java.security.MessageDigest.getInstance("SHA-256").digest(user.trim().toLowerCase(Locale.ROOT).getBytes("UTF-8")));}
 static String read(File f)throws Exception{try(Reader r=new InputStreamReader(new FileInputStream(f),"UTF-8")){StringBuilder text=new StringBuilder();char[] b=new char[2048];int n;while((n=r.read(b))!=-1)text.append(b,0,n);return text.toString();}}
 static File resolve(File catalog,String user,int server){try{JSONObject p=new JSONObject(read(new File(catalog,"active-snapshot")));if(!p.optString("owner").equals(owner(user))||!p.optString("server").equals(Provider.IDS[server]))return null;String name=p.getString("directory");if(!name.matches("[0-9a-f-]{36}"))return null;File dir=new File(new File(catalog,"snapshots"),name);for(String action:ACTIONS)if(!new File(dir,Provider.IDS[server]+"-"+action+".json").isFile())return null;return dir;}catch(Exception e){return null;}}
 static void publish(File catalog,File staged,String user,int server)throws Exception{
  for(String action:ACTIONS)if(!new File(staged,Provider.IDS[server]+"-"+action+".json").isFile())throw new IOException("Catálogo incompleto");
  File snapshots=new File(catalog,"snapshots");snapshots.mkdirs();String name=UUID.randomUUID().toString();File generation=new File(snapshots,name);if(!staged.renameTo(generation))throw new IOException("No se pudo guardar el catálogo");
  try(OutputStream ownerFile=new FileOutputStream(new File(catalog,"account-owner"))){ownerFile.write(owner(user).getBytes("UTF-8"));}
  JSONObject pointer=new JSONObject().put("directory",name).put("owner",owner(user)).put("server",Provider.IDS[server]).put("checkedAt",System.currentTimeMillis());
  android.util.AtomicFile atomic=new android.util.AtomicFile(new File(catalog,"active-snapshot"));FileOutputStream output=null;try{output=atomic.startWrite();output.write(pointer.toString().getBytes("UTF-8"));atomic.finishWrite(output);}catch(Exception e){if(output!=null)atomic.failWrite(output);throw e;}
  File[] old=snapshots.listFiles();if(old!=null)for(File dir:old)if(dir.isDirectory()&&dir.getName().matches("[0-9a-f-]{36}")&&!dir.equals(generation)&&System.currentTimeMillis()-dir.lastModified()>24L*60*60*1000)cleanup(dir);
 }
 static void cleanup(File dir){File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();dir.delete();}
 static void invalidate(File dir){new android.util.AtomicFile(new File(dir,"active-snapshot")).delete();}
}
