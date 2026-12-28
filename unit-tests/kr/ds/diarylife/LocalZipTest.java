package kr.ds.diarylife;
import org.junit.Test;
import static org.junit.Assert.*;
public class LocalZipTest {
 @Test public void localSourcesOnly(){
  String file="/storage/emulated/0/Download/diary.zip";
  assertTrue(LocalZip.accepts("content","com.sec.android.app.myfiles.FileProvider",file));
  assertTrue(LocalZip.accepts("content","com.android.externalstorage.documents","/document/primary:Download/diary.zip"));
  assertTrue(LocalZip.accepts("content","com.android.providers.downloads.documents","/document/22"));
  assertFalse(LocalZip.accepts("content","com.google.android.apps.docs.storage",file));
  assertFalse(LocalZip.accepts("content","com.sec.android.app.myfiles.FileProvider","/cloud/drive.zip"));
  assertFalse(LocalZip.accepts("content","com.android.externalstorage.documents.example",file));
  assertFalse(LocalZip.accepts("https","media",file));
 }
}
