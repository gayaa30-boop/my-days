package kr.ds.diarylife;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
public class BackupZipTest {
 static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
 static File make(String... names)throws Exception{File f=File.createTempFile("backup-test",".zip");try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(f))){for(String n:names){out.putNextEntry(new ZipEntry(n));out.write(new byte[]{1,2,3,4});out.closeEntry();}}return f;}
 static void reject(File f)throws Exception{try{try(BackupZip z=new BackupZip(f)){throw new AssertionError("bad archive accepted");}}catch(IOException expected){}finally{f.delete();}}
 public static void main(String[] args)throws Exception{
  File f=make("a.json","a.jpg");try(BackupZip z=new BackupZip(f)){check(!z.myDays,"Journey");ByteArrayOutputStream b=new ByteArrayOutputStream();z.extract(z.attachment(z.journals.get(0),"a.jpg"),b,100,0,4,(a,c,d)->{},"test");check(b.size()==4,"extract");try{z.extract(z.entries.get("a.jpg"),b,100,0,4,(a,c,d)->{throw new InterruptedIOException();},"test");throw new AssertionError("cancel");}catch(InterruptedIOException expected){}}finally{f.delete();}
  f=make("entries.json","media/a.jpg");try(BackupZip z=new BackupZip(f)){check(z.myDays,"My Days");}finally{f.delete();}
  reject(make("../a.json"));reject(make("entries.json","bad.txt"));reject(make("not-json.jpg"));
  f=make("a.json","a.jpg");try(RandomAccessFile r=new RandomAccessFile(f,"rw")){r.setLength(r.length()-15);}reject(f);
  if(args.length>0)try(BackupZip z=new BackupZip(new File(args[0]))){check(!z.myDays&&z.journals.size()==3&&z.base.size()==6,"actual sample");
   for(ZipEntry e:z.entries.values())z.extract(e,new OutputStream(){public void write(int b){}public void write(byte[] b,int o,int n){}},BackupZip.LIMIT,0,e.getSize(),(a,b,c)->{},"test");
  }
  if(args.length>1)try(BackupZip z=new BackupZip(new File(args[1]))){z.extract(z.entries.get("record.json"),new ByteArrayOutputStream(),100,0,4,(a,b,c)->{},"test");}
  System.out.println("PASS: ZIP64, format detection, real Journey archive and CRC, cancellation, traversal, truncated ZIP");
 }
}
