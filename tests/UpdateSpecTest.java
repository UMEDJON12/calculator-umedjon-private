package tj.umedjon.calculator;
import org.json.JSONObject;
import java.io.IOException;

public final class UpdateSpecTest {
    static int checks;
    interface Job{void run()throws Exception;}
    static void check(boolean b,String s){checks++;if(!b)throw new AssertionError(s);}
    static void reject(Job j)throws Exception{try{j.run();throw new AssertionError("Accepted invalid metadata");}catch(IOException expected){checks++;}}
    static JSONObject valid()throws Exception{return new JSONObject().put("schemaVersion",1).put("packageName",UpdateSpec.PACKAGE).put("variant","standard").put("signingCertificateSha256",UpdateSpec.CERT)
        .put("versionCode",9).put("versionName","1.0.8").put("minSdk",24).put("sizeBytes",500000).put("sha256",new String(new char[64]).replace('\0','a'))
        .put("apkUrl","https://github.com/UMEDJON12/calculator-umedjon-updates/releases/download/v1.0.8/Calculator-UMEDJON-1.0.8.apk").put("ready",true).put("tagName","v1.0.8").put("publishedAt","2026-11-06T00:00:00Z");}
    static UpdateSpec parse(JSONObject j)throws Exception{return UpdateSpec.channel(j.toString(),UpdateSpec.PACKAGE,8,36);}
    public static void main(String[] args)throws Exception{
        check(parse(valid()).code==9,"New published update missing");
        check(parse(valid().put("versionCode",8))==null,"Equal version offered");
        check(parse(valid().put("versionCode",7))==null,"Downgrade offered");
        check(parse(valid().put("minSdk",37))==null,"Unsupported Android offered");
        check(parse(valid().put("testOnly",true))==null,"Test build offered");
        for(String key:new String[]{"ready","schemaVersion","packageName","variant","signingCertificateSha256","sizeBytes","sha256","tagName","publishedAt"}){
            JSONObject j=valid();j.put(key,key.equals("ready")?false:key.equals("sizeBytes")?0:key.equals("schemaVersion")?2:"");reject(()->parse(j));
        }
        for(String url:new String[]{"http://github.com/a.apk","https://evil.example/a.apk","https://github.com/other/repo/releases/download/v1/a.apk","https://github.com/UMEDJON12/calculator-umedjon-updates/releases/download/v1/../a.apk","https://user@github.com/UMEDJON12/calculator-umedjon-updates/releases/download/v1/a.apk","https://github.com/UMEDJON12/calculator-umedjon-updates/releases/download/v1/a.apk?x=1","https://github.com/UMEDJON12/calculator-umedjon-updates/releases/download/v1/a.apk#x"})reject(()->parse(valid().put("apkUrl",url)));
        reject(()->parse(valid().put("sizeBytes",268435457)));
        reject(()->UpdateSpec.parse(valid().toString(),"other.package",8,36));
        System.out.println("PASS: "+checks+" update metadata checks");
    }
}
