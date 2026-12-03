package com.xupertv.plus.tv;
import java.io.*;
/** Android 7 compatible bounded UTF-8 reads; no API 26 java.nio.file dependency. */
final class CompatibleFiles {
 static String read(File file,int limit)throws IOException{try(InputStream input=new FileInputStream(file);ByteArrayOutputStream output=new ByteArrayOutputStream()){byte[] buffer=new byte[8192];int n,total=0;while((n=input.read(buffer))!=-1){total+=n;if(total>limit)throw new IOException("Archivo demasiado grande");output.write(buffer,0,n);}return output.toString("UTF-8");}}
}
