package com.xupertv.plus.tv;
import java.security.*;import java.util.*;import javax.crypto.*;import javax.crypto.spec.*;
final class ProfilePin {
 static final int ITERATIONS=210000;
 static String hex(byte[] b){StringBuilder out=new StringBuilder();for(byte n:b)out.append(String.format(Locale.ROOT,"%02x",n&255));return out.toString();}
 static byte[] unhex(String text){if(!text.matches("[a-f0-9]+")||text.length()%2!=0)throw new IllegalArgumentException();byte[] b=new byte[text.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(text.substring(i*2,i*2+2),16);return b;}
 static byte[] derive(String pin,byte[] salt,int rounds) throws Exception {
  char[] chars=pin.toCharArray();PBEKeySpec spec=new PBEKeySpec(chars,salt,rounds,256);try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}catch(NoSuchAlgorithmException e){return deriveCompat(pin,salt,rounds);}finally{spec.clearPassword();Arrays.fill(chars,'\0');}
 }
 // API 24/25 fallback produces identical PBKDF2-HMAC-SHA256 bytes.
 static byte[] deriveCompat(String pin,byte[] salt,int rounds) throws Exception {byte[] password=pin.getBytes("UTF-8");try{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(password,"HmacSHA256"));byte[] block=Arrays.copyOf(salt,salt.length+4);block[block.length-1]=1;byte[] u=mac.doFinal(block),result=u.clone();for(int i=1;i<rounds;i++){u=mac.doFinal(u);for(int n=0;n<result.length;n++)result[n]^=u[n];}return result;}finally{Arrays.fill(password,(byte)0);}}
 static String hash(String pin) throws Exception {if(!pin.matches("[0-9]{4}"))throw new Exception("El PIN debe tener 4 números.");byte[] salt=new byte[16];new SecureRandom().nextBytes(salt);return "pbkdf2-sha256$"+ITERATIONS+"$"+hex(salt)+"$"+hex(derive(pin,salt,ITERATIONS));}
 static boolean validHash(String hash){return hash!=null&&hash.matches("pbkdf2-sha256\\$210000\\$[a-f0-9]{32}\\$[a-f0-9]{64}");}
 static boolean verify(String pin,String hash) throws Exception {if(!pin.matches("[0-9]{4}")||!validHash(hash))return false;String[] bits=hash.split("\\$");return MessageDigest.isEqual(unhex(bits[3]),derive(pin,unhex(bits[2]),Integer.parseInt(bits[1])));}
}
