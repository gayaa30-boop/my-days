package kr.ds.diarylife;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
/** Host JVM tests for the production archive extraction, safety and stable identity code. */
public class JourneyArchiveTest {
 static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static void clean(File f){File[] fs=f.listFiles();if(fs!=null)for(File x:fs)clean(x);f.delete();}
 static File dir()throws IOException{return Files.createTempDirectory("journey-test-").toFile();}
 static byte[] zip(String... names)throws Exception{
  ByteArrayOutputStream b=new ByteArrayOutputStream();
  try(ZipOutputStream z=new ZipOutputStream(b)){for(String name:names){z.putNextEntry(new ZipEntry(name));z.write(new byte[]{1,2,3});z.closeEntry();}}
  return b.toByteArray();
 }
 static void reject(byte[] zip)throws Exception{
  File tmp=dir();try{try{JourneyImporter.readArchive(new ByteArrayInputStream(zip),tmp,m->{});throw new AssertionError("invalid ZIP accepted");}catch(IOException expected){}}
  finally{clean(tmp);}
 }
 public static void main(String[] args)throws Exception{
  require(JourneyImporter.id("a").equals(JourneyImporter.id("a")),"unstable ID");
  require(!JourneyImporter.id("a").equals(JourneyImporter.id("b")),"ID collision");
  require(JourneyImporter.id("a").matches("journey_[0-9a-f]{64}"),"unsafe ID");
  reject(zip("../outside.jpg","record.json"));
  reject(zip("/outside.jpg","record.json"));
  reject(zip("a/../outside.jpg","record.json"));
  reject(zip("a\\outside.jpg","record.json"));
  reject(zip("photo.jpg"));
  File tmp=dir();
  try{
   JourneyImporter.Archive a=JourneyImporter.readArchive(new ByteArrayInputStream(zip("record.json","a/photo.jpg","b/photo.jpg","film.mp4")),tmp,m->{});
   require(a.records.size()==1&&a.assets.size()==3,"archive counts");
   require(a.ambiguous.contains("photo.jpg"),"ambiguous basename");
   require(JourneyImporter.video("mp4")&&JourneyImporter.image("jpg"),"media types");
  }finally{clean(tmp);}
  if(args.length==1){
   tmp=dir();
   try(InputStream in=new FileInputStream(args[0])){
    JourneyImporter.Archive a=JourneyImporter.readArchive(in,tmp,m->{});
    require(a.records.size()==3&&a.assets.size()==6,"real Journey archive counts");
    try(ZipFile source=new ZipFile(args[0])){
     for(JourneyImporter.Item f:a.assets.values()){
      CRC32 crc=new CRC32();
      try(InputStream media=new FileInputStream(f.file)){byte[] buf=new byte[65536];int n;while((n=media.read(buf))!=-1)crc.update(buf,0,n);}
      require(crc.getValue()==source.getEntry(f.path).getCrc(),"media CRC mismatch");
     }
    }
   }finally{clean(tmp);}
  }
  System.out.println("PASS: stable IDs, unsafe paths, missing JSON, basename ambiguity, media types, and optional real ZIP extraction/CRC");
 }
}
