package tj.umedjon.calculator;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;
import javax.net.ssl.SSLException;

/** Bounded, cancellable HTTPS transport. No Android/UI dependency; never logs signed URLs. */
public final class UpdateTransport {
 public static final int CONNECT_MS=30000,READ_MS=45000,ATTEMPTS=3;
 public interface Listener {
  void phase(String text);
  void progress(long stored,long size,long transferred,long elapsedMs);
  void event(String stage,String details);
 }
 interface Factory {HttpURLConnection open(URL url)throws IOException;}
 interface Sleep {void pause(long ms)throws InterruptedException;}
 private final Factory factory;private final Sleep sleep;
 public UpdateTransport(){this(new Factory(){public HttpURLConnection open(URL u)throws IOException{return (HttpURLConnection)u.openConnection();}},new Sleep(){public void pause(long ms)throws InterruptedException{Thread.sleep(ms);}});}
 UpdateTransport(Factory f,Sleep s){factory=f;sleep=s;}
 public static final class Cancel {
  private final AtomicBoolean cancelled=new AtomicBoolean();private volatile HttpURLConnection active;
  public boolean get(){return cancelled.get();}
  public void cancel(){cancelled.set(true);final HttpURLConnection c=active;if(c!=null){Thread closer=new Thread(new Runnable(){public void run(){try{c.disconnect();}catch(RuntimeException ignored){}}},"CalculatorUpdateCancel");closer.setDaemon(true);closer.start();}}
  void check()throws InterruptedIOException{if(get())throw new InterruptedIOException("Скачивание отменено");}
  void bind(HttpURLConnection c)throws IOException{active=c;if(get()){c.disconnect();check();}}
  void clear(HttpURLConnection c){if(active==c)active=null;}
 }
 public static final class Failure extends IOException {
  final boolean retry,discard;final int retrySeconds;
  Failure(String message,boolean retry,boolean discard){this(message,retry,discard,0);}
  Failure(String message,boolean retry,boolean discard,int seconds){super(message);this.retry=retry;this.discard=discard;retrySeconds=seconds;}
 }
 static boolean allowed(URL u){String h=u.getHost();return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getRef()==null&&("github.com".equals(h)||"api.github.com".equals(h)||"raw.githubusercontent.com".equals(h)||"release-assets.githubusercontent.com".equals(h)||"objects.githubusercontent.com".equals(h)||"github-releases.githubusercontent.com".equals(h));}
 private HttpURLConnection open(String address,long offset,long end,Cancel cancel,Listener listener)throws IOException{
  return open(address,offset,end,cancel,listener,CONNECT_MS,READ_MS);
 }
 private HttpURLConnection open(String address,long offset,long end,Cancel cancel,Listener listener,int connectMs,int readMs)throws IOException{
  URL url=new URL(address);long start=System.nanoTime();
  for(int redirects=0;redirects<6;redirects++){
   cancel.check();if(!allowed(url))throw new Failure("Недопустимый сервер обновлений",false,false);
   HttpURLConnection c=factory.open(url);boolean returned=false;
   try{
    c.setConnectTimeout(connectMs);c.setReadTimeout(readMs);c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setRequestProperty("User-Agent","Calculator-UMEDJON-Updater");c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("Cache-Control","no-cache");
    if(offset>=0)c.setRequestProperty("Range","bytes="+offset+"-"+(end>=0?Long.toString(end):""));
    cancel.bind(c);listener.event("request","host="+url.getHost()+" redirect="+redirects+" offset="+offset+" connectTimeoutMs="+connectMs+" readTimeoutMs="+readMs);int status=c.getResponseCode();cancel.check();
    listener.event("response","host="+url.getHost()+" status="+status+" redirect="+redirects+" waitMs="+millis(start)+" offset="+offset);
    if(status==301||status==302||status==303||status==307||status==308){String next=c.getHeaderField("Location");if(next==null)throw new Failure("Сервер не сообщил адрес файла обновления",false,false);url=new URL(url,next);continue;}
    returned=true;return c;
   }finally{if(!returned){cancel.clear(c);c.disconnect();}}
  }
  throw new Failure("Слишком много перенаправлений обновления",false,false);
 }
 private static long millis(long start){return Math.max(0,(System.nanoTime()-start)/1000000L);}
 private static long length(HttpURLConnection c){try{String v=c.getHeaderField("Content-Length");return v==null?-1:Long.parseLong(v);}catch(NumberFormatException e){return -1;}}
 private static long[] range(HttpURLConnection c)throws IOException{
  String value=c.getHeaderField("Content-Range");Matcher m=Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(value==null?"":value);
  if(!m.matches())throw new Failure("Сервер вернул неверный диапазон APK",false,true);
  try{return new long[]{Long.parseLong(m.group(1)),Long.parseLong(m.group(2)),Long.parseLong(m.group(3))};}catch(NumberFormatException e){throw new Failure("Сервер вернул неверный диапазон APK",false,true);}
 }
 private static void identity(HttpURLConnection c)throws IOException{String v=c.getHeaderField("Content-Encoding");if(v!=null&&!v.isEmpty()&&!"identity".equalsIgnoreCase(v))throw new Failure("Сервер изменил формат APK при передаче",false,true);}
 private static Failure http(HttpURLConnection c,boolean apk)throws IOException{
  int code=c.getResponseCode(),delay=0;try{delay=Math.min(10,Math.max(0,Integer.parseInt(c.getHeaderField("Retry-After"))));}catch(Exception ignored){}
  boolean retry=code==408||code==429||code==500||code==502||code==503||code==504||apk&&code==404;
  return new Failure(code==404?"Файл обновления временно недоступен на сервере":"Сервер обновлений вернул код "+code,retry,false,delay);
 }
 private static boolean retryable(IOException e){return e instanceof Failure?((Failure)e).retry:!(e instanceof SSLException||e instanceof FileNotFoundException);}
 private void retry(IOException e,int attempt,Cancel cancel,Listener listener)throws IOException{
  cancel.check();listener.event("failure","attempt="+attempt+" type="+e.getClass().getSimpleName()+" retryable="+retryable(e));
  if(attempt>=ATTEMPTS||!retryable(e))throw e;
  listener.phase("Связь прервана. Повторная попытка "+(attempt+1)+" из "+ATTEMPTS+"…");
  long wait=e instanceof Failure&&((Failure)e).retrySeconds>0?((Failure)e).retrySeconds*1000L:attempt==1?1000:3000;
  for(long n=0;n<wait;n+=100){cancel.check();try{sleep.pause(Math.min(100,wait-n));}catch(InterruptedException x){Thread.currentThread().interrupt();throw new InterruptedIOException("Ожидание прервано");}}
 }
 /** null is only the metadata endpoint's genuine 404, not a network failure. */
 public byte[] metadata(String address,Cancel cancel,Listener listener)throws IOException{
  return metadata(address,cancel,listener,false);
 }
 public byte[] fastMetadata(String address,Cancel cancel,Listener listener)throws IOException{
  return metadata(address,cancel,listener,true);
 }
 public byte[] catalog(String address,Cancel cancel,Listener listener)throws IOException{return metadata(address,cancel,listener,false,2097152);}
 private byte[] metadata(String address,Cancel cancel,Listener listener,boolean fast)throws IOException{return metadata(address,cancel,listener,fast,65536);}
 private byte[] metadata(String address,Cancel cancel,Listener listener,boolean fast,int limit)throws IOException{
  for(int attempt=1;;attempt++){
   HttpURLConnection c=null;
   try{listener.phase("Проверяем обновления…");c=open(address,-1,-1,cancel,listener,fast?8000:CONNECT_MS,fast?10000:READ_MS);int status=c.getResponseCode();if(status==404)return null;if(status!=200)throw http(c,false);ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] block=new byte[8192];for(int n;(n=in.read(block))!=-1;){cancel.check();if(bytes.size()+n>limit)throw new Failure("Описание обновления слишком большое",false,false);bytes.write(block,0,n);}}cancel.check();return bytes.toByteArray();}
   catch(IOException e){if(fast&&attempt>=2)throw e;retry(e,attempt,cancel,listener);}finally{if(c!=null){cancel.clear(c);c.disconnect();}}
  }
 }
 /** Public readiness check: request one byte, do not pre-download the APK. */
 public void probe(UpdateSpec spec,Cancel cancel,Listener listener)throws IOException{
  for(int attempt=1;;attempt++){
   HttpURLConnection c=null;
   try{c=open(spec.url,0,0,cancel,listener);int status=c.getResponseCode();identity(c);if(status==206){long[] r=range(c);if(r[0]!=0||r[1]!=0||r[2]!=spec.size)throw new Failure("Размер APK на сервере отличается от описания",false,true);}else if(status==200){long len=length(c);if(len>=0&&len!=spec.size)throw new Failure("Размер APK на сервере отличается от описания",false,true);}else throw http(c,true);try(InputStream in=c.getInputStream()){if(in.read()<0)throw new EOFException("Сервер вернул пустой APK");}cancel.check();listener.event("ready","code="+spec.code+" size="+spec.size);return;}
   catch(IOException e){retry(e,attempt,cancel,listener);}finally{if(c!=null){cancel.clear(c);c.disconnect();}}
  }
 }
 /** Existing partial bytes belong only to the same SHA-256. All bytes are verified at the end. */
 public void download(UpdateSpec spec,File part,Cancel cancel,Listener listener)throws IOException{
  long start=System.nanoTime(),transferred=0,lastLog=0;
  if(part.exists()&&(!part.isFile()||part.length()>spec.size))discard(part);
  for(int attempt=1;;attempt++){
   HttpURLConnection c=null;long offset=part.isFile()?part.length():0;
   try{
    cancel.check();if(offset==spec.size){listener.phase("Проверяем скачанный APK…");hash(part,spec,cancel);listener.progress(offset,spec.size,transferred,millis(start));return;}
    listener.phase(offset>0?"Подключение к серверу. Продолжим с "+(offset/1048576)+" МБ…":"Подключение к серверу…");
    listener.event("connect","attempt="+attempt+" stored="+offset+" size="+spec.size);c=open(spec.url,offset>0?offset:-1,-1,cancel,listener);int status=c.getResponseCode();identity(c);long remaining;
    if(status==206){long[] r=range(c);if(r[0]!=offset||r[1]!=spec.size-1||r[2]!=spec.size)throw new Failure("Сервер вернул неверный диапазон APK",false,true);remaining=spec.size-offset;}
    else if(status==200){if(offset>0){listener.event("range.ignored","stored="+offset);offset=0;}remaining=spec.size;}
    else if(status==416&&offset>0){discard(part);throw new Failure("Сервер не принял докачку. Начинаем заново",true,false);}
    else throw http(c,true);
    long len=length(c);if(len>=0&&len!=remaining)throw new Failure("Размер APK на сервере отличается от описания",false,true);
    FileOutputStream out;try{out=new FileOutputStream(part,offset>0);}catch(IOException e){throw new Failure("Не удалось сохранить APK. Проверьте свободное место",false,false);}
    long stored=offset;listener.progress(stored,spec.size,transferred,millis(start));
    try(FileOutputStream target=out;InputStream in=c.getInputStream()){
     byte[] block=new byte[131072];for(int n;(n=in.read(block))!=-1;){cancel.check();if(stored+n>spec.size)throw new Failure("Размер APK превышает указанный в описании",false,true);try{target.write(block,0,n);}catch(IOException e){throw new Failure("Не удалось сохранить APK. Проверьте свободное место",false,false);}stored+=n;transferred+=n;long now=millis(start);if(transferred==n)listener.event("first.bytes","waitMs="+now+" attempt="+attempt);listener.progress(stored,spec.size,transferred,now);if(now-lastLog>=5000||stored==spec.size){lastLog=now;listener.event("transfer","stored="+stored+" size="+spec.size+" transferred="+transferred+" elapsedMs="+now);}}
     try{target.getFD().sync();}catch(IOException e){throw new Failure("Не удалось завершить сохранение APK",false,false);}
    }
    if(stored!=spec.size)throw new EOFException("Соединение прервано до конца APK");cancel.check();listener.phase("Проверяем скачанный APK…");hash(part,spec,cancel);listener.event("complete","size="+stored+" transferred="+transferred+" elapsedMs="+millis(start));return;
   }catch(IOException e){if(e instanceof Failure&&((Failure)e).discard)discard(part);retry(e,attempt,cancel,listener);}
   finally{if(c!=null){cancel.clear(c);c.disconnect();}}
  }
 }
 private static void hash(File part,UpdateSpec spec,Cancel cancel)throws IOException{
  try{MessageDigest hash=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(part)){byte[] b=new byte[131072];for(int n;(n=in.read(b))!=-1;){cancel.check();hash.update(b,0,n);}}StringBuilder hex=new StringBuilder();for(byte b:hash.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));if(part.length()!=spec.size||!spec.hash.equals(hex.toString()))throw new Failure("Контрольная сумма APK не совпадает. Файл не будет установлен",false,true);}
  catch(java.security.NoSuchAlgorithmException e){throw new Failure("Не удалось проверить контрольную сумму APK",false,true);}
 }
 private static void discard(File part)throws IOException{if(part.exists()&&!part.delete())throw new Failure("Не удалось удалить неполный APK",false,false);}
 public static String explain(Exception e){if(e instanceof SocketTimeoutException)return "Сервер не ответил вовремя. Проверьте подключение и повторите скачивание.";if(e instanceof UnknownHostException)return "Не удалось найти сервер обновлений. Проверьте подключение к интернету.";if(e instanceof SSLException)return "Не удалось установить защищённое соединение с сервером обновлений.";if(e instanceof Failure)return e.getMessage();if(e instanceof EOFException||e instanceof SocketException)return "Соединение с сервером прервано. Повторите попытку.";return "Не удалось завершить загрузку. Проверьте подключение и свободное место.";}
}
