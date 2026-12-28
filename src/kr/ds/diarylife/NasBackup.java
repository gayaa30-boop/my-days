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
 static volatile long sent,totalBytes;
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
 static String status(Context c){SharedPreferences p=prefs(c);JSONObject j=new JSONObject();try{j.put("configured",configured(c));j.put("verified",configured(c)&&p.getBoolean("verified",false));j.put("url",p.getString("url",""));j.put("auto",p.getBoolean("auto",false));j.put("wifi",wifi(c));j.put("running",running);j.put("progress",progress);j.put("sent",sent);j.put("total",totalBytes);j.put("failed",p.getBoolean("failed",false));j.put("history",p.getString("history",""));j.put("message",p.getString("message",""));j.put("last",p.getString("last",""));}catch(Exception ignored){}return j.toString();}
 static void message(Context c,String s){prefs(c).edit().putString("message",s).apply();}
 static String error(Exception e){if(e instanceof javax.net.ssl.SSLException)return "HTTPS 인증서를 확인하세요.";if(e instanceof java.net.UnknownHostException)return "NAS 주소를 찾지 못했습니다. 네트워크와 VPN 연결을 확인하세요.";if(e instanceof java.net.SocketTimeoutException)return "NAS 응답 시간이 초과되었습니다.";if(e instanceof DavError)return e.getMessage();if(e instanceof FileNotFoundException)return "백업 파일 또는 저장 공간을 확인하세요.";if(e instanceof IOException&&e.getMessage()!=null){String detail=e.getMessage();if(detail.contains("ENOSPC"))return "기기 저장 공간이 부족합니다.";if(detail.startsWith("첨부")||detail.startsWith("백업 중")||detail.startsWith("중복 일기"))return detail;}return "연결 또는 백업 실패. 주소, 권한, 네트워크를 확인하세요.";}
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
 static void connect(Context c,String url,String user,String pass)throws Exception{synchronized(LOCK){SharedPreferences p=prefs(c);Dav dav=new Dav(url,user,pass);dav.probe();String normalized=dav.base.toString();boolean same=p.getString("url","").equals(normalized)&&p.getString("user","").equals(user);SharedPreferences.Editor e=p.edit().putString("url",normalized).putString("user",user).putString("secret",encrypt(pass)).putBoolean("verified",true).putBoolean("failed",false).putString("message","연결 확인 완료");if(!same)e.remove("history").remove("failed").remove("last").remove("lastFingerprint");e.commit();schedule(c);}}
 static void disconnect(Context c){if(running)return;sent=totalBytes=0;prefs(c).edit().remove("secret").remove("failed").remove("history").remove("url").remove("user").remove("last").remove("lastFingerprint").remove("message").putBoolean("auto",false).putBoolean("verified",false).apply();schedule(c);}
 static boolean network(Context c){ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);NetworkCapabilities n=cm.getNetworkCapabilities(cm.getActiveNetwork());if(n==null)return false;if(!wifi(c)||n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return true;if(n.hasTransport(NetworkCapabilities.TRANSPORT_VPN))for(Network net:cm.getAllNetworks()){NetworkCapabilities nc=cm.getNetworkCapabilities(net);if(nc!=null&&nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))return true;}return false;}
 static void schedule(Context c){JobScheduler js=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);if(!configured(c)||!prefs(c).getBoolean("auto",false)){js.cancel(JOB);js.cancel(PERIODIC);return;}if(js.getPendingJob(PERIODIC)==null)js.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,NasJobService.class)).setRequiredNetworkType(wifi(c)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).setPeriodic(24*60*60*1000L).setPersisted(true).build());if(js.getPendingJob(JOB)!=null)return;js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,NasJobService.class)).setRequiredNetworkType(wifi(c)?JobInfo.NETWORK_TYPE_UNMETERED:JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(60*60*1000L).setBackoffCriteria(60000,JobInfo.BACKOFF_POLICY_EXPONENTIAL).setPersisted(true).build());}
 static void reschedule(Context c){JobScheduler js=(JobScheduler)c.getSystemService(Context.JOB_SCHEDULER_SERVICE);js.cancel(JOB);js.cancel(PERIODIC);schedule(c);}
 static String hash(InputStream in)throws Exception{MessageDigest d=MessageDigest.getInstance("SHA-256");byte[] b=new byte[128*1024];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();d.update(b,0,n);}StringBuilder s=new StringBuilder();for(byte x:d.digest())s.append(String.format(Locale.US,"%02x",x&255));return s.toString();}
 static String hash(byte[] b)throws Exception{return hash(new ByteArrayInputStream(b));}
 static boolean safe(String n){return n.matches("[a-zA-Z0-9_-]+\\.[a-zA-Z0-9]+");}
 static volatile boolean importing=false;
 static Dav client(Context c)throws Exception{SharedPreferences p=prefs(c);return new Dav(p.getString("url",""),p.getString("user",""),password(c));}
 static String encoded(String name){return new HttpUrl.Builder().scheme("https").host("example.invalid").addPathSegment(name).build().encodedPath().substring(1);}
 static List<String> list(Context c,String folder)throws Exception{
  Dav d=client(c);List<String> found=new ArrayList<>();HttpUrl target=d.url(folder);
  try(Response r=d.request("PROPFIND",folder,RequestBody.create("<?xml version='1.0'?><propfind xmlns='DAV:'><prop><resourcetype/></prop></propfind>",MediaType.parse("application/xml")),"Depth","1")){
   d.require(r);org.xmlpull.v1.XmlPullParser x=android.util.Xml.newPullParser();x.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES,true);x.setInput(r.body().byteStream(),"UTF-8");
   for(int event=x.getEventType();event!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT;event=x.nextToken()){
    if(event==org.xmlpull.v1.XmlPullParser.DOCDECL)throw new IOException("WebDAV 응답 오류");
    if(event==org.xmlpull.v1.XmlPullParser.START_TAG&&"DAV:".equals(x.getNamespace())&&"href".equals(x.getName())){
     HttpUrl u=target.resolve(x.nextText());if(u==null||!target.scheme().equals(u.scheme())||!target.host().equals(u.host())||target.port()!=u.port())continue;
     String prefix=target.encodedPath();if(!u.encodedPath().startsWith(prefix))continue;
     String remaining=u.encodedPath().substring(prefix.length());if(remaining.isEmpty()||remaining.contains("/"))continue;
     String name=u.pathSegments().get(u.pathSegments().size()-1);if((name.toLowerCase(Locale.ROOT).endsWith(".zip")||folder.equals("Backup/")&&name.endsWith(".mdparts"))&&!name.contains("/")&&!name.contains("\\")&&!name.startsWith(".")&&!found.contains(name))found.add(name);
    }
   }
  }
  Collections.sort(found,Collections.reverseOrder());return found;
 }
 static void download(Context c,String folder,String name,File out,BackupZip.Progress p)throws Exception{
  Dav d=client(c);if(name.endsWith(".mdparts")){join(d,folder+encoded(name),out,p);return;}try(Response r=d.request("GET",folder+encoded(name),null)){d.require(r);long size=r.body().contentLength(),count=0;if(size>BackupZip.LIMIT||size>out.getUsableSpace())throw new IOException("저장 공간이 부족합니다.");try(InputStream in=r.body().byteStream();FileOutputStream os=new FileOutputStream(out)){byte[] b=new byte[256*1024];int n;while((n=in.read(b))!=-1){count+=n;if(count>BackupZip.LIMIT)throw new IOException("ZIP 용량 한도 초과");os.write(b,0,n);p.update(count,size,"NAS ZIP 다운로드");}os.getFD().sync();}if(size>=0&&count!=size)throw new IOException("다운로드가 완료되지 않았습니다.");}
 }
 // WebDAV PUT need not support ranges. Publish a small descriptor only after all parts verify.
 static final int PART=64*1024*1024;
 static String part(String digest,int index){return "Backup/my-days-"+digest+"-"+index+".part";}
 static void join(Dav d,String path,File out,BackupZip.Progress p)throws Exception{
  String digest;long size;
  try(Response r=d.request("GET",path,null)){
   d.require(r);JSONObject meta=new JSONObject(r.peekBody(1024).string());
   digest=meta.getString("sha256");size=meta.getLong("size");
   if(!digest.matches("[0-9a-f]{64}")||size<=PART||size>BackupZip.LIMIT||meta.getInt("part")!=PART)throw new DavError("분할 백업 정보 오류");
   if(size>out.getUsableSpace())throw new DavError("저장 공간이 부족합니다.");
  }
  MessageDigest check=MessageDigest.getInstance("SHA-256");
  try(FileOutputStream disk=new FileOutputStream(out)){
   byte[] buf=new byte[256*1024];long done=0;
   for(int i=0;done<size;i++){
    long end=Math.min(size,done+PART);
    try(Response r=d.request("GET",part(digest,i),null)){
     d.require(r);InputStream in=r.body().byteStream();int n;
     while((n=in.read(buf))!=-1){
      if(done+n>end)throw new DavError("분할 파일 크기 오류");
      check.update(buf,0,n);disk.write(buf,0,n);done+=n;p.update(done,size,"분할 백업 다운로드");
     }
     if(done!=end)throw new DavError("분할 파일 누락");
    }
   }
   disk.getFD().sync();
  }
  StringBuilder hex=new StringBuilder();for(byte b:check.digest())hex.append(String.format(Locale.US,"%02x",b&255));
  if(!digest.equals(hex.toString()))throw new DavError("분할 백업 무결성 확인 실패");
 }
 static RequestBody range(java.util.function.BooleanSupplier online,File source,long start,long length){
  return new RequestBody(){
   public MediaType contentType(){return BIN;}
   public long contentLength(){return length;}
   public void writeTo(okio.BufferedSink sink)throws IOException{
    try(RandomAccessFile in=new RandomAccessFile(source,"r")){
     in.seek(start);byte[] buf=new byte[256*1024];long pos=0;
     while(pos<length){
      if(Thread.currentThread().isInterrupted()||!online.getAsBoolean())throw new InterruptedIOException();
      int n=(int)Math.min(buf.length,length-pos);in.readFully(buf,0,n);sink.write(buf,0,n);
      pos+=n;sent=start+pos;progress=30+(int)(65*sent/totalBytes);
     }
    }
   }
  };
 }
 static void uploadParts(java.util.function.BooleanSupplier online,Dav dav,File zip,String digest,String name)throws Exception{
  try(FileInputStream in=new FileInputStream(zip)){
   byte[] buf=new byte[256*1024];
   for(int i=0;sent<totalBytes;i++){
    if(!online.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    long start=sent,len=Math.min(PART,totalBytes-start);
    String path=part(digest,i);MessageDigest md=MessageDigest.getInstance("SHA-256");
    for(long left=len;left>0;){
     int n=in.read(buf,0,(int)Math.min(left,buf.length));if(n<0)throw new EOFException();
     md.update(buf,0,n);left-=n;
    }
    StringBuilder hex=new StringBuilder();for(byte b:md.digest())hex.append(String.format(Locale.US,"%02x",b&255));
    String sha=hex.toString();
    if(!sha.equals(dav.remoteHash(path)))dav.putVerified(path,range(online,zip,start,len),sha);
    sent=start+len;progress=30+(int)(65*sent/totalBytes);
   }
  }
  byte[] meta=new JSONObject().put("sha256",digest).put("size",totalBytes).put("part",PART).toString().getBytes("UTF-8");
  dav.putVerified(name+".mdparts",RequestBody.create(meta,BIN),hash(meta));
 }
 static void record(Context c,String result,boolean failed){
  SharedPreferences p=prefs(c);String now=new java.text.SimpleDateFormat("yyyy.MM.dd HH:mm",Locale.KOREA).format(new Date());
  StringBuilder history=new StringBuilder(now+" · "+result);
  String[] previous=p.getString("history","").split("\n");
  for(int i=0;i<Math.min(9,previous.length);i++)if(!previous[i].isEmpty())history.append("\n").append(previous[i]);
  p.edit().putBoolean("failed",failed).putString("message",result).putString("history",history.toString()).apply();
 }
 static boolean run(Context c){return run(c,false);}
 static boolean run(Context c,boolean manual){
  synchronized(LOCK){if(running||importing)return false;if(!configured(c))return false;sent=totalBytes=0;if(!network(c)){record(c,wifi(c)?"Wi-Fi 연결 대기":"네트워크 연결 대기",true);return false;}running=true;progress=0;}
  File zip=null;String tmp=null;Dav dav=null;
  try{
   SharedPreferences p=prefs(c);File data=new File(c.getFilesDir(),"diary"),media=new File(data,"media"),db=new File(data,"entries.json");
   byte[] raw;if(db.isFile()){try(FileInputStream in=new android.util.AtomicFile(db).openRead();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){MainActivity.copy(in,bytes);raw=bytes.toByteArray();}}else raw="[]".getBytes("UTF-8");
   String favorites=c.getSharedPreferences("MainActivity",0).getString("favoriteActivities","[\"drink\",\"heart\"]");
   String fingerprint=hash((hash(raw)+favorites).getBytes("UTF-8"));
   if(!manual&&fingerprint.equals(p.getString("lastFingerprint","")))return true;
   dav=client(c);dav.directory("Backup/");
   zip=new File(c.getCacheDir(),"nas-resume.zip");
   String digest=p.getString("resumeHash","");
   boolean resume=zip.isFile()&&fingerprint.equals(p.getString("resumeId",""));
   if(resume)try(InputStream in=new FileInputStream(zip)){resume=digest.equals(hash(in));}
   if(!resume){
    p.edit().remove("resumeId").commit();
    message(c,"ZIP 만드는 중");
    JourneyBackup.write(new FileOutputStream(zip),new JSONArray(new String(raw,"UTF-8")),media,favorites,(done,total,phase)->{
     if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();progress=(int)(30*done/Math.max(1,total));
    });
    try(InputStream in=new FileInputStream(zip)){digest=hash(in);}
    p.edit().putString("resumeId",fingerprint).putString("resumeHash",digest).commit();
   }
   if(!network(c))throw new InterruptedIOException();
   totalBytes=zip.length();if(totalBytes>BackupZip.LIMIT)throw new DavError("ZIP 용량 한도 초과");
   String name="Backup/my-days-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+"-"+UUID.randomUUID().toString().substring(0,8)+".zip";
   message(c,"NAS 업로드 중");
   if(totalBytes>PART)uploadParts(()->network(c),dav,zip,digest,name);
   else{
   tmp=name+".part-"+UUID.randomUUID();RequestBody body=range(()->network(c),zip,0,totalBytes);
   try(Response r=dav.request("PUT",tmp,body)){dav.require(r);}
   progress=96;message(c,"NAS 백업 무결성 확인 중");if(!digest.equals(dav.remoteHash(tmp)))throw new DavError("파일 무결성 확인 실패");
   if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
   try(Response r=dav.request("MOVE",tmp,null,"Destination",dav.url(name).toString(),"Overwrite","F")){dav.require(r);}tmp=null;
   }
   zip.delete();record(c,"백업 완료 · "+((totalBytes+1023)/1024)+" KB",false);
   p.edit().remove("resumeId").putBoolean("verified",true).putString("last",new java.text.SimpleDateFormat("yyyy.MM.dd HH:mm",Locale.KOREA).format(new Date())).putString("lastFingerprint",fingerprint).putString("message","백업 완료").apply();progress=100;return true;
  }catch(Exception e){record(c,e instanceof InterruptedIOException?"백업 중단 또는 연결 끊김":error(e),true);return false;}
  finally{if(tmp!=null&&dav!=null)dav.remove(tmp);if(zip!=null&&!prefs(c).contains("resumeId"))zip.delete();activeCall=null;running=false;}
 }
}
