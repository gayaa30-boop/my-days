package kr.ds.diarylife;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.text.Html;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.*;

/** Imports a Journey export as an additive transaction, never as a restore. */
final class JourneyImporter {
 interface Commit { void write(JSONArray entries) throws Exception; }
 interface Progress { void update(String message); }
 static final long MAX_TOTAL = 64L * 1024 * 1024 * 1024;
 static final int MAX_JSON = 16 * 1024 * 1024, MAX_FILES = 200000;
 static final class Result {
  int added, updated, conflicts, skipped, photos, videos;
 }
 static final class Item {
  final String path; final File file;
  Item(String path, File file){this.path=path;this.file=file;}
 }
 static String basename(String path){return path.substring(path.lastIndexOf('/')+1);}
 static String extension(String path){String n=basename(path);int i=n.lastIndexOf('.');return i<0?"":n.substring(i+1).toLowerCase(Locale.ROOT);}
 static boolean image(String e){return Arrays.asList("jpg","jpeg","png","webp","gif","heic","heif","bmp").contains(e);}
 static boolean video(String e){return Arrays.asList("mp4","mov","m4v","3gp","webm","mkv").contains(e);}
 static String checkedPath(String name)throws IOException{
  if(name==null||name.isEmpty()||name.length()>2048||name.startsWith("/")||name.indexOf('\\')>=0||name.indexOf(':')>=0||name.indexOf(0)>=0)throw new IOException("잘못된 ZIP 경로");
  for(String p:name.split("/",-1))if(p.equals("..")||p.equals(".")||p.isEmpty())throw new IOException("잘못된 ZIP 경로");
  return name;
 }
 static String id(String original)throws Exception{
  byte[] digest=MessageDigest.getInstance("SHA-256").digest(original.getBytes(StandardCharsets.UTF_8));
  StringBuilder b=new StringBuilder("journey_");
  for(byte x:digest)b.append(String.format(Locale.ROOT,"%02x",x&255));
  return b.toString();
 }
 static boolean htmlText(String raw){return raw.matches("(?s).*<[a-zA-Z/][^>]*>.*");}
 static String legacyText(JSONObject j){
  String raw=j.optString("text","");
  return htmlText(raw)?Html.fromHtml(raw,Html.FROM_HTML_MODE_LEGACY).toString().trim():raw;
 }
 static String text(JSONObject j){
  String raw=j.optString("text","");
  // Compact uses one newline for ordinary block boundaries, while explicit BRs remain separate.
  return htmlText(raw)?Html.fromHtml(raw,Html.FROM_HTML_MODE_COMPACT).toString().trim():raw;
 }
 static boolean originalTextMatches(String local,JSONObject original){
  return local.equals(text(original))||local.equals(legacyText(original));
 }
 static boolean canReplaceLegacyText(String local,String legacy,String compact){
  return local.equals(legacy)&&!legacy.equals(compact);
 }
 static boolean normalizeImportedText(JSONObject row)throws JSONException{
  JSONObject original=row.optJSONObject("journeyOriginal");if(row.optInt("journeyTextLayoutVersion",0)>=1||original==null||!htmlText(original.optString("text","")))return false;
  String local=row.optString("text",""),compact=text(original);
  if(!local.equals(compact)&&canReplaceLegacyText(local,legacyText(original),compact))row.put("text",compact);
  row.put("journeyTextLayoutVersion",1);return true;
 }
 static JSONObject convert(JSONObject j,String identifier)throws Exception{
  long timestamp=j.getLong("date_journal");
  ZoneId zone;
  try{zone=ZoneId.of(j.optString("timezone",""));}catch(Exception ignored){zone=ZoneId.systemDefault();}
  ZonedDateTime d=Instant.ofEpochMilli(timestamp).atZone(zone);
  if(d.getYear()<1||d.getYear()>9999)throw new IOException("일기 날짜 오류");
  JSONObject out=new JSONObject();
  out.put("id",identifier);out.put("date",d.toLocalDate().toString());
  out.put("time",d.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)));
  out.put("title",j.optString("title",""));out.put("text",text(j));
  out.put("place",j.optString("address",""));
  double lat=j.optDouble("lat",Double.NaN),lon=j.optDouble("lon",Double.NaN);
  if(Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180&&(lat!=0||lon!=0)){out.put("lat",lat);out.put("lon",lon);}
  out.put("favorite",j.optBoolean("favourite",false));out.put("media",new JSONArray());
  // Preserve original HTML, exact timestamps and other Journey fields in backups, without exposing raw HTML in the UI.
  out.put("journeyOriginal",j);if(htmlText(j.optString("text","")))out.put("journeyTextLayoutVersion",1);
  return out;
 }
 static String thumbnail(File original,String ext,File stage){
  if(!video(ext)&&!ext.equals("heic")&&!ext.equals("heif")&&!ext.equals("bmp"))return "";
  File target=new File(stage,UUID.randomUUID()+"_thumb.jpg");
  Bitmap b=null;
  try{
   if(video(ext)){MediaMetadataRetriever m=new MediaMetadataRetriever();try{m.setDataSource(original.getAbsolutePath());b=android.os.Build.VERSION.SDK_INT>=27?m.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,512,512):m.getFrameAtTime();}finally{m.release();}}
   else { b=PhotoOrientation.decode(original,512); }
   if(b==null)return "";
   try(OutputStream o=new FileOutputStream(target)){if(!b.compress(Bitmap.CompressFormat.JPEG,85,o))throw new IOException();}
   return target.getName();
  }catch(Exception ignored){target.delete();return "";}finally{if(b!=null)b.recycle();}
 }
 static final class Archive {
  final Map<String,Item> assets=new HashMap<>(),byBase=new HashMap<>();
  final Set<String> ambiguous=new HashSet<>();
  final List<Item> records=new ArrayList<>();
 }
 static Archive readArchive(InputStream input,File stage,Progress progress)throws Exception{
   Archive archive=new Archive();Map<String,Item> assets=archive.assets,byBase=archive.byBase;Set<String> ambiguous=archive.ambiguous,paths=new HashSet<>();
   List<Item> records=archive.records;
   int count=0;long total=0;
   try(ZipInputStream z=new ZipInputStream(new BufferedInputStream(input,65536))){
    ZipEntry e;byte[] buf=new byte[65536];
    while((e=z.getNextEntry())!=null){
     if(e.isDirectory()){checkedPath(e.getName().substring(0,e.getName().length()-1));z.closeEntry();continue;}
     String path=checkedPath(e.getName());
     if(++count>MAX_FILES||!paths.add(path))throw new IOException("ZIP 파일 수 초과 또는 중복 경로");
     String ext=extension(path);boolean json=ext.equals("json"), attachment=image(ext)||video(ext);
     File f=(json||attachment)?new File(stage,UUID.randomUUID()+(json?".json":"."+ext)):null;
     long size=0;
     try(FileOutputStream disk=f==null?null:new FileOutputStream(f);OutputStream out=disk==null?null:new BufferedOutputStream(disk)){
      int n;while((n=z.read(buf))!=-1){size+=n;total+=n;if(total>MAX_TOTAL||(json&&size>MAX_JSON))throw new IOException("ZIP 용량 한도 초과");if(out!=null)out.write(buf,0,n);}
      if(out!=null){out.flush();disk.getFD().sync();}
     }
     z.closeEntry();
     if(json)records.add(new Item(path,f));
     else if(attachment){Item a=new Item(path,f);assets.put(path,a);String base=basename(path);if(byBase.put(base,a)!=null)ambiguous.add(base);}
     if(count%16==0)progress.update("ZIP 확인 중 · "+count+"개 파일");
    }
   }
   if(records.isEmpty())throw new IOException("Journey 일기 JSON을 찾을 수 없습니다.");
   return archive;
 }
 // Only refresh records that still match their last imported content.
 static boolean unchanged(JSONObject local,JSONObject original)throws Exception{
  if(local.has("modifiedAt"))return false;
  JSONObject base=convert(original,local.getString("id"));
  for(String field:new String[]{"date","time","title","place","lat","lon","favorite"})
   if(!local.optString(field).equals(base.optString(field)))return false;
  if(!originalTextMatches(local.optString("text"),original))return false;
  JSONArray photos=original.optJSONArray("photos"),media=local.optJSONArray("media");
  if(media==null||media.length()!=(photos==null?0:photos.length()))return false;
  return media.length()==0||media.toString().equals(local.optString("journeyMediaSnapshot"));
 }
 /** Commit one fully verified diary at a time; reselecting the same ZIP skips committed IDs. */
 static Result run(BackupZip archive,File stage,File media,JSONArray existing,Commit commit,BackupZip.Progress progress)throws Exception{
  if(!stage.mkdir())throw new IOException("임시 폴더 생성 실패");
  Map<String,Integer> positions=new HashMap<>();Set<String> seen=new HashSet<>();Result result=new Result();
  JSONArray merged=new JSONArray();for(int i=0;i<existing.length();i++){JSONObject r=existing.getJSONObject(i);merged.put(r);positions.put(r.getString("id"),i);}
  // Verify diary metadata and attachments before writing any new diary.
  List<ZipEntry> pending=new ArrayList<>();long total=0;
  try{
   for(int i=0;i<archive.journals.size();i++){
    final int checked=i;ZipEntry record=archive.journals.get(i);progress.update(i,archive.journals.size(),"일기 목록 확인");
    JSONObject j=new JSONObject(new String(archive.json(record,MAX_JSON,(a,b,c)->progress.update(checked,archive.journals.size(),"일기 목록 확인")),StandardCharsets.UTF_8));
    if(!j.has("date_journal")||j.isNull("id")||j.optString("id").trim().isEmpty())throw new IOException("Journey 일기 형식 오류");
    String identifier=id(j.getString("id"));if(!seen.add(identifier))throw new IOException("ZIP 안에 중복 일기 ID가 있습니다.");
    Integer pos=positions.get(identifier);
    if(pos!=null){
     JSONObject local=merged.getJSONObject(pos),original=local.optJSONObject("journeyOriginal");
     if(original==null||j.optLong("date_modified",0)<=original.optLong("date_modified",original.optLong("date_journal"))){result.skipped++;continue;}
     if(!unchanged(local,original)){result.conflicts++;continue;}
    }
    JSONArray refs=j.optJSONArray("photos");if(j.has("photos")&&!j.isNull("photos")&&refs==null)throw new IOException("첨부 목록 형식 오류");
    if(refs!=null)for(int k=0;k<refs.length();k++){Object ref=refs.get(k);if(!(ref instanceof String))throw new IOException("지원하지 않는 첨부 목록");long size=archive.attachment(record,(String)ref).getSize();if(size>BackupZip.LIMIT-total)throw new IOException("첨부 용량 한도 초과");total+=size;}
    pending.add(record);
   }
   long done=0;int index=0;
   for(ZipEntry record:pending){
    final long at=done,all=total;progress.update(done,total,"일기 가져오기 "+(++index)+"/"+pending.size());
    JSONObject j=new JSONObject(new String(archive.json(record,MAX_JSON,(a,b,c)->progress.update(at,all,"일기 정보 확인")),StandardCharsets.UTF_8));
    String identifier=id(j.getString("id"));JSONObject entry=convert(j,identifier);
    JSONArray refs=j.optJSONArray("photos"),list=entry.getJSONArray("media");List<File> moved=new ArrayList<>();boolean committed=false;int photos=0,videos=0;
    try{
     if(refs!=null)for(int k=0;k<refs.length();k++){
      ZipEntry z=archive.attachment(record,refs.getString(k));String ext=extension(z.getName());boolean isVideo=video(ext);
      File f=new File(stage,UUID.randomUUID()+"."+ext);
      try(FileOutputStream disk=new FileOutputStream(f);BufferedOutputStream out=new BufferedOutputStream(disk)){archive.extract(z,out,BackupZip.LIMIT,done,total,progress,"첨부 파일 가져오기 "+index+"/"+pending.size());out.flush();disk.getFD().sync();}
      done+=z.getSize();String thumb=thumbnail(f,ext,stage);
      JSONObject m=new JSONObject();m.put("name",f.getName());m.put("kind",isVideo?"video":"image");m.put("thumb",thumb);list.put(m);
      List<File> transfer=new ArrayList<>();transfer.add(f);if(!thumb.isEmpty())transfer.add(new File(stage,thumb));
      for(File item:transfer){File dest=new File(media,item.getName());if(dest.exists()||!item.renameTo(dest))throw new IOException("첨부 저장 실패");moved.add(dest);}
      if(isVideo)videos++;else photos++;
     }
     progress.update(done,total,"일기 저장 "+index+"/"+pending.size());
     entry.put("journeyMediaSnapshot",list.toString());
     Integer pos=positions.get(identifier);
     if(pos==null)merged.put(entry);
     else{
      JSONObject old=merged.getJSONObject(pos);
      if(old.has("activities"))entry.put("activities",old.get("activities"));
      merged.put(pos,entry);
     }
     commit.write(merged);
     committed=true;if(pos==null)result.added++;else result.updated++;result.photos+=photos;result.videos+=videos;
    }finally{
     if(!committed)for(File f:moved)f.delete();
     File[] files=stage.listFiles();if(files!=null)for(File f:files)f.delete();
    }
   }
   return result;
  }finally{File[] files=stage.listFiles();if(files!=null)for(File f:files)f.delete();stage.delete();}
 }
 static Result run(InputStream input,File stage,File media,JSONArray existing,Commit commit,Progress progress)throws Exception{
  if(input==null)throw new IOException("파일을 열 수 없습니다.");
  if(!stage.mkdir())throw new IOException("임시 폴더 생성 실패");
  List<File> moved=new ArrayList<>();
  boolean committed=false;
  try{
   Archive archive=readArchive(input,stage,progress);
   Map<String,Item> assets=archive.assets,byBase=archive.byBase;Set<String> ambiguous=archive.ambiguous;
   List<Item> records=archive.records;
   JSONArray merged=new JSONArray();Set<String> ids=new HashSet<>();
   for(int i=0;i<existing.length();i++){JSONObject row=existing.getJSONObject(i);merged.put(row);ids.add(row.getString("id"));}
   Result result=new Result();Set<String> archiveIds=new HashSet<>();Map<File,String> thumbs=new HashMap<>();Set<File> needed=new LinkedHashSet<>();
   for(Item record:records){
    JSONObject j;
    try{j=new JSONObject(new String(MainActivity.read(record.file),StandardCharsets.UTF_8));}catch(Exception ex){throw new IOException("Journey JSON 형식 오류");}
    if(!j.has("date_journal")||!j.has("id"))throw new IOException("Journey 일기 형식이 아닙니다.");
    String original=j.optString("id","");if(j.isNull("id")||original.trim().isEmpty())throw new IOException("일기 ID 누락");
    String identifier=id(original);
    if(!archiveIds.add(identifier))throw new IOException("ZIP 안에 중복 일기 ID가 있습니다.");
    if(ids.contains(identifier)){result.skipped++;continue;}
    JSONObject entry=convert(j,identifier);
    JSONArray refs=j.optJSONArray("photos"),list=entry.getJSONArray("media");
    if(j.has("photos")&&!j.isNull("photos")&&refs==null)throw new IOException("첨부 목록 형식 오류");
    if(refs!=null)for(int k=0;k<refs.length();k++){
     Object ref=refs.get(k);if(!(ref instanceof String))throw new IOException("지원하지 않는 첨부 목록");
     String path=checkedPath((String)ref);Item a=record.path.contains("/")?assets.get(record.path.substring(0,record.path.lastIndexOf('/')+1)+path):null;
     if(a==null)a=assets.get(path);
     if(a==null&&!ambiguous.contains(basename(path)))a=byBase.get(basename(path));
     if(a==null||a.file.length()==0)throw new IOException("첨부 누락 또는 지원하지 않는 형식. ZIP을 다시 확인하세요.");
     String ext=extension(a.path);boolean isVideo=video(ext);
     if(!thumbs.containsKey(a.file))thumbs.put(a.file,thumbnail(a.file,ext,stage));
     String thumb=thumbs.get(a.file);
     JSONObject m=new JSONObject();m.put("name",a.file.getName());m.put("kind",isVideo?"video":"image");m.put("thumb",thumb);list.put(m);
     needed.add(a.file);if(!thumb.isEmpty())needed.add(new File(stage,thumb));
     if(isVideo)result.videos++;else result.photos++;
    }
    merged.put(entry);ids.add(identifier);result.added++;
    if(result.added%20==0)progress.update("일기 변환 중 · "+result.added+"개");
   }
   if(result.added==0)return result;
   progress.update("일기 저장 중 · "+result.added+"개");
   for(File f:needed){File target=new File(media,f.getName());if(target.exists()||!f.renameTo(target))throw new IOException("첨부 저장 실패");moved.add(target);}
   commit.write(merged);committed=true;return result;
  }finally{
   if(!committed)for(File f:moved)f.delete();
   File[] files=stage.listFiles();if(files!=null)for(File f:files)f.delete();stage.delete();
  }
 }
}
