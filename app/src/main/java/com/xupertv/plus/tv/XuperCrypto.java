package com.xupertv.plus.tv;
import org.json.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
final class XuperCrypto {
    private static final String KEY="db5ddfdb869cff5e1beffe1cd37fdadb4f7fdfcdde69dd5b";
    static byte[] hex(String value)throws IOException{
        if(value.length()%2!=0)throw new IOException("Respuesta cifrada inválida");
        byte[] out=new byte[value.length()/2];
        for(int i=0;i<out.length;i++){int a=Character.digit(value.charAt(i*2),16),b=Character.digit(value.charAt(i*2+1),16);if(a<0||b<0)throw new IOException("Respuesta cifrada inválida");out[i]=(byte)(a*16+b);}
        return out;
    }
    static String hex(byte[] value){StringBuilder out=new StringBuilder(value.length*2);for(byte b:value)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}
    private static byte[] crypt(byte[] value,int mode)throws Exception{
        Cipher cipher=Cipher.getInstance("DESede/ECB/PKCS5Padding");
        cipher.init(mode,new SecretKeySpec(hex(KEY),"DESede"));return cipher.doFinal(value);
    }
    static String encode(JSONObject value)throws Exception{
        return hex(Base64.getEncoder().encode(crypt(value.toString().getBytes(StandardCharsets.UTF_8),Cipher.ENCRYPT_MODE)));
    }
    static JSONObject decode(String value)throws Exception{
        try{return new JSONObject(new String(crypt(Base64.getDecoder().decode(hex(value)),Cipher.DECRYPT_MODE),StandardCharsets.UTF_8));}
        catch(Exception invalid){throw new IOException("Respuesta cifrada inválida",invalid);}
    }
}
