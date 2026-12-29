package kr.ds.diarylife;
import org.json.*;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;

/** Journey-style flat ZIP, retaining My Days-only fields for lossless restoration. */
final class JourneyBackup {
 static final String MARKER="_mydays-backup.txt", EXTRA="_mydays";
 static JSONObject journal(JSONObject e)throws Exception{
  JSONObject original=e.optJSONObject("journeyOriginal"),j=original==null?new JSONObject():new JSONObject(original.toString());
  String id=original==null?e.getString("id"):original.optString("id",e.getString("id"));
  if(!id.matches("[a-zA-Z0-9_-]+"))id=e.getString("id");
  if(!id.matches("[a-zA-Z0-9_-]+"))throw new IOException("일기 ID 형식 오류");
  ZoneId zone;try{zone=ZoneId.of(j.optString("timezone"));}catch(Exception ex){zone=ZoneId.systemDefault();}
  LocalDate date=LocalDate.parse(e.getString("date"));String time=e.optString("time","");LocalTime t=time.isEmpty()?LocalTime.MIDNIGHT:LocalTime.parse(time);
  long stamp=date.atTime(t).atZone(zone).toInstant().toEpochMilli();
  boolean sameDate=false;
  if(original!=null&&original.has("date_journal")){ZonedDateTime d=Instant.ofEpochMilli(original.getLong("date_journal")).atZone(zone);sameDate=date.equals(d.toLocalDate())&&t.format(DateTimeFormatter.ofPattern("HH:mm")).equals(d.format(DateTimeFormatter.ofPattern("HH:mm")));if(sameDate)stamp=original.getLong("date_journal");}
  String text=e.optString("text",""),title=e.optString("title","");
  boolean sameText=original!=null&&JourneyImporter.originalTextMatches(text,original);
  j.put("id",id).put("date_journal",stamp).put("timezone",zone.getId());
  if(!sameText||original==null){j.put("text",text).put("preview_text",text.length()>300?text.substring(0,300):text);}
  if(!title.isEmpty()||j.has("title"))j.put("title",title);
  j.put("address",e.optString("place","")).put("favourite",e.optBoolean("favorite",false));
  j.put("lat",e.optDouble("lat",0)).put("lon",e.optDouble("lon",0));
  if(original==null||!j.has("date_modified")||!sameDate||!sameText||e.optBoolean("weatherContextChanged")||!j.optString("address").equals(original.optString("address"))||j.optBoolean("favourite")!=original.optBoolean("favourite"))j.put("date_modified",e.optLong("modifiedAt",original==null?stamp:System.currentTimeMillis()));
  JSONObject w=e.optJSONObject("weather");
  if(WeatherHistory.valid(w)&&(!"Journey".equals(w.optString("source"))||!j.has("weather")||e.optBoolean("weatherContextChanged"))){
   int c=w.getInt("code"),wc=c==0?800:c==1?801:c==2?802:c==3?804:c<=48?741:c>=95?200:c>=71&&c<=77||c>=85&&c<=86?600:500;
   j.put("weather",new JSONObject().put("id",wc).put("degree_c",w.getDouble("temp")).put("description","").put("icon","").put("place",e.optString("place")));
  }else if(!j.has("weather")||e.optBoolean("weatherContextChanged")&&!WeatherHistory.valid(w))j.put("weather",new JSONObject().put("id",-1).put("degree_c",0).put("description","").put("icon","").put("place",""));
  for(String key:new String[]{"music_artist","music_title","label","folder","linked_account_id"})if(!j.has(key))j.put(key,"");
  for(String key:new String[]{"mood","sentiment","type"})if(!j.has(key))j.put(key,0);
  if(!j.has("tags"))j.put("tags",new JSONArray());
  JSONArray photos=new JSONArray(),m=e.optJSONArray("media");if(m!=null)for(int k=0;k<m.length();k++)photos.put(m.getJSONObject(k).getString("name"));
  j.put("photos",photos).put(EXTRA,e);
  return j;
 }
 static void bytes(ZipOutputStream z,String name,byte[] bytes)throws IOException{z.putNextEntry(new ZipEntry(name));z.write(bytes);z.closeEntry();}
 static void write(OutputStream output,JSONArray entries,File media,String favorites,BackupZip.Progress p)throws Exception{
  Map<String,File> files=new LinkedHashMap<>();Set<String> ids=new HashSet<>();long total=0;
  for(int i=0;i<entries.length();i++){p.update(0,0,"첨부 파일 확인 중");JSONArray ms=entries.getJSONObject(i).optJSONArray("media");if(ms==null)continue;for(int k=0;k<ms.length();k++){JSONObject m=ms.getJSONObject(k);for(String n:new String[]{m.getString("name"),m.optString("thumb")}){if(n.isEmpty())continue;if(!NasBackup.safe(n))throw new IOException("첨부 파일 이름 오류");if(files.containsKey(n))continue;File f=new File(media,n);if(!f.isFile()||f.length()==0)throw new IOException("첨부 파일이 누락되어 백업을 중단했습니다.");files.put(n,f);total+=f.length();if(total>BackupZip.LIMIT)throw new IOException("백업 용량 한도 초과");}}}
  try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(output))){
   z.setLevel(1);
   bytes(z,MARKER,new JSONObject().put("format",2).put("favorites",new JSONArray(favorites)).toString().getBytes(StandardCharsets.UTF_8));
   for(int i=0;i<entries.length();i++){p.update(0,total,"일기 정보 저장 중");JSONObject j=journal(entries.getJSONObject(i));String n=j.getString("id")+".json";if(!ids.add(n))throw new IOException("중복 일기 ID");bytes(z,n,j.toString().getBytes(StandardCharsets.UTF_8));}
   long done=0;byte[] buf=new byte[256*1024];for(Map.Entry<String,File> item:files.entrySet()){File f=item.getValue();long before=f.length(),count=0;z.putNextEntry(new ZipEntry(item.getKey()));try(InputStream in=new FileInputStream(f)){int n;while((n=in.read(buf))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();z.write(buf,0,n);count+=n;done+=n;p.update(done,total,"ZIP 만드는 중");}}if(count!=before)throw new IOException("백업 중 첨부 파일 변경");z.closeEntry();}
   p.update(total,total,"ZIP 생성 완료");
  }
 }
 static JSONArray nativeEntries(BackupZip a,BackupZip.Progress p)throws Exception{
  JSONArray rows=new JSONArray();
  JSONObject marker=new JSONObject(new String(a.json(a.entries.get(MARKER),1024*1024,p),StandardCharsets.UTF_8));if(marker.optInt("format")!=2)throw new IOException("백업 형식 오류");
  for(ZipEntry r:a.journals){JSONObject j=new JSONObject(new String(a.json(r,BackupZip.JSON_LIMIT,p),StandardCharsets.UTF_8));JSONObject e=j.optJSONObject(EXTRA);if(e==null)throw new IOException("My Days 원본 기록 누락");rows.put(e);}
  return rows;
 }
}
