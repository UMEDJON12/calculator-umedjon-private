package tj.umedjon.calculator;

import java.io.IOException;
import java.net.URI;
import org.json.JSONObject;

/** Public release metadata only. A preview, another package or another host is never installed. */
public final class UpdateSpec {
 public static final String PACKAGE="tj.umedjon.calculator";
 public static final String CERT="53eab873fe40528cef6b084d644451057dd56d9d5bd0338d258c2c850743f0c7";
 public static final String URL="https://github.com/UMEDJON12/calculator-umedjon-updates/releases/latest/download/update.json";
 public static final String CHANNEL_URL="https://raw.githubusercontent.com/UMEDJON12/calculator-umedjon-updates/main/updates/stable.json";
 public static UpdateSpec channel(String text,String installedPackage,int installedCode,int sdk)throws IOException{try{JSONObject j=new JSONObject(text);if(!j.optBoolean("ready",false)||!j.getString("tagName").equals("v"+j.getString("versionName"))||j.getString("publishedAt").isEmpty())throw new IOException("Описание выпуска ещё не готово");return parse(text,installedPackage,installedCode,sdk);}catch(IOException e){throw e;}catch(Exception e){throw new IOException("Некорректное описание опубликованного выпуска",e);}}
 public final int code,minSdk;public final long size;public final String version,url,hash,notes;
 private UpdateSpec(int code,int minSdk,long size,String version,String url,String hash,String notes){this.code=code;this.minSdk=minSdk;this.size=size;this.version=version;this.url=url;this.hash=hash;this.notes=notes;}
 public static UpdateSpec parse(String text,String installedPackage,int installedCode,int sdk)throws IOException{
  try{
   JSONObject j=new JSONObject(text);
   if(j.getInt("schemaVersion")!=1||!PACKAGE.equals(installedPackage)||!PACKAGE.equals(j.getString("packageName"))||!"standard".equals(j.getString("variant")))throw new IOException("Обновление предназначено для другого приложения");
   if(!CERT.equalsIgnoreCase(j.getString("signingCertificateSha256")))throw new IOException("Не совпадает подпись обновления");
   if(j.optBoolean("testOnly",false))return null;
   int code=j.getInt("versionCode"),min=j.getInt("minSdk");long size=j.getLong("sizeBytes");
   String version=j.getString("versionName"),url=j.getString("apkUrl"),hash=j.getString("sha256").toLowerCase(java.util.Locale.ROOT),notes=j.optString("releaseNotes","");
   if(code<=0||min<1||size<=0||size>268435456L||version.isEmpty()||version.length()>80||notes.length()>8000||!hash.matches("[a-f0-9]{64}"))throw new IOException("Повреждено описание обновления");
   URI u=new URI(url);String prefix="/UMEDJON12/calculator-umedjon-updates/releases/download/";
   String path=u.getPath();
   if(!"https".equals(u.getScheme())||!"github.com".equals(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1&&u.getPort()!=443||u.getQuery()!=null||u.getFragment()!=null||path==null||!path.startsWith(prefix)||!path.endsWith(".apk")||path.contains("/../")||path.contains("/./")||path.indexOf(92)>=0||!u.normalize().equals(u)||path.substring(prefix.length()).split("/").length!=2)throw new IOException("Недопустимый адрес APK");
   if(code<=installedCode||min>sdk)return null;
   return new UpdateSpec(code,min,size,version,url,hash,notes);
  }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Некорректный файл обновления",e);}
 }
}
