package kr.ds.diarylife;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** ZIP central directory supports ZIP64 and permits independent extraction/CRC verification. */
final class BackupZip implements Closeable {
 interface Progress {void update(long done,long total,String phase)throws IOException;}
 static final long LIMIT=128L*1024*1024*1024;
 static final long JSON_LIMIT=128L*1024*1024;
 final ZipFile zip;
 final Map<String,ZipEntry> entries=new LinkedHashMap<>();
 final List<ZipEntry> journals=new ArrayList<>();
 final Map<String,ZipEntry> base=new HashMap<>();
 final Set<String> ambiguous=new HashSet<>();
 final long total;
 final boolean myDays,compatible;
 BackupZip(File file)throws IOException{
  zip=new ZipFile(file);
  long size=0;
  try{
   Enumeration<? extends ZipEntry> it=zip.entries();
   while(it.hasMoreElements()){
    ZipEntry e=it.nextElement();String n=e.getName();
    if(e.isDirectory()){JourneyImporter.checkedPath(n.substring(0,n.length()-1));continue;}
    JourneyImporter.checkedPath(n);
    if(entries.size()>=500000||entries.put(n,e)!=null)throw new IOException("ZIP에 중복 파일 또는 너무 많은 파일이 있습니다.");
    if(e.getSize()<0||e.getSize()>LIMIT-size)throw new IOException("ZIP 압축 해제 용량 한도(128GB)를 초과했습니다.");
    size+=e.getSize();
    String ext=JourneyImporter.extension(n);
    if(ext.equals("json"))journals.add(e);
    else if(JourneyImporter.image(ext)||JourneyImporter.video(ext)){String b=JourneyImporter.basename(n);if(base.put(b,e)!=null)ambiguous.add(b);}
   }
   total=size;compatible=entries.containsKey(JourneyBackup.MARKER);myDays=compatible||entries.containsKey("entries.json");
   if(compatible)for(String n:entries.keySet())if(!n.equals(JourneyBackup.MARKER)&&!NasBackup.safe(n))throw new IOException("My Days ZIP 경로 오류");
   if(!myDays&&journals.isEmpty())throw new IOException("지원하는 백업 형식이 아닙니다.");
   if(myDays&&!compatible)for(String n:entries.keySet())if(!n.equals("entries.json")&&!n.matches("media/[a-zA-Z0-9_\\-]+\\.[a-zA-Z0-9]+"))throw new IOException("My Days 백업 형식이 아닙니다.");
  }catch(IOException|RuntimeException e){zip.close();throw e;}
 }
 ZipEntry attachment(ZipEntry journal,String name)throws IOException{
  JourneyImporter.checkedPath(name);String p=journal.getName();ZipEntry e=p.contains("/")?entries.get(p.substring(0,p.lastIndexOf('/')+1)+name):null;
  if(e==null)e=entries.get(name);String b=JourneyImporter.basename(name);if(e==null&&!ambiguous.contains(b))e=base.get(b);
  if(e==null||e.getSize()<=0||!(JourneyImporter.image(JourneyImporter.extension(e.getName()))||JourneyImporter.video(JourneyImporter.extension(e.getName()))))throw new IOException("첨부 파일 누락 또는 미지원 파일");
  return e;
 }
 long extract(ZipEntry e,OutputStream out,long limit,long offset,long total,Progress p,String phase)throws IOException{
  if(e==null||e.getSize()>limit)throw new IOException("파일 크기 한도 초과");
  CRC32 crc=new CRC32();long count=0,last=0;byte[] buf=new byte[256*1024];
  try(InputStream in=new BufferedInputStream(zip.getInputStream(e),buf.length)){
   int n;while((n=in.read(buf))!=-1){if(n==0)continue;count+=n;if(count>limit||count>e.getSize())throw new IOException("ZIP 파일 크기가 일치하지 않습니다.");crc.update(buf,0,n);out.write(buf,0,n);if(count-last>=1024*1024){p.update(offset+count,total,phase);last=count;}}
  }catch(EOFException|ZipException ex){throw new IOException("ZIP 압축 데이터가 손상되었거나 다운로드가 완료되지 않았습니다.",ex);}
  if(count!=e.getSize()||crc.getValue()!=e.getCrc())throw new IOException("ZIP 무결성 검사 실패. 원본을 다시 내보내거나 다운로드하세요.");
  p.update(offset+count,total,phase);return count;
 }
 byte[] json(ZipEntry e,long limit,Progress p)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();extract(e,out,limit,0,e.getSize(),p,"일기 정보 확인");return out.toByteArray();}
 public void close()throws IOException{zip.close();}
}
