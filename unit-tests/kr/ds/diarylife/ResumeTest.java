package kr.ds.diarylife;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import okhttp3.*;
import okio.Buffer;

public class ResumeTest {
 static class FakeDav extends NasBackup.Dav {
  final Map<String,byte[]> objects=new HashMap<>();
  boolean fail=true;
  FakeDav()throws Exception{super("https://example.invalid/folder/","test","test");}
  @Override String remoteHash(String path)throws Exception{
   return objects.containsKey(path)?NasBackup.hash(objects.get(path)):"";
  }
  @Override void putVerified(String path,RequestBody body,String sha)throws Exception{
   if(fail&&path.endsWith("-1.part"))throw new InterruptedIOException();
   assertFalse(objects.containsKey(path));
   Buffer b=new Buffer();body.writeTo(b);
   byte[] data=b.readByteArray();assertEquals(sha,NasBackup.hash(data));objects.put(path,data);
  }
  @Override Response request(String method,String path,RequestBody body,String...headers){
   assertEquals("GET",method);
   return new Response.Builder().request(new Request.Builder().url(url(path)).build())
    .protocol(Protocol.HTTP_1_1).code(200).message("ok").body(ResponseBody.create(objects.get(path),NasBackup.BIN)).build();
  }
 }
 @Test public void resumeAndCheckIntegrity()throws Exception{
  File zip=File.createTempFile("test-zip",".zip"),out=File.createTempFile("test-out",".zip");
  try{
   try(RandomAccessFile file=new RandomAccessFile(zip,"rw")){file.seek(NasBackup.PART);file.write(42);}
   String digest;try(InputStream in=new FileInputStream(zip)){digest=NasBackup.hash(in);}
   FakeDav dav=new FakeDav();NasBackup.totalBytes=zip.length();NasBackup.sent=0;
   try{NasBackup.uploadParts(()->true,dav,zip,digest,"sample");fail("expected interruption");}
   catch(InterruptedIOException expected){assertEquals(1,dav.objects.size());}
   dav.fail=false;NasBackup.sent=0;
   NasBackup.uploadParts(()->true,dav,zip,digest,"sample");
   assertEquals(3,dav.objects.size());
   NasBackup.join(dav,"sample.mdparts",out,(a,b,c)->{});
   try(InputStream in=new FileInputStream(out)){assertEquals(digest,NasBackup.hash(in));}
   dav.objects.get(NasBackup.part(digest,1))[0]++;
   try{NasBackup.join(dav,"sample.mdparts",out,(a,b,c)->{});fail("accepted corruption");}
   catch(NasBackup.DavError expected){assertTrue(expected.getMessage().contains("무결성"));}
  }finally{zip.delete();out.delete();NasBackup.sent=NasBackup.totalBytes=0;}
 }
}
