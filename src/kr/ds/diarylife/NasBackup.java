package kr.ds.diarylife;

import android.content.*;
import android.app.job.*;
import android.net.*;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import okhttp3.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class NasBackup {
 static final int JOB=16230, PERIODIC=16231;
 static final String KEY="mydays-nas-v1";
 static final Object LOCK=new Object();
 static volatile boolean running=false;
 static volatile int progress=0;
 static volatile Call activeCall;
 static final OkHttpClient HTTP=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).connectTimeout(25,TimeUnit.SECONDS).readTimeout(90,TimeUnit.SECONDS).writeTimeout(90,TimeUnit.SECONDS).build();
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("nas_backup",0);}
 static boolean configured(Context c){return prefs(c).contains("secret");}
 static boolean wifi(Context c){return prefs(c).getBoolean("wifi",true);}
 static SecretKey key() throws Exception {
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  if(!ks.containsAlias(KEY)){KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();}
  return (SecretKey)ks.getKey(KEY,null);
 }
 static String encrypt(String pass)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());return Base64.encodeToString(c.getIV(),2)+":"+Base64.encodeToString(c.doFinal(pass.getBytes("UTF-8")),2);}
 static String password(Context c)throws Exception{String[] s=prefs(c).getString("secret","").split(":");if(s.length!=2)throw new IOException("NAS 연결이 필요합니다.");Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(s[0],2)));return new String(cipher.doFinal(Base64.decode(s[1],2)),"UTF-8");}
 static String status(Context c){SharedPreferences p=prefs(c);JSONObject j=new JSONObject();try{j.put("configured",configured(c));j.put("verified",configured(c)&&p.getBoolean("verified",false));j.put("url",p.getString("url",""));j.put("auto",p.getBoolean("auto",false));j.put("wifi",wifi(c));j.put("running",running);j.put("progress",progress);j.put("message",p.getString("message",""));j.put("last",p.getString("last",""));}catch(Exception ignored){}return j.toString();}
 static void message(Context c,String s){prefs(c).edit().putString("message",s).apply();}
 static String error(Exception e){if(e instanceof javax.net.ssl.SSLException)return "HTTPS 인증서를 확인하세요.";if(e instanceof java.net.UnknownHostException)return "NAS 주소를 확인하세요.";if(e instanceof java.net.SocketTimeoutException)return "NAS 응답 시간이 초과되었습니다.";if(e instanceof DavError)return e.getMessage();return "연결 또는 백업 실패. 주소, 권한, 네트워크를 확인하세요.";}
 static final class DavError extends IOException{DavError(String s){super(s);}}
 static HttpUrl normalize(String s)throws Exception{HttpUrl u=HttpUrl.parse(s.trim());if(u==null||!u.isHttps()||!u.username().isEmpty()||!u.password().isEmpty()||u.query()!=null||u.fragment()!=null||u.encodedPath().equals("/"))throw new DavError("HTTPS 공유 폴더 주소를 입력하세요.");return u.encodedPath().endsWith("/")?u:u.newBuilder().addPathSegment("").build();}
 static final MediaType BIN=MediaType.parse("application/octet-stream");
 static final RequestBody EMPTY=RequestBody.create(new byte[0],BIN);
 static class Dav{
  final HttpUrl base;final String auth;
  Dav(String url,String user,String pass)throws Exception{base=normalize(url);if(user.trim().isEmpty()||pass.isEmpty())throw new DavError("아이디와 비밀번호를 입력하세요.");auth=okhttp3.Credentials.basic(user,pass,java.nio.charset.StandardCharsets.UTF_8);}
  HttpUrl url(String path){return path.isEmpty()?base:base.resolve(path);}
  Response request(String method,String path,RequestBody body,String...headers)throws IOException{Request.Builder b=new Request.Builder().url(url(path)).header("Authorization",auth).method(method,body);for(int i=0;i<headers.length;i+=2)b.header(headers[i],headers[i+1]);Call call=HTTP.newCall(b.build());if(running)activeCall=call;return call.execute();}
  void require(Response r)throws IOException{if(!r.isSuccessful())throw new DavError("NAS 응답 "+r.code()+" — 주소 또는 권한 확인");}
  void probe()throws Exception{try(Response r=request("PROPFIND","",EMPTY,"Depth","0")){require(r);}String a=".mydays-check-"+UUID.randomUUID(),b=a+"-moved";byte[] value=UUID.randomUUID().toString().getBytes("UTF-8");try{try(Response r=request("PUT",a,RequestBody.create(value,BIN))){require(r);}try(Response r=request("MOVE",a,null,"Destination",url(b).toString(),"Overwrite","F")){require(r);}try(Response r=request("GET",b,null)){require(r);if(!Arrays.equals(value,r.body().bytes()))throw new DavError("NAS 파일 검증 실패");}}finally{remove(a);remove(b);}}
  void remove(String own){try(Response r=request("DELETE",own,null)){}catch(Exception ignored){}}
  void directory(String p)throws Exception{try(Response r=request("MKCOL",p,EMPTY)){if(r.code()!=405)require(r);else try(Response check=request("PROPFIND",p,EMPTY,"Depth","0")){require(check);}}}
  JSONObject manifest()throws Exception{try(Response r=request("GET","backup.json",null)){if(r.code()==404)return new JSONObject();require(r);JSONObject j=new JSONObject(r.body().string());if(j.optInt("format")!=1||j.optJSONObject("files")==null)throw new DavError("기존 backup.json 형식이 달라 덮어쓰지 않았습니다.");return j.getJSONObject("files");}}
  String remoteHash(String path)throws Exception{try(Response r=request("GET",path,null)){if(r.code()==404)return "";require(r);try(InputStream in=r.body().byteStream()){return hash(in);}}}
  void putVerified(String path,RequestBody body,String sha)throws Exception{String tmp=path+".part-"+UUID.randomUUID();try{try(Response r=request("PUT",tmp,body)){require(r);}if(!sha.equals(remoteHash(tmp)))throw new DavError("파일 무결성 확인 실패");try(Response r=request("MOVE",tmp,null,"Destination",url(path).toString(),"Overwrite","T")){require(r);}}finally{remove(tmp);}}
 }
 static void connect(Context c,String url,String user,String pass)throws Exception{synchronized(LOCK){SharedPreferences p=prefs(c);Dav dav=new Dav(url,user,pass);dav.probe();String normalized=dav.base.toString();boolean same=p.getString("url","").equals(normalized)&&p.getString("user","").equals(user);SharedPreferences.Editor e=p.edit().putString("url",normalized).putString("user",user).putString("secret",encrypt(pass)).putBoolean("verified",true).putString("message","연결 확인 완료");if(!same)e.remove("last");e.commit();schedule(c);}}
 static void disconnect(Context c){if(running)return;prefs(c).edit().remove("secret").remove("url").remove("user").remove("last").remove("message").putBoolean("auto",false).putBoolean("verified",false).apply();schedule(c);}
 static boolean network(Context c){ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());return n!=null&&(!wifi(c)||n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));}
 static void schedule(Context c){JobScheduler js=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(!configured(c)||!prefs(c).getBoolean("auto",false)){js.cancel(JOB);js.cancel(PERIODIC);return;}if(js.getPendingJob(PERIODIC)==null)js.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,NasJobService.class)).setRequiredNetworkType(wifi(c)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build());if(js.getPendingJob(JOB)!=null)return;js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,NasJobService.class)).setRequiredNetworkType(wifi(c)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(10000).setBackoffCriteria(60000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build());}
 static void reschedule(Context c){JobScheduler js=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);js.cancel(JOB);js.cancel(PERIODIC);schedule(c);}
 static String hash(InputStream in)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");byte[] b=new byte[128*1024];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();d.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte x:d.digest())s.append(String.format(Locale.US,"%02x",x&255));return s.toString();}
 static String hash(byte[] b)throws Exception{return hash(new ByteArrayInputStream(b));}
 static boolean safe(String n){return n.matches("[a-zA-Z0-9_-]+\\.[a-zA-Z0-9]+");}
 static class Item{String path;File file;byte[] bytes;Item(String p,File f){path=p;file=f;}Item(String p,byte[] b){path=p;bytes=b;}long size(){return file==null?bytes.length:file.length();}RequestBody body(){return file==null?RequestBody.create(bytes,BIN):RequestBody.create(file,BIN);}}
 static boolean run(Context c){
  synchronized(LOCK){
   if(!configured(c))return true;if(!network(c)){message(c,wifi(c)?"Wi-Fi 연결 대기":"네트워크 연결 대기");return false;}
   running=true;progress=0;message(c,"백업 준비 중");
   try{
    SharedPreferences p=prefs(c);Dav dav=new Dav(p.getString("url",""),p.getString("user",""),password(c));
    JSONObject manifest=dav.manifest();dav.directory("diaries/");dav.directory("photos/");dav.directory("videos/");
    File data=new File(c.getFilesDir(),"diary"),media=new File(data,"media"),db=new File(data,"entries.json");
    JSONArray entries=db.isFile()?new JSONArray(new String(MainActivity.read(db),"UTF-8")):new JSONArray();
    LinkedHashMap<String,Item> items=new LinkedHashMap<>();
    for(int i=0;i<entries.length();i++){
     JSONObject e=entries.getJSONObject(i);String id=e.getString("id");if(!id.matches("[a-zA-Z0-9_-]+"))throw new DavError("일기 ID 형식 오류");
     JSONArray ms=e.optJSONArray("media");if(ms!=null)for(int j=0;j<ms.length();j++){JSONObject m=ms.getJSONObject(j);String name=m.optString("name"),thumb=m.optString("thumb");if(!safe(name))throw new DavError("첨부 파일 이름 오류");File f=new File(media,name);if(!f.isFile())throw new DavError("첨부 원본이 없어 백업을 중단했습니다.");String path=("video".equals(m.optString("kind"))?"videos/":"photos/")+name;items.put(path,new Item(path,f));if(safe(thumb)&&new File(media,thumb).isFile())items.put("photos/"+thumb,new Item("photos/"+thumb,new File(media,thumb)));}
     byte[] b=e.toString().getBytes("UTF-8");items.put("diaries/"+id+".json",new Item("diaries/"+id+".json",b));
    }
    int count=0,changed=0;SharedPreferences hashes=c.getSharedPreferences("nas_hash_cache",0);SharedPreferences.Editor cache=hashes.edit();
    for(Item item:items.values()){
     if(Thread.currentThread().isInterrupted()||!network(c))throw new InterruptedIOException();
     String cacheKey=item.file==null?"":item.file.getName()+":"+item.size()+":"+item.file.lastModified(),sha=cacheKey.isEmpty()?"":hashes.getString(cacheKey,"");
     if(sha.isEmpty()){if(item.file!=null){try(InputStream in=new FileInputStream(item.file)){sha=hash(in);}cache.putString(cacheKey,sha);}else sha=hash(item.bytes);}
     JSONObject old=manifest.optJSONObject(item.path);
     if(old==null||!sha.equals(old.optString("sha256"))||old.optLong("size")!=item.size()){
      if(!sha.equals(dav.remoteHash(item.path)))dav.putVerified(item.path,item.body(),sha);
      JSONObject m=new JSONObject();m.put("sha256",sha);m.put("size",item.size());manifest.put(item.path,m);changed++;
     }
     progress=(int)(++count*100L/Math.max(1,items.size()));message(c,"백업 중 "+count+" / "+items.size());
    }
    cache.apply();
    if(changed>0||items.isEmpty()){JSONObject j=new JSONObject();j.put("format",1);j.put("files",manifest);byte[] b=j.toString().getBytes("UTF-8");dav.putVerified("backup.json",RequestBody.create(b,BIN),hash(b));}
    p.edit().putBoolean("verified",true).putString("last",new java.text.SimpleDateFormat("yyyy.MM.dd HH:mm",Locale.KOREA).format(new Date())).putString("message","백업 완료 · 변경 "+changed+"개").apply();progress=100;return true;
   }catch(Exception e){prefs(c).edit().putBoolean("verified",false).putString("message",error(e)).apply();return false;}
   finally{running=false;activeCall=null;}
  }
 }
}
