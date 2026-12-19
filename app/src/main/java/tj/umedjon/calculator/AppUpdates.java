package tj.umedjon.calculator;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.ClipData;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** SmartVoice's stable-channel protocol and resumable transport, with native calculator UI. */
public final class AppUpdates {
    public static final String AUTO="updates_auto_check";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final UpdateTransport transport=new UpdateTransport();
    private UpdateTransport.Cancel task;
    private ProgressDialog progress;
    private AlertDialog offer;
    private boolean active,destroyed,awaitingPermission,visitChecked;
    private int offeredCode;
    private final Runnable poll=this::pollUpdates;
    private void pollUpdates(){if(active&&prefs.getBoolean(AUTO,true)){check(false);schedulePoll();}}
    public AppUpdates(Activity activity){this.activity=activity;prefs=activity.getSharedPreferences("calculator",0);}
    private int code()throws Exception{return activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionCode;}
    public void resumed(){
        active=true;
        if(awaitingPermission){awaitingPermission=false;if(Build.VERSION.SDK_INT<26||activity.getPackageManager().canRequestPackageInstalls())installSaved();return;}
        if(!visitChecked&&prefs.getBoolean(AUTO,true)){visitChecked=true;check(false);}
        schedulePoll();
    }
    public void paused(){active=false;visitChecked=false;offeredCode=0;main.removeCallbacks(poll);cancelTask();if(offer!=null){offer.dismiss();offer=null;}}
    public void destroy(){destroyed=true;paused();worker.shutdownNow();main.removeCallbacksAndMessages(null);}
    public void preferenceChanged(){if(!prefs.getBoolean(AUTO,true))main.removeCallbacks(poll);else if(active){check(false);schedulePoll();}}
    private void schedulePoll(){main.removeCallbacks(poll);if(active&&prefs.getBoolean(AUTO,true))main.postDelayed(poll,60000);}
    private boolean visible(){return active&&!destroyed&&!activity.isFinishing()&&!activity.isDestroyed();}
    /** Rounded, theme-coloured window so update dialogs match the active theme. */
    private AlertDialog style(AlertDialog dialog){return activity instanceof MainActivity?((MainActivity)activity).styleDialog(dialog):dialog;}
    private void message(String title,String text){if(visible())style(new AlertDialog.Builder(activity).setTitle(title).setMessage(text).setPositiveButton("Хорошо",null).create()).show();}
    private void dismissProgress(){if(progress!=null){progress.dismiss();progress=null;}}
    private void cancelTask(){if(task!=null){task.cancel();task=null;}dismissProgress();}
    private UpdateTransport.Cancel begin(String title,boolean show){
        UpdateTransport.Cancel cancel=new UpdateTransport.Cancel();task=cancel;
        if(show){
            progress=new ProgressDialog(activity);progress.setTitle(title);progress.setMessage("Подключение к серверу…");
            progress.setCancelable(true);progress.setCanceledOnTouchOutside(false);
            progress.setOnCancelListener(d->cancelTask());progress.setButton(-2,"Отмена",(d,w)->cancelTask());progress.show();
        }
        return cancel;
    }
    private final UpdateTransport.Listener silent=new UpdateTransport.Listener(){
        public void phase(String text){}public void progress(long a,long b,long c,long d){}public void event(String stage,String details){}
    };
    private void complete(UpdateTransport.Cancel cancel,Runnable callback){
        main.post(()->{if(task!=cancel||cancel.get()||!visible())return;task=null;dismissProgress();callback.run();});
    }
    public void check(boolean manual){
        if(!visible())return;
        if(task!=null){if(!manual)return;message("Обновления","Дождитесь завершения текущей проверки или скачивания.");return;}
        UpdateTransport.Cancel cancel=begin("Проверка обновлений",manual);
        worker.execute(()->{
            try{
                byte[] bytes;boolean channel=true;
                try{bytes=transport.fastMetadata(UpdateSpec.CHANNEL_URL+"?check="+(System.currentTimeMillis()/60000L),cancel,silent);}
                catch(IOException e){cancel.check();bytes=null;}
                if(bytes==null){channel=false;bytes=transport.metadata(UpdateSpec.URL,cancel,silent);}
                UpdateSpec spec=null;
                if(bytes!=null){String json=new String(bytes,StandardCharsets.UTF_8);spec=channel?UpdateSpec.channel(json,activity.getPackageName(),code(),Integer.MAX_VALUE):UpdateSpec.parse(json,activity.getPackageName(),code(),Integer.MAX_VALUE);}
                final UpdateSpec candidate=spec;
                complete(cancel,()->{
                    if(!manual&&!prefs.getBoolean(AUTO,true))return;
                    if(candidate!=null&&candidate.minSdk>Build.VERSION.SDK_INT){if(manual)message("Обновления","Для новой версии требуется более новая версия Android.");}
                    else if(candidate!=null&&(manual||offeredCode!=candidate.code)&&(manual||activity.hasWindowFocus()))offer(candidate);
                    else if(manual)message("Обновления","Установлена последняя опубликованная версия калькулятора.");
                });
            }catch(Exception e){complete(cancel,()->{if(manual)message("Не удалось проверить обновления",UpdateTransport.explain(e));});}
        });
    }
    private void offer(UpdateSpec spec){
        if(offer!=null&&offer.isShowing())return;offeredCode=spec.code;
        offer=style(new AlertDialog.Builder(activity).setTitle("Доступна версия "+spec.version)
            .setMessage(spec.notes+"\n\nСкачать обновление? Размер: "+((spec.size+1023)/1024)+" КБ. Вычисления и настройки сохранятся."
                +(Build.VERSION.SDK_INT>=29?"\nПосле скачивания копия файла появится в папке «Загрузки».":""))
            .setPositiveButton("Скачать и установить",(d,w)->download(spec)).setNegativeButton("Позже",null).create());offer.show();
    }
    private File directory()throws IOException {File dir=new File(activity.getFilesDir(),"updates");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Не удалось подготовить папку обновлений");return dir;}
    private void download(UpdateSpec spec){
        if(task!=null||!visible())return;
        UpdateTransport.Cancel cancel=begin("Скачивание версии "+spec.version,true);
        worker.execute(()->{
            try{
                File dir=directory(),part=new File(dir,spec.hash+".part"),apk=new File(dir,spec.hash+".apk");
                // Bound disk use to this candidate and its resumable partial file.
                File[] old=dir.listFiles();if(old!=null)for(File f:old)if(!f.equals(part)&&!f.equals(apk))f.delete();
                if(!apk.isFile()){
                    transport.download(spec,part,cancel,new UpdateTransport.Listener(){
                        long last;
                        public void event(String stage,String details){}
                        public void phase(String text){main.post(()->{if(task==cancel&&progress!=null)progress.setMessage(text);});}
                        public void progress(long stored,long size,long transferred,long elapsed){long now=System.currentTimeMillis();if(now-last<1000&&stored!=size)return;last=now;main.post(()->{if(task==cancel&&progress!=null)progress.setMessage("Скачано "+(stored*100/size)+" процентов. "+(stored/1024)+" из "+((size+1023)/1024)+" КБ");});}
                    });
                    verify(part,spec);cancel.check();if(!part.renameTo(apk))throw new IOException("Не удалось сохранить APK");
                } else {try{verify(apk,spec);}catch(Exception invalid){apk.delete();throw invalid;}}
                cancel.check();
                // A readable copy in the shared Downloads folder is best effort; installation always uses the app's own verified copy.
                try{saveToDownloads(apk,spec);}catch(Exception ignored){}
                prefs.edit().putString("updates_pending",metadata(spec)).commit();
                complete(cancel,()->launchInstall(spec));
            }catch(Exception e){complete(cancel,()->style(new AlertDialog.Builder(activity).setTitle("Не удалось скачать обновление").setMessage(UpdateTransport.explain(e)+"\nНеполный файл можно докачать повторной попыткой.").setPositiveButton("Повторить",(d,w)->download(spec)).setNegativeButton("Позже",null).create()).show());}
        });
    }
    /** Readable named copy of the verified APK in the shared Downloads folder (Android 10+; no storage permission needed for the app's own contribution). */
    private void saveToDownloads(File apk,UpdateSpec spec)throws Exception{
        if(Build.VERSION.SDK_INT<29)return; // Older Android allows writes to the shared Downloads folder only with a storage permission, which the calculator does not request.
        String name="Calculator-UMEDJON-"+spec.version+".apk";
        String where=MediaStore.MediaColumns.DISPLAY_NAME+"=? AND "+MediaStore.MediaColumns.RELATIVE_PATH+"=?";
        String[] args={name,Environment.DIRECTORY_DOWNLOADS+"/"};
        try(Cursor c=activity.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,new String[]{MediaStore.MediaColumns._ID},where,args,null)){
            if(c!=null&&c.moveToFirst())try{activity.getContentResolver().delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0)),null,null);}catch(Exception ignored){}
        }
        ContentValues values=new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        values.put(MediaStore.MediaColumns.MIME_TYPE,"application/vnd.android.package-archive");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS);
        values.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri target=activity.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(target==null)return;
        try(OutputStream out=activity.getContentResolver().openOutputStream(target);InputStream in=new FileInputStream(apk)){byte[] block=new byte[65536];for(int n;(n=in.read(block))!=-1;)out.write(block,0,n);}
        values.clear();values.put(MediaStore.MediaColumns.IS_PENDING,0);activity.getContentResolver().update(target,values,null,null);
    }
    private String metadata(UpdateSpec s)throws Exception {
        org.json.JSONObject j=new org.json.JSONObject();j.put("schemaVersion",1).put("variant","standard").put("packageName",UpdateSpec.PACKAGE).put("signingCertificateSha256",UpdateSpec.CERT)
            .put("versionCode",s.code).put("versionName",s.version).put("minSdk",s.minSdk).put("sizeBytes",s.size).put("sha256",s.hash).put("apkUrl",s.url).put("releaseNotes",s.notes);return j.toString();
    }
    public void installSaved(){
        if(task!=null||!visible())return;
        UpdateTransport.Cancel cancel=begin("Проверка скачанного обновления",true);
        worker.execute(()->{
            try{
                String json=prefs.getString("updates_pending","");if(json.isEmpty())throw new IOException("Скачанного обновления пока нет. Нажмите «Проверить обновления».");
                UpdateSpec spec=UpdateSpec.parse(json,activity.getPackageName(),code(),Build.VERSION.SDK_INT);
                if(spec==null){prefs.edit().remove("updates_pending").apply();throw new IOException("Обновление уже установлено или недоступно для этой версии Android.");}
                verify(new File(directory(),spec.hash+".apk"),spec);cancel.check();complete(cancel,()->launchInstall(spec));
            }catch(Exception e){complete(cancel,()->message("Не удалось открыть обновление",e.getMessage()==null?"Повторите скачивание.":e.getMessage()));}
        });
    }
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();}
    private void verify(File file,UpdateSpec spec)throws Exception {
        if(!file.isFile()||file.length()!=spec.size)throw new IOException("Размер APK не совпадает с описанием");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] buffer=new byte[65536];for(int n;(n=in.read(buffer))!=-1;)digest.update(buffer,0,n);}
        if(!spec.hash.equals(hex(digest.digest())))throw new IOException("Контрольная сумма APK не совпадает");
        PackageManager pm=activity.getPackageManager();PackageInfo apk=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES),installed=pm.getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNATURES);
        if(apk==null||!UpdateSpec.PACKAGE.equals(apk.packageName)||apk.versionCode!=spec.code||!spec.version.equals(apk.versionName)||apk.versionCode<=installed.versionCode||apk.applicationInfo.minSdkVersion!=spec.minSdk)
            throw new IOException("APK не является новым обновлением калькулятора");
        if(apk.signatures==null||apk.signatures.length!=1||installed.signatures==null||installed.signatures.length!=1||!apk.signatures[0].equals(installed.signatures[0])
                ||!UpdateSpec.CERT.equals(hex(MessageDigest.getInstance("SHA-256").digest(apk.signatures[0].toByteArray()))))throw new IOException("Подпись APK не совпадает с установленным калькулятором");
    }
    private void launchInstall(UpdateSpec spec){
        if(!visible())return;
        if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
            style(new AlertDialog.Builder(activity).setTitle("Разрешить установку обновления")
                .setMessage("Разрешите калькулятору устанавливать обновления. После возвращения откроется системное окно установки.")
                .setPositiveButton("Открыть настройки",(d,w)->{try{awaitingPermission=true;activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}catch(Exception e){awaitingPermission=false;message("Установка", "Не удалось открыть настройки установки приложений.");}})
                .setNegativeButton("Позже",null).create()).show();return;
        }
        try{
            Uri uri=Uri.parse("content://"+activity.getPackageName()+".updates/"+spec.hash+".apk");
            Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("Обновление калькулятора",uri));activity.startActivity(intent);
        }catch(Exception e){message("Установка","Не удалось открыть системный установщик. Попробуйте «Установить скачанное обновление» в настройках.");}
    }
}
