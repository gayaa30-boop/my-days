package kr.ds.diarylife;

final class LocalZip {
 static boolean accepts(String scheme,String authority,String path){
  if(!"content".equals(scheme)||authority==null||path==null||path.contains("/../"))return false;
  switch(authority){
   case "com.android.externalstorage.documents":
   case "com.android.providers.downloads.documents":
   case "com.android.providers.media.documents":
   case "media":
   case "downloads":
    return true;
   case "com.sec.android.app.myfiles.FileProvider":
   case "com.sec.android.app.myfiles.provider":
    return path.matches("/(?:device_storage/|external_path/|external_files/|storage/emulated/[0-9]+/|root/storage/emulated/[0-9]+/|storage/[0-9a-fA-F]{4}-[0-9a-fA-F]{4}/).+");
   default:return false;
  }
 }
}
