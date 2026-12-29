package kr.ds.diarylife;
import android.app.*;import android.os.*;import android.content.*;import android.net.Uri;import android.webkit.*;import android.view.*;import android.widget.*;import android.graphics.*;import android.media.MediaMetadataRetriever;import org.json.*;import java.io.*;import java.util.*;import java.util.zip.*;import java.net.*;import javax.net.ssl.HttpsURLConnection;
public class MainActivity extends Activity {
 WebView web; GoogleMapPane mapPane; LocationPickerPane locationPicker; File data,media,db; static final String HOST="https://diary.local/"; static final int PICK=11,EXPORT=12,IMPORT=13,JOURNEY=14,RESTORE_ZIP=15;
 synchronized void atomic(File f,byte[] bytes)throws Exception{android.util.AtomicFile a=new android.util.AtomicFile(f);FileOutputStream o=a.startWrite();try{o.write(bytes);a.finishWrite(o);}catch(Exception e){a.failWrite(o);throw e;}}
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(0xfff3f6f8);getWindow().setNavigationBarColor(0xfff3f6f8);data=new File(getFilesDir(),"diary");if(!data.exists()){File[] old=getFilesDir().listFiles(f->f.isDirectory()&&f.getName().startsWith("old-")&&new File(f,"entries.json").isFile());if(old!=null&&old.length==1)old[0].renameTo(data);}data.mkdirs();media=new File(data,"media");media.mkdirs();db=new File(data,"entries.json");
  web=new WebView(this);web.setBackgroundColor(0xfff3f6f8);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setUserAgentString(web.getSettings().getUserAgentString()+" MyDays/0.2.4");web.getSettings().setDomStorageEnabled(true);web.getSettings().setAllowFileAccess(false);web.getSettings().setAllowContentAccess(false);web.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);web.addJavascriptInterface(new Bridge(),"Diary");web.setWebChromeClient(new WebChromeClient());
  web.setWebViewClient(new WebViewClient(){public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !HOST.equals(r.getUrl().toString());}public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!"https".equals(u.getScheme())||!"diary.local".equals(u.getHost()))return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));try{String p=u.getPath();if("/".equals(p))return new WebResourceResponse("text/html","UTF-8",getAssets().open("index.html"));if(p.startsWith("/thumb/")){String n=p.substring(7);if(!NasBackup.safe(n))throw new IOException();File f=thumbnail(n);WebResourceResponse response=new WebResourceResponse("image/jpeg",null,new FileInputStream(f));response.setResponseHeaders(Collections.singletonMap("Cache-Control","private, max-age=86400"));return response;}if(p.startsWith("/media/")){String n=p.substring(7);if(!n.matches("[a-zA-Z0-9_\\-]+\\.[a-zA-Z0-9]+"))throw new IOException();File f=new File(media,n);String mime=(n.endsWith(".jpg")||n.endsWith(".jpeg"))?"image/jpeg":n.endsWith(".png")?"image/png":n.endsWith(".webp")?"image/webp":n.endsWith(".gif")?"image/gif":n.endsWith(".bmp")?"image/bmp":"application/octet-stream";return new WebResourceResponse(mime,null,new FileInputStream(f));} }catch(Exception ignored){}return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}});
  FrameLayout root=new FrameLayout(this);root.addView(web,new FrameLayout.LayoutParams(-1,-1));if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets x=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(x.left,x.top,x.right,x.bottom);return i;});getWindow().setDecorFitsSystemWindows(false);}setContentView(root);mapPane=new GoogleMapPane(this,root,b==null?null:b.getBundle("mapState"));locationPicker=new LocationPickerPane(this,root);web.loadUrl(HOST);NasBackup.schedule(this);
 }
 @Override protected void onStart(){super.onStart();if(mapPane!=null)mapPane.onStart();if(locationPicker!=null)locationPicker.onStart();}
 @Override protected void onResume(){super.onResume();if(mapPane!=null)mapPane.onResume();if(locationPicker!=null)locationPicker.onResume();}
 @Override protected void onPause(){if(mapPane!=null)mapPane.onPause();if(locationPicker!=null)locationPicker.onPause();super.onPause();}
 @Override protected void onStop(){if(mapPane!=null)mapPane.onStop();if(locationPicker!=null)locationPicker.onStop();super.onStop();}
 @Override protected void onDestroy(){if(mapPane!=null)mapPane.onDestroy();if(locationPicker!=null)locationPicker.onDestroy();weatherExecutor.shutdownNow();editorWeatherExecutor.shutdownNow();geoExecutor.shutdownNow();super.onDestroy();}
 @Override public void onLowMemory(){super.onLowMemory();if(mapPane!=null)mapPane.onLowMemory();if(locationPicker!=null)locationPicker.onLowMemory();}
 @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);if(mapPane!=null){Bundle m=new Bundle();mapPane.onSaveInstanceState(m);b.putBundle("mapState",m);}}
 String load()throws IOException{return db.exists()?new String(read(db),java.nio.charset.StandardCharsets.UTF_8):"[]";}
 synchronized String loadEditorEntries()throws IOException{
  String raw=load();
  try{JSONArray rows=new JSONArray(raw);boolean changed=false;
   for(int i=0;i<rows.length();i++){JSONObject e=rows.optJSONObject(i);if(e==null)continue;if(JourneyImporter.normalizeImportedText(e))changed=true;JSONArray tags=e.optJSONArray("activities");if(tags==null)continue;JSONArray keep=new JSONArray();for(int j=0;j<tags.length();j++){Object tag=tags.get(j);if("exercise".equals(tag))changed=true;else keep.put(tag);}if(keep.length()!=tags.length())e.put("activities",keep);}
   if(changed){String clean=rows.toString();atomic(db,clean.getBytes(java.nio.charset.StandardCharsets.UTF_8));NasBackup.schedule(this);return clean;}
  }catch(Exception ex){android.util.Log.w("MyDays","Activity cleanup deferred",ex);}
  return raw;
 }
 static byte[] read(File f)throws IOException{try(InputStream i=new FileInputStream(f);ByteArrayOutputStream o=new ByteArrayOutputStream()){copy(i,o);return o.toByteArray();}}
 static void copy(InputStream i,OutputStream o)throws IOException{byte[] b=new byte[32768];int n;while((n=i.read(b))!=-1)o.write(b,0,n);}
 void js(String s){runOnUiThread(()->web.evaluateJavascript(s,null));}
 void msg(String s){js("notify("+JSONObject.quote(s)+")");}
 String pendingLocation;
 boolean validCoords(double lat,double lon){return !Double.isNaN(lat)&&!Double.isNaN(lon)&&Math.abs(lat)<=90&&Math.abs(lon)<=180&&(lat!=0||lon!=0);}
 String address(double lat,double lon){if(!validCoords(lat,lon))return "";try{java.util.List<android.location.Address> a=new android.location.Geocoder(this,Locale.KOREAN).getFromLocation(lat,lon,1);if(a!=null&&!a.isEmpty()&&a.get(0).getAddressLine(0)!=null)return a.get(0).getAddressLine(0);}catch(Exception ignored){}return "";}
 void emitLocation(String id,android.location.Location l){if(l==null||!validCoords(l.getLatitude(),l.getLongitude()))return;if(id.startsWith("pickmap-")){if(locationPicker!=null)locationPicker.gps(id,l.getLatitude(),l.getLongitude());return;}js("located("+JSONObject.quote(id)+","+l.getLatitude()+","+l.getLongitude()+",\"\")");new Thread(()->js("located("+JSONObject.quote(id)+","+l.getLatitude()+","+l.getLongitude()+","+JSONObject.quote(address(l.getLatitude(),l.getLongitude()))+")")).start();}
 boolean manualLocation(String id){
  return id.startsWith("pickmap-")||id.startsWith("editloc-")||id.equals("map");
 }
 void locationFailed(String id){
  if(id.startsWith("pickmap-")){if(locationPicker!=null)locationPicker.gpsFailed(id);}
  else if(manualLocation(id))msg("현재 위치를 확인할 수 없습니다. 위치 권한과 서비스를 확인하세요.");
 }
 void locate(String id){
  boolean precise=checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==0;
  if(!precise&&checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)!=0){
   if(!manualLocation(id))return;
   pendingLocation=id;
   requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},44);
   return;
  }
  android.location.LocationManager lm=(android.location.LocationManager)getSystemService(LOCATION_SERVICE);
  if(lm==null){locationFailed(id);return;}
  // Indoors a recent network fix can be available even when GPS times out.
  boolean[] done={false};
  android.location.LocationListener listener=new android.location.LocationListener(){
   public void onLocationChanged(android.location.Location l){
    if(done[0])return;
    done[0]=true;lm.removeUpdates(this);emitLocation(id,l);
   }
   public void onProviderEnabled(String p){}
   public void onProviderDisabled(String p){}
   public void onStatusChanged(String p,int st,Bundle b){}
  };
  android.location.Location recent=null;
  boolean listening=false;
  for(String provider:new String[]{"gps","network"}){
   if(!precise&&provider.equals("gps"))continue;
   try{
    if(!lm.isProviderEnabled(provider))continue;
    android.location.Location last=lm.getLastKnownLocation(provider);
    if(last!=null&&System.currentTimeMillis()-last.getTime()<120000&&(recent==null||last.getTime()>recent.getTime()))recent=last;
    lm.requestSingleUpdate(provider,listener,Looper.getMainLooper());listening=true;
   }catch(IllegalArgumentException|SecurityException ignored){}
  }
  final android.location.Location fallback=recent;
  if(fallback!=null)emitLocation(id,fallback);
  if(!listening){if(fallback==null)locationFailed(id);return;}
  new Handler(Looper.getMainLooper()).postDelayed(()->{
   if(done[0])return;
   done[0]=true;lm.removeUpdates(listener);
   if(fallback==null)locationFailed(id);
  },20000);
 }
 @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==44&&pendingLocation!=null){String id=pendingLocation;pendingLocation=null;if(checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==0||checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==0)locate(id);else locationFailed(id);if(locationPicker==null||!locationPicker.active())js("resumeEditorKeyboard()");}if(r==45)openPicker();if(r==46)startNasBackup();}
 String pickingFor="";
 void openPicker(){
  hideEditorKeyboard();
  // Prefer the local Samsung Gallery. A system picker may return a redacted copy.
  try{
   Intent i=new Intent(Intent.ACTION_GET_CONTENT).setPackage("com.sec.android.gallery3d").setType("*/*");
   i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"});
   i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
   i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);
   startActivityForResult(i,PICK);return;
  }catch(ActivityNotFoundException|SecurityException ignored){}
  try{
   Intent i=new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES);
   int limit=Build.VERSION.SDK_INT>=33?Math.min(100,android.provider.MediaStore.getPickImagesMaxLimit()):100;
   i.putExtra(android.provider.MediaStore.EXTRA_PICK_IMAGES_MAX,limit);
   i.putExtra(Intent.EXTRA_LOCAL_ONLY,true);startActivityForResult(i,PICK);
  }catch(ActivityNotFoundException|SecurityException ex){msg("사진 선택기를 사용할 수 없습니다.");js("resumeEditorKeyboard()");}
 }
 InputStream attachmentStream(Uri uri,boolean video)throws IOException{
  ContentResolver resolver=getContentResolver();
  if(!video&&Build.VERSION.SDK_INT>=29&&checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION)==0){
   try{
    Uri source=uri;
    if(android.provider.DocumentsContract.isDocumentUri(this,uri)){
     Uri mediaUri=android.provider.MediaStore.getMediaUri(this,uri);
     if(mediaUri!=null)source=mediaUri;
    }
    if("media".equals(source.getAuthority())){
     InputStream original=resolver.openInputStream(android.provider.MediaStore.setRequireOriginal(source));
     if(original!=null)return original;
    }
   }catch(IOException|RuntimeException unavailable){/* Use the selected stream if the provider cannot supply the original. */}
  }
  InputStream selected=resolver.openInputStream(uri);
  if(selected==null)throw new IOException("첨부 파일을 열 수 없습니다.");
  return selected;
 }
 void photoMetadata(File f,JSONObject j){
  try{
   androidx.exifinterface.media.ExifInterface ex=new androidx.exifinterface.media.ExifInterface(f);
   String date=ex.getAttribute("DateTimeOriginal");
   if(date==null)date=ex.getAttribute("DateTimeDigitized");
   if(date!=null&&date.matches("[0-9]{4}:[0-9]{2}:[0-9]{2} [0-9]{2}:[0-9]{2}:[0-9]{2}")){
    j.put("date",date.substring(0,10).replace(':','-'));j.put("time",date.substring(11,16));
   }
   double[] point=ex.getLatLong();
   if(point!=null&&validCoords(point[0],point[1])){
    j.put("lat",point[0]);j.put("lon",point[1]);j.put("place",address(point[0],point[1]));
   }
  }catch(IOException|RuntimeException|JSONException ignored){}
 }
 private final java.util.concurrent.ExecutorService geoExecutor=java.util.concurrent.Executors.newSingleThreadExecutor();
 private final java.util.concurrent.ExecutorService weatherExecutor=java.util.concurrent.Executors.newSingleThreadExecutor();
 private final java.util.concurrent.ExecutorService editorWeatherExecutor=java.util.concurrent.Executors.newSingleThreadExecutor();
 private volatile java.util.concurrent.Future<?> editorWeatherTask;
 private WeatherHistory weatherHistory;
 private volatile boolean importing=false;
 void fetchWeather(String id,int token,double lat,double lon,String date,String time){
  if(!validCoords(lat,lon)){js("weatherResult("+JSONObject.quote(id)+","+token+",null)");return;}
  weatherExecutor.execute(()->{JSONObject result=new WeatherHistory(this).fetch(lat,lon,date,time);if(!isDestroyed())js("weatherResult("+JSONObject.quote(id)+","+token+","+result.toString()+")");});
 }
 void fetchEditorWeather(String id,int token,double lat,double lon,String date,String time){
  if(editorWeatherTask!=null)editorWeatherTask.cancel(true);
  editorWeatherTask=editorWeatherExecutor.submit(()->{JSONObject result=validCoords(lat,lon)?new WeatherHistory(this).fetch(lat,lon,date,time):new JSONObject();if(!Thread.currentThread().isInterrupted()&&!isDestroyed())js("weatherResult("+JSONObject.quote(id)+","+token+","+result.toString()+")");});
 }
 // Merge weather only. Never prune attachments or replace other diary fields during a background update.
 synchronized String saveWeatherBatch(String raw){
  if(importing)return "busy";
  try{JSONArray patches=new JSONArray(raw),records=new JSONArray(load());HashMap<String,JSONObject> byId=new HashMap<>();for(int i=0;i<records.length();i++){JSONObject e=records.getJSONObject(i);byId.put(e.optString("id"),e);}
   boolean changed=false;for(int i=0;i<Math.min(patches.length(),40);i++){JSONObject p=patches.getJSONObject(i),e=byId.get(p.optString("id"));JSONObject w=p.optJSONObject("weather");if(e==null||!WeatherHistory.valid(w)||WeatherHistory.valid(e.optJSONObject("weather")))continue;
    if(!e.optString("date").equals(p.optString("date"))||!e.optString("time").equals(p.optString("time")))continue;
    if(!"Journey".equals(w.optString("source"))){double lat=e.optDouble("lat",Double.NaN),lon=e.optDouble("lon",Double.NaN);if(!validCoords(lat,lon)){String[] pair=e.optString("place").split(",");if(pair.length==2)try{lat=Double.parseDouble(pair[0].trim());lon=Double.parseDouble(pair[1].trim());}catch(Exception ignored){}}
     if(!validCoords(lat,lon)||Math.abs(lat-p.optDouble("lat",999))>0.00001||Math.abs(lon-p.optDouble("lon",999))>0.00001)continue;}
    e.put("weather",w);changed=true;
   }
   if(changed){atomic(db,records.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));NasBackup.schedule(this);}return "ok";
  }catch(Exception e){return "error";}
 }
 synchronized String saveWeatherLocation(String id,double lat,double lon,String place){
  if(importing||!validCoords(lat,lon))return "busy";
  try{JSONArray records=new JSONArray(load());for(int i=0;i<records.length();i++){JSONObject e=records.getJSONObject(i);if(!id.equals(e.optString("id")))continue;double oldLat=e.optDouble("lat",Double.NaN),oldLon=e.optDouble("lon",Double.NaN);boolean previous=validCoords(oldLat,oldLon);if(previous&&(Math.abs(oldLat-lat)>0.00001||Math.abs(oldLon-lon)>0.00001))return "skip";boolean changed=!previous;if(!previous){e.put("lat",lat);e.put("lon",lon);}if((e.optString("place").isEmpty())&&place!=null&&!place.isEmpty()){e.put("place",place);changed=true;}if(changed){atomic(db,records.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));NasBackup.schedule(this);}return "ok";}return "skip";}catch(Exception e){return "error";}
 }
 String cleanRegion(String v){if(v==null)return "";v=v.trim();String lower=v.toLowerCase(Locale.ROOT);if(lower.contains("chiang mai")||v.contains("치앙마이"))return "치앙마이";if(lower.contains("osaka")||v.contains("오사카"))return "오사카";if(lower.contains("sydney")||v.contains("시드니"))return "시드니";if(lower.contains("tokyo")||v.contains("도쿄"))return "도쿄";return v;}
 JSONObject regionAt(double lat,double lon)throws Exception{
  String k=String.format(Locale.US,"%.2f,%.2f",lat,lon);
  SharedPreferences cache=getSharedPreferences("region_cache_v1",0);String saved=cache.getString(k,"");
  if(!saved.isEmpty())return new JSONObject(saved);
  java.util.List<android.location.Address> list=new android.location.Geocoder(this,Locale.KOREAN).getFromLocation(lat,lon,1);
  if(list==null||list.isEmpty())return new JSONObject();
  android.location.Address a=list.get(0);String city=cleanRegion(a.getLocality()),district=cleanRegion(a.getSubAdminArea()),state=cleanRegion(a.getAdminArea()),country=cleanRegion(a.getCountryName());
  if(city.isEmpty())city=district;if(city.isEmpty())city=state;
  JSONObject j=new JSONObject().put("city",city).put("state",state).put("country",country);
  if(!city.isEmpty()||!state.isEmpty()||!country.isEmpty())cache.edit().putString(k,j.toString()).apply();return j;
 }
 void clusterRegion(int serial,String raw){
  geoExecutor.execute(()->{String name="";try{JSONArray a=new JSONArray(raw);ArrayList<JSONObject> regions=new ArrayList<>();HashSet<String> checked=new HashSet<>();for(int i=0;i<Math.min(5,a.length());i++){JSONObject p=a.getJSONObject(i);double lat=p.getDouble("lat"),lon=p.getDouble("lon");if(!validCoords(lat,lon))continue;if(checked.add(String.format(Locale.US,"%.2f,%.2f",lat,lon)))regions.add(regionAt(lat,lon));}for(String field:new String[]{"city","state","country"}){String candidate=regions.isEmpty()?"":regions.get(0).optString(field);boolean same=!candidate.isEmpty();for(JSONObject region:regions)if(!candidate.equals(region.optString(field)))same=false;if(same){name=candidate;break;}}}catch(Exception ignored){}js("clusterRegionResult("+serial+","+JSONObject.quote(name)+")");});
 }
 private boolean editorKeyboardRequested;
 void showEditorKeyboard(){editorKeyboardRequested=true;web.requestFocus();web.postDelayed(()->{if(!editorKeyboardRequested||isFinishing())return;android.view.inputmethod.InputMethodManager imm=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(imm!=null)imm.showSoftInput(web,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);},0);}
 void hideEditorKeyboard(){editorKeyboardRequested=false;android.view.inputmethod.InputMethodManager imm=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);if(imm!=null)imm.hideSoftInputFromWindow(web.getWindowToken(),0);}
 class Bridge {
  @JavascriptInterface public void showEditorKeyboard(){runOnUiThread(()->MainActivity.this.showEditorKeyboard());}
  @JavascriptInterface public void hideEditorKeyboard(){runOnUiThread(()->MainActivity.this.hideEditorKeyboard());}
  @JavascriptInterface public void fetchEditorWeather(String id,int token,double lat,double lon,String date,String time){MainActivity.this.fetchEditorWeather(id,token,lat,lon,date,time);}
  @JavascriptInterface public void fetchWeather(String id,int token,double lat,double lon,String date,String time){MainActivity.this.fetchWeather(id,token,lat,lon,date,time);}
  @JavascriptInterface public String saveWeatherBatch(String raw){return MainActivity.this.saveWeatherBatch(raw);}
  @JavascriptInterface public String saveWeatherLocation(String id,double lat,double lon,String place){return MainActivity.this.saveWeatherLocation(id,lat,lon,place);}
  @JavascriptInterface public void clusterRegion(int serial,String raw){MainActivity.this.clusterRegion(serial,raw);}

  @JavascriptInterface public void showMap(String rows,String focus,double x,double y,double width,double height,double viewport){runOnUiThread(()->mapPane.show(rows,focus,x,y,width,height,viewport));}
  @JavascriptInterface public void resizeMap(double x,double y,double width,double height,double viewport){runOnUiThread(()->mapPane.resize(x,y,width,height,viewport));}
  @JavascriptInterface public void hideMap(){runOnUiThread(()->mapPane.hide());}
  @JavascriptInterface public void moveMap(double lat,double lon){runOnUiThread(()->mapPane.go(lat,lon));}

 @JavascriptInterface public void locate(String id){runOnUiThread(()->MainActivity.this.locate(id));}

  @JavascriptInterface public String load(){try{return MainActivity.this.loadEditorEntries();}catch(Exception e){return "[]";}}
  @JavascriptInterface public String loadFavoriteActivities(){return getPreferences(0).getString("favoriteActivities","[\"drink\",\"heart\"]");}
  @JavascriptInterface public String saveFavoriteActivities(String raw){try{JSONArray arr=new JSONArray(raw);if(arr.length()>16)return "error";return getPreferences(0).edit().putString("favoriteActivities",arr.toString()).commit()?"ok":"error";}catch(Exception e){return "error";}}
  @JavascriptInterface public void openLocationPicker(String id,double lat,double lon){runOnUiThread(()->locationPicker.show(id,lat,lon));}
  @JavascriptInterface public String save(String json){try{synchronized(MainActivity.this){new JSONArray(json);atomic(db,json.getBytes(java.nio.charset.StandardCharsets.UTF_8));prune(new JSONArray(json));}NasBackup.schedule(MainActivity.this);return "ok";}catch(Exception e){return "error";}}
  @JavascriptInterface public void editorWrite(String json,int token){new Thread(()->{String result=save(json);if(!isDestroyed())js("editorWriteResult("+token+","+"ok".equals(result)+")");},"diary-write").start();}
  @JavascriptInterface public void pick(String draftId){runOnUiThread(()->{pickingFor=draftId;if(Build.VERSION.SDK_INT>=29&&checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION)!=0&&(!getPreferences(0).getBoolean("mediaLocAsked",false)||shouldShowRequestPermissionRationale(android.Manifest.permission.ACCESS_MEDIA_LOCATION))){getPreferences(0).edit().putBoolean("mediaLocAsked",true).apply();requestPermissions(new String[]{android.Manifest.permission.ACCESS_MEDIA_LOCATION},45);}else openPicker();});}
  @JavascriptInterface public void share(String text){runOnUiThread(()->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,text);startActivity(Intent.createChooser(i,"일기 공유"));});}
  @JavascriptInterface public void exportBackup(){runOnUiThread(()->{
   if(importing||NasBackup.running){msg("다른 작업이 진행 중입니다.");return;}
   new AlertDialog.Builder(MainActivity.this).setTitle("내보내기").setMessage("일기와 첨부 파일을 ZIP으로 저장할까요?").setNegativeButton("취소",null).setPositiveButton("내보내기",(d,w)->{if(Build.VERSION.SDK_INT>=29)saveLocalZip(null);else systemZipPicker(EXPORT);}).show();
  });}
  @JavascriptInterface public void importBackup(){pickZip(IMPORT);}
  @JavascriptInterface public void localJourney(){pickZip(JOURNEY);}
  @JavascriptInterface public void localRestore(){pickZip(RESTORE_ZIP);}
  @JavascriptInterface public void play(String name){if(!name.matches("[a-zA-Z0-9_\\-]+\\.[a-zA-Z0-9]+"))return;runOnUiThread(()->{VideoView v=new VideoView(MainActivity.this);v.setVideoPath(new File(media,name).getAbsolutePath());MediaController c=new MediaController(MainActivity.this);v.setMediaController(c);AlertDialog d=new AlertDialog.Builder(MainActivity.this).setView(v).setPositiveButton("닫기",null).create();d.setOnDismissListener(x->v.stopPlayback());d.show();v.start();});}
  @JavascriptInterface public void appInfo(){runOnUiThread(()->new AlertDialog.Builder(MainActivity.this).setTitle("앱 정보").setMessage("날씨: Open-Meteo (CC BY 4.0)\nhttps://open-meteo.com/").setPositiveButton("닫기",null).show());}
  @JavascriptInterface public void nasConnect(String url,String user,String pass){runOnUiThread(()->{if(NasBackup.running||importing){js("nasConnectResult(false,\"다른 작업이 진행 중입니다.\")");return;}new Thread(()->{try{NasBackup.connect(MainActivity.this,url,user,pass);js("nasConnectResult(true,\"\")");}catch(Exception e){js("nasConnectResult(false,"+JSONObject.quote(NasBackup.error(e))+")");}}).start();});}
  @JavascriptInterface public void nasImport(){runOnUiThread(()->nasFiles(""));}
  @JavascriptInterface public void nas(){runOnUiThread(()->nasDialog());}
  @JavascriptInterface public String nasStatus(){return NasBackup.status(MainActivity.this);}
  @JavascriptInterface public void nasMode(String mode){
   if(NasBackup.configured(MainActivity.this))NasBackup.setMode(MainActivity.this,mode);
   js("nasChanged()");
  }
  @JavascriptInterface public void nasDisconnect(){runOnUiThread(()->{if(NasBackup.running){msg("백업 중에는 해제할 수 없습니다.");return;}NasBackup.disconnect(MainActivity.this);getPreferences(0).edit().remove("nasUrl").remove("nasUser").apply();js("nasChanged()");});}
  @JavascriptInterface public void nasNow(){runOnUiThread(()->{if(!NasBackup.configured(MainActivity.this)||NasBackup.running||importing)return;if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0&&!getPreferences(0).getBoolean("backupNotificationAsked",false)){getPreferences(0).edit().putBoolean("backupNotificationAsked",true).apply();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},46);return;}startNasBackup();});}
  @JavascriptInterface public void nasJourney(){runOnUiThread(()->nasFiles("Journey/"));}
  @JavascriptInterface public void nasRestore(){runOnUiThread(()->nasFiles("Backup/"));}

 }
 void startNasBackup(){if(NasBackup.running||importing)return;try{startForegroundService(new Intent(this,NasForegroundService.class));msg("백그라운드 NAS 백업 시작");}catch(Exception e){msg("백업을 시작하지 못했습니다.");}}
 String zipName(){
  return "my-days-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new Date())+".zip";
 }
 Intent zipIntent(String action){
  return new Intent(action).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
   .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
   .putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
    android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download"));
 }
 void systemZipPicker(int mode){
  Intent i=zipIntent(mode==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT);
  if(mode==EXPORT)i.putExtra(Intent.EXTRA_TITLE,zipName());
  else i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/zip","application/x-zip-compressed","application/octet-stream"});
  try{startActivityForResult(i,mode);}catch(ActivityNotFoundException|SecurityException e){msg("휴대전화 파일 선택기를 열 수 없습니다.");}
 }
 private void pickZip(int mode){runOnUiThread(()->{
  try{
   startActivityForResult(zipIntent(Intent.ACTION_GET_CONTENT).setPackage("com.sec.android.app.myfiles"),mode);
  }catch(ActivityNotFoundException|SecurityException e){systemZipPicker(mode);}
 });}
 void nasFileError(Exception e,String folder){
  if(isFinishing()||isDestroyed())return;
  String reason=NasBackup.error(e);
  if((e instanceof java.net.UnknownHostException||e instanceof java.net.ConnectException||e instanceof javax.net.ssl.SSLException||e instanceof java.net.SocketTimeoutException)&&NasBackup.configured(this)){
   NasBackup.prefs(this).edit().putBoolean("verified",false).putString("message",reason).apply();
   js("nasChanged()");
  }
  new AlertDialog.Builder(this).setTitle("NAS에서 열 수 없습니다").setMessage(reason)
   .setPositiveButton("내 파일에서 ZIP 선택",(v,w)->pickZip(IMPORT))
   .setNegativeButton("닫기",null).show();
 }
 void nasFiles(String folder){
  if(NasBackup.running||importing){msg("다른 작업이 진행 중입니다.");return;}
  ProgressDialog loading=ProgressDialog.show(this,"NAS","ZIP 목록 확인 중…",true,false);
  new Thread(()->{try{
   ArrayList<String> names=new ArrayList<>(),folders=new ArrayList<>(),labels=new ArrayList<>();Exception issue=null;int checked=0;
   for(String f:new String[]{"Journey/","Backup/"})try{List<String> files=NasBackup.list(this,f);checked++;for(String name:files){names.add(name);folders.add(f);labels.add(f+name);}}catch(Exception e){issue=e;}
   if(checked==0&&issue!=null)throw issue;
   NasBackup.prefs(this).edit().putBoolean("verified",true).putBoolean("failed",false).putString("message","연결 확인 완료").apply();js("nasChanged()");
   final boolean partial=checked<2;
   runOnUiThread(()->{if(isFinishing()||isDestroyed())return;loading.dismiss();if(names.isEmpty()){msg(partial?"일부 NAS 폴더를 열지 못했으며 ZIP 파일이 없습니다.":"ZIP 파일이 없습니다.");return;}new AlertDialog.Builder(this).setTitle(partial?"NAS 가져오기 (일부 폴더 확인 실패)":"NAS 가져오기").setItems(labels.toArray(new String[0]),(d,w)->nasDownload(folders.get(w),names.get(w))).setNegativeButton("취소",null).show();});
  }catch(Exception e){runOnUiThread(()->{loading.dismiss();nasFileError(e,folder);});}}).start();
 }
 void nasDownload(String folder,String name){
  if(NasBackup.running||importing)return;synchronized(NasBackup.LOCK){if(NasBackup.running||NasBackup.importing)return;importing=true;NasBackup.importing=true;}
  ProgressDialog loading=new ProgressDialog(this);loading.setTitle("NAS ZIP 가져오기");loading.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);loading.setMax(100);loading.setIndeterminate(true);loading.setCancelable(false);
  java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean(false);loading.setButton(DialogInterface.BUTTON_NEGATIVE,"중단",(d,w)->{});loading.show();loading.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->cancel.set(true));
  new Thread(()->{File temp=null;try{temp=File.createTempFile("nas-import-",".zip",getCacheDir());final long[] last={0};NasBackup.download(this,folder,name,temp,(done,total,phase)->{if(cancel.get())throw new InterruptedIOException();long now=SystemClock.elapsedRealtime();if(now-last[0]<250)return;last[0]=now;runOnUiThread(()->{loading.setIndeterminate(total<=0);loading.setMessage(android.text.format.Formatter.formatFileSize(this,done)+(total>0?" / "+android.text.format.Formatter.formatFileSize(this,total):""));loading.setProgress(total<=0?0:(int)(done*100/total));});});
   File ready=temp;temp=null;runOnUiThread(()->{loading.dismiss();synchronized(NasBackup.LOCK){importing=false;NasBackup.importing=false;if(isFinishing()||isDestroyed()){ready.delete();return;}startBackupImport(Uri.fromFile(ready),IMPORT);}});
  }catch(Exception e){runOnUiThread(()->{loading.dismiss();importing=false;NasBackup.importing=false;if(cancel.get())msg("가져오기 중단");else nasFileError(e,folder);});}finally{if(temp!=null)temp.delete();}}).start();
 }
 int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
 android.graphics.drawable.GradientDrawable rounded(int color){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(12));return d;}
 EditText nasField(LinearLayout l,String title,String hint,int type,String val){TextView label=new TextView(this);label.setText(title);label.setTextColor(0xff124e69);label.setPadding(0,dp(10),0,dp(5));l.addView(label);EditText field=new EditText(this);field.setSingleLine(true);field.setInputType(type);field.setTextSize(15);field.setHint(hint);field.setText(val);field.setPadding(dp(12),0,dp(12),0);field.setBackground(rounded(0xffe8f1f5));l.addView(field,new LinearLayout.LayoutParams(-1,dp(48)));return field;}
 void nasDialog(){
  if(NasBackup.running){msg("백업 중에는 연결을 변경할 수 없습니다.");return;}
  SharedPreferences p=NasBackup.prefs(this);LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(20),dp(4),dp(20),dp(16));
  EditText url=nasField(l,"서버 주소","https://NAS주소:5006/MyDays/",17,p.getString("url",getPreferences(0).getString("nasUrl","")));
  EditText user=nasField(l,"아이디","NAS 계정",1,p.getString("user",getPreferences(0).getString("nasUser","")));
  EditText pass=nasField(l,"비밀번호",NasBackup.configured(this)?"저장된 비밀번호 사용":"NAS 비밀번호",129,"");
  CheckBox show=new CheckBox(this);show.setText("비밀번호 표시");show.setOnCheckedChangeListener((v,on)->{pass.setInputType(on?145:129);pass.setSelection(pass.length());});l.addView(show);
  LinearLayout buttons=new LinearLayout(this);buttons.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);buttons.setPadding(0,dp(12),0,0);Button cancel=new Button(this),connect=new Button(this);cancel.setText("취소");cancel.setTextColor(0xff124e69);cancel.setBackground(rounded(0xffe8f1f5));connect.setText("연결");connect.setTextColor(Color.WHITE);connect.setBackground(rounded(0xff124e69));LinearLayout.LayoutParams cancelParams=new LinearLayout.LayoutParams(dp(88),dp(44));cancelParams.rightMargin=dp(10);buttons.addView(cancel,cancelParams);buttons.addView(connect,new LinearLayout.LayoutParams(dp(88),dp(44)));l.addView(buttons);l.setPadding(dp(20),dp(4),dp(20),dp(20));
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("NAS 연결").setView(l).create();String initialUrl=url.getText().toString(),initialUser=user.getText().toString();
  Runnable dismiss=()->{
   if(initialUrl.equals(url.getText().toString())&&initialUser.equals(user.getText().toString())&&pass.length()==0){dialog.dismiss();return;}
   new AlertDialog.Builder(this).setMessage("저장하지 않은 연결 정보를 버릴까요?").setNegativeButton("계속 편집",null).setPositiveButton("버리기",(v,w)->dialog.dismiss()).show();
  };
  dialog.setOnCancelListener(v->{if(!isFinishing()&&!isDestroyed()){dialog.show();dismiss.run();}});
  dialog.show();android.graphics.drawable.GradientDrawable dialogBg=rounded(0xffffffff);dialogBg.setCornerRadius(dp(20));if(dialog.getWindow()!=null){dialog.getWindow().setBackgroundDrawable(dialogBg);dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);}cancel.setOnClickListener(v->dismiss.run());connect.setOnClickListener(v->{String u=url.getText().toString().trim(),n=user.getText().toString().trim(),pw=pass.getText().toString();connect.setEnabled(false);connect.setText("확인 중…");cancel.setEnabled(false);dialog.setCancelable(false);((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(pass.getWindowToken(),0);new Thread(()->{try{String secret=pw;if(secret.isEmpty()&&NasBackup.configured(this)&&n.equals(p.getString("user",""))&&NasBackup.normalize(u).toString().equals(p.getString("url","")))secret=NasBackup.password(this);NasBackup.connect(this,u,n,secret);runOnUiThread(()->{dialog.dismiss();js("nasChanged()");msg("NAS 연결 완료");});}catch(Exception e){runOnUiThread(()->{connect.setEnabled(true);connect.setText("연결");cancel.setEnabled(true);dialog.setCancelable(true);msg(NasBackup.error(e));new AlertDialog.Builder(this).setMessage(NasBackup.error(e)).setPositiveButton("확인",null).show();});}}).start();});
 }
 private final Object thumbLock=new Object();
 File thumbnail(String name)throws Exception{File original=new File(media,name);if(!original.isFile())throw new IOException();File dir=new File(getCacheDir(),"thumb-v1");dir.mkdirs();File dest=new File(dir,name+"-"+original.length()+"-"+original.lastModified()+".jpg");if(dest.isFile())return dest;synchronized(thumbLock){if(dest.isFile())return dest;Bitmap b=PhotoOrientation.decode(original,360);if(b==null)throw new IOException();File temp=File.createTempFile("thumb-",".tmp",dir);try{try(OutputStream o=new FileOutputStream(temp)){if(!b.compress(Bitmap.CompressFormat.JPEG,82,o))throw new IOException();}if(!temp.renameTo(dest))throw new IOException();}finally{b.recycle();temp.delete();}return dest;}}
 void prune(JSONArray a){if(NasBackup.running)return;try{HashSet<String> keep=new HashSet<>();for(int i=0;i<a.length();i++){JSONArray m=a.getJSONObject(i).optJSONArray("media");if(m==null)continue;for(int j=0;j<m.length();j++){JSONObject e=m.getJSONObject(j);keep.add(e.optString("name"));keep.add(e.optString("thumb"));}}File[] fs=media.listFiles();if(fs!=null)for(File f:fs)if(!keep.contains(f.getName()))f.delete();}catch(Exception ignored){}}
 synchronized void backup(OutputStream stream)throws Exception{JourneyBackup.write(stream,new JSONArray(load()),media,getPreferences(0).getString("favoriteActivities","[\"drink\",\"heart\"]"),(a,b,c)->{});}
 void erase(File f){if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)erase(c);}f.delete();}
 synchronized void restore(BackupZip archive,BackupZip.Progress progress)throws Exception{
  File stage=new File(getFilesDir(),"restore-"+UUID.randomUUID()),sm=new File(stage,"media"),old=new File(getFilesDir(),"old-"+UUID.randomUUID());
  if(archive.total>getFilesDir().getUsableSpace())throw new IOException("복원에 필요한 여유 저장 공간이 부족합니다.");
  if(!sm.mkdirs())throw new IOException("임시 폴더 생성 실패");
  try{
   JSONArray a=archive.compatible?JourneyBackup.nativeEntries(archive,progress):new JSONArray(new String(archive.json(archive.entries.get("entries.json"),BackupZip.JSON_LIMIT,progress),java.nio.charset.StandardCharsets.UTF_8));
   Set<String> ids=new HashSet<>();
   for(int i=0;i<a.length();i++){JSONObject item=a.getJSONObject(i);String id=item.optString("id");if(!id.matches("[a-zA-Z0-9_\\-]+")||!ids.add(id)||!item.optString("date").matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new IOException("일기 형식 오류");JSONArray m=item.optJSONArray("media");if(m!=null)for(int k=0;k<m.length();k++){JSONObject obj=m.getJSONObject(k);String n=obj.getString("name"),t=obj.optString("thumb");if(!NasBackup.safe(n)||(!t.isEmpty()&&!NasBackup.safe(t))||!archive.entries.containsKey((archive.compatible?"":"media/")+n)||(!t.isEmpty()&&!archive.entries.containsKey((archive.compatible?"":"media/")+t)))throw new IOException("첨부 파일 누락");}}
   String favorites=null;if(archive.compatible){JSONObject meta=new JSONObject(new String(archive.json(archive.entries.get(JourneyBackup.MARKER),1024*1024,progress),java.nio.charset.StandardCharsets.UTF_8));JSONArray f=meta.optJSONArray("favorites");if(f!=null&&f.length()<=16)favorites=f.toString();atomic(new File(stage,"entries.json"),a.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
   long done=0;for(ZipEntry e:archive.entries.values()){if(archive.compatible&&(e.getName().equals(JourneyBackup.MARKER)||e.getName().endsWith(".json")))continue;File f=new File(stage,archive.compatible?"media/"+e.getName():e.getName());try(FileOutputStream disk=new FileOutputStream(f);BufferedOutputStream out=new BufferedOutputStream(disk)){archive.extract(e,out,BackupZip.LIMIT,done,archive.total,progress,"My Days 백업 확인 및 복원");out.flush();disk.getFD().sync();}done+=e.getSize();}
   progress.update(done,archive.total,"복원 저장 중");
   if(!data.renameTo(old))throw new IOException("기존 데이터 보존 실패");if(!stage.renameTo(data)){if(!old.renameTo(data))throw new IOException("복원 실패. 기존 백업 폴더 보존됨");throw new IOException("복원 실패");}erase(old);if(favorites!=null)getPreferences(0).edit().putString("favoriteActivities",favorites).apply();
  }finally{erase(stage);}
 }
 synchronized String mergeNative(BackupZip archive,BackupZip.Progress progress)throws Exception{
  JSONArray incoming=archive.compatible?JourneyBackup.nativeEntries(archive,progress):new JSONArray(new String(archive.json(archive.entries.get("entries.json"),BackupZip.JSON_LIMIT,progress),java.nio.charset.StandardCharsets.UTF_8));
  JSONArray current=new JSONArray(load());boolean empty=current.length()==0;Set<String> ids=new HashSet<>();for(int i=0;i<current.length();i++)ids.add(current.getJSONObject(i).getString("id"));
  File stage=new File(getFilesDir(),"journey-stage-"+UUID.randomUUID());if(!stage.mkdirs())throw new IOException("임시 폴더 생성 실패");
  Map<String,String> renamed=new HashMap<>();List<File> moved=new ArrayList<>();int added=0,skipped=0;long done=0;boolean committed=false;
  try{
   for(int i=0;i<incoming.length();i++){
    JSONObject e=incoming.getJSONObject(i);String id=e.optString("id");if(!id.matches("[a-zA-Z0-9_-]+")||!e.optString("date").matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))throw new IOException("일기 형식 오류");
    if(!ids.add(id)){skipped++;continue;}
    JSONArray m=e.optJSONArray("media");if(m!=null)for(int k=0;k<m.length();k++){JSONObject obj=m.getJSONObject(k);for(String key:new String[]{"name","thumb"}){String old=obj.optString(key);if(old.isEmpty()&&key.equals("thumb"))continue;if(!NasBackup.safe(old))throw new IOException("첨부 파일 이름 오류");
     String name=renamed.get(old);if(name==null){ZipEntry z=archive.entries.get((archive.compatible?"":"media/")+old);if(z==null)throw new IOException("첨부 파일 누락");name=UUID.randomUUID()+old.substring(old.lastIndexOf('.'));File f=new File(stage,name);try(FileOutputStream os=new FileOutputStream(f)){archive.extract(z,os,BackupZip.LIMIT,done,archive.total,progress,"첨부 파일 확인 중");os.getFD().sync();}done+=z.getSize();renamed.put(old,name);}obj.put(key,name);
    }}
    current.put(e);added++;
   }
   String favorites=null;if(empty&&archive.compatible){JSONObject meta=new JSONObject(new String(archive.json(archive.entries.get(JourneyBackup.MARKER),1024*1024,progress),java.nio.charset.StandardCharsets.UTF_8));JSONArray f=meta.optJSONArray("favorites");if(f!=null&&f.length()<=16)favorites=f.toString();}
   progress.update(archive.total,archive.total,"저장 중");
   File[] files=stage.listFiles();if(files==null)throw new IOException("임시 파일 확인 실패");for(File f:files){File dest=new File(media,f.getName());if(dest.exists()||!f.renameTo(dest))throw new IOException("첨부 파일 저장 실패");moved.add(dest);}
   atomic(db,current.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));committed=true;if(favorites!=null)getPreferences(0).edit().putString("favoriteActivities",favorites).apply();
   return "추가된 일기 "+added+"개 · 중복 건너뜀 "+skipped+"개";
  }finally{if(!committed)for(File f:moved)f.delete();erase(stage);}
 }
 @Override protected void onActivityResult(int req,int result,Intent i){super.onActivityResult(req,result,i);if(result!=RESULT_OK||i==null){if(req==PICK)js("resumeEditorKeyboard()");return;}if(req==PICK){final String owner=pickingFor;ArrayList<Uri> uris=new ArrayList<>();if(i.getClipData()!=null)for(int n=0;n<i.getClipData().getItemCount();n++)uris.add(i.getClipData().getItemAt(n).getUri());else if(i.getData()!=null)uris.add(i.getData());new Thread(()->{JSONArray a=new JSONArray();int failed=0;for(Uri u:uris){File f=null;try{String type=getContentResolver().getType(u);boolean video=type!=null&&type.startsWith("video/");if(type==null||(!video&&!type.startsWith("image/")))throw new IOException();String id=UUID.randomUUID().toString();String ext=video?".mp4":type.contains("png")?".png":type.contains("webp")?".webp":type.contains("gif")?".gif":type.contains("heic")?".heic":type.contains("heif")?".heif":".jpg";f=new File(media,id+ext);try(InputStream in=attachmentStream(u,video);OutputStream out=new FileOutputStream(f)){copy(in,out);}String thumb="";if(video){try(MediaMetadataRetriever mm=new MediaMetadataRetriever()){mm.setDataSource(f.getAbsolutePath());Bitmap b=mm.getFrameAtTime();if(b!=null){thumb=id+"_thumb.jpg";try(OutputStream o=new FileOutputStream(new File(media,thumb))){b.compress(Bitmap.CompressFormat.JPEG,85,o);}b.recycle();}}catch(Exception ignored){}}else if(ext.equals(".heic")||ext.equals(".heif")){try{Bitmap b=PhotoOrientation.decode(f,1024);if(b!=null){thumb=id+"_thumb.jpg";try(OutputStream o=new FileOutputStream(new File(media,thumb))){b.compress(Bitmap.CompressFormat.JPEG,90,o);}b.recycle();}}catch(Exception ignored){}}JSONObject j=new JSONObject();j.put("name",f.getName());j.put("kind",video?"video":"image");j.put("thumb",thumb);if(!video)photoMetadata(f,j);a.put(j);}catch(Exception e){if(f!=null)f.delete();failed++;}}js("picked("+a.toString()+","+JSONObject.quote(owner)+")");if(failed>0)msg("일부 첨부 파일을 불러오지 못했습니다.");}).start();}else if(req==IMPORT||req==JOURNEY||req==RESTORE_ZIP||req==EXPORT){
  Uri selected=i.getData();
  if(selected==null)return;
  if(!LocalZip.accepts(selected.getScheme(),selected.getAuthority(),selected.getPath())){
   new AlertDialog.Builder(this).setTitle("휴대전화 파일만 사용할 수 있습니다")
    .setMessage("내장 저장공간의 다운로드 폴더를 선택하세요.")
    .setPositiveButton("내장 저장공간 열기",(v,w)->systemZipPicker(req)).setNegativeButton("취소",null).show();
   return;
  }
  if(req==EXPORT)saveLocalZip(selected);else startBackupImport(selected,req);
 }}
 void saveLocalZip(Uri selected){
  synchronized(NasBackup.LOCK){if(NasBackup.running||NasBackup.importing||importing){msg("다른 작업이 진행 중입니다.");return;}importing=true;NasBackup.importing=true;}
  ProgressDialog dialog=new ProgressDialog(this);dialog.setTitle("내보내기");dialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);dialog.setMax(100);dialog.setIndeterminate(true);dialog.setMessage("ZIP 준비 중…");dialog.setCancelable(false);
  java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean(false);
  dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"취소",(d,w)->{});dialog.show();dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->{cancel.set(true);dialog.setMessage("안전하게 취소 중…");dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setEnabled(false);});
  final long[] last={0};
  new Thread(()->{
   String result;Uri target=selected;ContentResolver resolver=getContentResolver();boolean direct=selected==null&&Build.VERSION.SDK_INT>=29;
   try{
    if(direct){ContentValues values=new ContentValues();values.put("_display_name",zipName());values.put("mime_type","application/zip");values.put("relative_path",Environment.DIRECTORY_DOWNLOADS+"/My Days/");values.put("is_pending",1);target=resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);}
    if(target==null)throw new IOException("다운로드 폴더에 파일을 만들 수 없습니다.");
    try(OutputStream out=resolver.openOutputStream(target,"w")){
     if(out==null)throw new IOException("저장할 파일을 열 수 없습니다.");
     synchronized(this){JourneyBackup.write(out,new JSONArray(load()),media,getPreferences(0).getString("favoriteActivities","[\"drink\",\"heart\"]"),(done,total,phase)->{
      if(cancel.get())throw new InterruptedIOException();long now=SystemClock.elapsedRealtime();if(now-last[0]<200&&done!=total)return;last[0]=now;int pct=total>0?(int)Math.min(99,done*100.0/total):0;
      runOnUiThread(()->{if(!cancel.get()&&dialog.isShowing()){dialog.setIndeterminate(total<=0);dialog.setProgress(pct);dialog.setMessage(phase);}});
     });}
    }
    if(cancel.get())throw new InterruptedIOException();
    if(direct){ContentValues ready=new ContentValues();ready.put("is_pending",0);if(resolver.update(target,ready,null,null)!=1)throw new IOException("백업 파일 저장을 완료하지 못했습니다.");}
    result=direct?"내 파일 → 다운로드 → My Days에 저장했습니다.":"내 파일에 백업을 저장했습니다.";
   }catch(Exception e){
    boolean removed=target==null; if(target!=null)try{removed=resolver.delete(target,null,null)>0;}catch(Exception ignored){}
    result=(cancel.get()?"내보내기를 취소했습니다.":"저장 실패: "+e.getMessage())+(removed?"":"\n미완성 파일을 내 파일에서 삭제하세요.");
   }finally{importing=false;NasBackup.importing=false;NasBackup.schedule(this);}
   final String message=result;
   runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()){dialog.dismiss();msg(message);}});
  }).start();
 }
 void startBackupImport(Uri uri,int mode){
  if(NasBackup.running||importing){msg("백업 또는 가져오기 작업이 진행 중입니다.");return;}
  synchronized(NasBackup.LOCK){if(NasBackup.running||NasBackup.importing){msg("다른 작업이 진행 중입니다.");return;}importing=true;NasBackup.importing=true;}
  ProgressDialog dialog=new ProgressDialog(this);dialog.setTitle("백업 파일 가져오기");dialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);dialog.setMax(100);dialog.setMessage("ZIP 확인 중…");dialog.setIndeterminate(true);dialog.setCancelable(false);
  java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean(false);
  dialog.setButton(DialogInterface.BUTTON_NEGATIVE,"중단",(d,w)->{});dialog.show();dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v->{cancel.set(true);dialog.setMessage("안전하게 중단 중…");dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setEnabled(false);});
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  final long[] last={0};
  BackupZip.Progress progress=(done,total,phase)->{if(cancel.get())throw new InterruptedIOException("가져오기를 중단했습니다. 같은 ZIP을 다시 선택하면 이미 저장된 일기는 건너뜁니다.");long now=SystemClock.elapsedRealtime();if(now-last[0]<200&&done!=total)return;last[0]=now;int pct=total>0?(int)Math.min(100,done*100.0/total):0;runOnUiThread(()->{if(dialog.isShowing()){dialog.setIndeterminate(total<=0);dialog.setProgress(pct);dialog.setMessage(phase);}});};
  new Thread(()->{
   String report;boolean success=false;File temp=null;ParcelFileDescriptor fd=null;BackupZip archive=null;
   try{
    // Clear only abandoned temporary import stages, never existing diary/old backups.
    File[] abandoned=getFilesDir().listFiles(f->f.isDirectory()&&(f.getName().startsWith("restore-")||f.getName().startsWith("journey-stage-")));if(abandoned!=null)for(File f:abandoned)erase(f);
    File[] cached=getCacheDir().listFiles(f->f.isFile()&&f.getName().startsWith("import-")&&f.getName().endsWith(".zip"));if(cached!=null)for(File f:cached)f.delete();
    // Seekable local providers: read ZIP64 directly without a second compressed copy.
    if("file".equals(uri.getScheme())&&uri.getPath()!=null)archive=new BackupZip(new File(uri.getPath()));
    if(archive==null)try{fd=getContentResolver().openFileDescriptor(uri,"r");if(fd!=null&&fd.getStatSize()>0){android.system.Os.lseek(fd.getFileDescriptor(),0,android.system.OsConstants.SEEK_SET);archive=new BackupZip(new File("/proc/self/fd/"+fd.getFd()));}}catch(ZipException e){throw new IOException("ZIP 파일이 손상되었거나 다운로드가 완료되지 않았습니다.",e);}catch(Exception ignored){}
    if(archive==null){
     long size=-1;try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()&&!c.isNull(0))size=c.getLong(0);}catch(Exception ignored){}
     if(size>0&&size>getFilesDir().getUsableSpace())throw new IOException("저장 공간이 부족합니다. ZIP을 휴대전화에 다운로드한 후 다시 선택하세요.");
     temp=File.createTempFile("import-",".zip",getCacheDir());long copied=0;byte[] buf=new byte[256*1024];
     try(InputStream in=getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(temp)){if(in==null)throw new IOException("파일을 열 수 없습니다.");int n;while((n=in.read(buf))!=-1){copied+=n;if(copied>BackupZip.LIMIT)throw new IOException("ZIP 용량 한도 초과");out.write(buf,0,n);progress.update(copied,size,"ZIP 준비 중");}out.getFD().sync();}
     if(size>=0&&copied!=size)throw new IOException("ZIP 다운로드가 완료되지 않았습니다.");
     archive=new BackupZip(temp);
    }
    final boolean nativeBackup=archive.myDays;
    {
     java.util.concurrent.CountDownLatch wait=new java.util.concurrent.CountDownLatch(1);java.util.concurrent.atomic.AtomicBoolean allow=new java.util.concurrent.atomic.AtomicBoolean(false);
     runOnUiThread(()->{if(isFinishing()||isDestroyed()){wait.countDown();return;}new AlertDialog.Builder(this).setTitle("가져오기 확인").setMessage(nativeBackup?"My Days 백업입니다. 기존 일기를 유지하고 새 일기만 추가합니다. 계속할까요?":"Journey 일기를 가져올까요? 같은 일기의 중복을 건너뜁니다.").setNegativeButton("취소",(d,w)->wait.countDown()).setPositiveButton("가져오기",(d,w)->{allow.set(true);wait.countDown();}).setOnCancelListener(d->wait.countDown()).show();});
     while(!wait.await(1,java.util.concurrent.TimeUnit.SECONDS)){if(cancel.get()||isFinishing()||isDestroyed())break;}
     if(!allow.get()||cancel.get())throw new InterruptedIOException("복원을 취소했습니다. 기존 데이터는 유지됩니다.");
    }
    if(nativeBackup){report=mergeNative(archive,progress);success=true;}else{
     JourneyImporter.Result r;synchronized(this){r=JourneyImporter.run(archive,new File(getFilesDir(),"journey-stage-"+UUID.randomUUID()),media,new JSONArray(load()),a->atomic(db,a.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)),progress);}
     report="추가된 일기 "+r.added+"개\n갱신 "+r.updated+"개 · 기기 변경 보존 "+r.conflicts+"개\n중복 건너뜀 "+r.skipped+"개\n사진 "+r.photos+"개 · 동영상 "+r.videos+"개";success=true;
    }
   }catch(Exception e){report=(e instanceof InterruptedIOException?"중단되었습니다.":"가져오기를 완료하지 못했습니다.")+"\n"+(e.getMessage()==null?"ZIP 형식 또는 저장 공간을 확인하세요.":e.getMessage())+"\n기존 일기는 유지됩니다. Journey는 같은 파일을 다시 선택하면 저장된 일기를 건너뜁니다.";}
   finally{if(archive!=null)try{archive.close();}catch(Exception ignored){}if(fd!=null)try{fd.close();}catch(Exception ignored){}if(temp!=null)temp.delete();}
   importing=false;NasBackup.importing=false;if("file".equals(uri.getScheme())&&uri.getPath()!=null&&new File(uri.getPath()).getName().startsWith("nas-import-"))new File(uri.getPath()).delete();NasBackup.schedule(this);final String message=report;final boolean ok=success;
   runOnUiThread(()->{getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(isFinishing()||isDestroyed())return;dialog.dismiss();web.reload();new AlertDialog.Builder(this).setTitle(ok?"가져오기 완료":"가져오기 중단").setMessage(message).setPositiveButton("확인",null).show();});
  }).start();
 }
 @Override public void onBackPressed(){if(locationPicker!=null&&locationPicker.active()){locationPicker.cancel();return;}js("backAction()");}
}
