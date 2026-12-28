package kr.ds.diarylife;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
public class JourneyBackupTest {
 @Test public void flatZipPreservesMediaOriginalAndActivities() throws Exception {
  File dir=Files.createTempDirectory("mydays-test").toFile(),media=new File(dir,"media");assertTrue(media.mkdir());
  byte[] photo={1,2,3},video={4,5,6,7};
  Files.write(new File(media,"photo.jpg").toPath(),photo);Files.write(new File(media,"clip.mp4").toPath(),video);
  JSONObject original=new JSONObject().put("id","journey123").put("text","원본").put("date_journal",1798401600123L).put("date_modified",1798401700123L).put("timezone","Asia/Seoul").put("photos",new JSONArray().put("old.jpg").put("old.mp4"));
  JSONObject row=JourneyImporter.convert(original,"journey_hash");
  row.put("activities",new JSONArray().put("cycling").put("swimming"));
  row.put("media",new JSONArray().put(new JSONObject().put("name","photo.jpg").put("kind","image")).put(new JSONObject().put("name","clip.mp4").put("kind","video")));
  File zip=new File(dir,"backup.zip");
  JourneyBackup.write(new FileOutputStream(zip),new JSONArray().put(row),media,"[\"swimming\"]",(a,b,c)->{});
  try(BackupZip read=new BackupZip(zip)){
   assertTrue(read.myDays);assertTrue(read.compatible);
   ZipEntry e=read.entries.get("journey123.json");assertNotNull(e);
   JSONObject j=new JSONObject(new String(read.json(e,100000,(a,b,c)->{}),"UTF-8"));
   assertEquals(original.getLong("date_journal"),j.getLong("date_journal"));
   assertEquals("photo.jpg",j.getJSONArray("photos").getString(0));
   assertArrayEquals(video,read.json(read.attachment(e,"clip.mp4"),100,(a,b,c)->{}));
   JSONArray restored=JourneyBackup.nativeEntries(read,(a,b,c)->{});
   assertEquals(row.toString(),restored.getJSONObject(0).toString());
  }
  assertTrue(new File(media,"clip.mp4").delete());
  try{JourneyBackup.write(new ByteArrayOutputStream(),new JSONArray().put(row),media,"[]",(a,b,c)->{});fail("Missing attachment accepted");}catch(IOException expected){}
 }
 @Test public void emptyBackupCanRestore() throws Exception {
  File zip=File.createTempFile("mydays-empty",".zip");
  JourneyBackup.write(new FileOutputStream(zip),new JSONArray(),zip.getParentFile(),"[]",(a,b,c)->{});
  try(BackupZip read=new BackupZip(zip)){assertTrue(read.compatible);assertEquals(0,JourneyBackup.nativeEntries(read,(a,b,c)->{}).length());}
  zip.delete();
 }
 @Test public void exportCanCancelBeforeMediaAndDuringMedia() throws Exception {
  File dir=Files.createTempDirectory("mydays-cancel").toFile(),media=new File(dir,"media");assertTrue(media.mkdir());Files.write(new File(media,"photo.jpg").toPath(),new byte[512]);
  JSONObject row=new JSONObject().put("id","test").put("date","2026-12-28").put("time","12:00").put("media",new JSONArray().put(new JSONObject().put("name","photo.jpg").put("kind","image")));
  for(boolean during:new boolean[]{false,true}){
   try{JourneyBackup.write(new ByteArrayOutputStream(),new JSONArray().put(row),media,"[]",(done,total,phase)->{if(!during||done>0)throw new InterruptedIOException();});fail("Cancel ignored");}catch(InterruptedIOException expected){}
  }
  assertTrue(new File(media,"photo.jpg").exists());
 }
}
