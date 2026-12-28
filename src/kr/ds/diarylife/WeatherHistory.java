package kr.ds.diarylife;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import okhttp3.*;
import java.io.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** One day of hourly weather per rounded location; rate limited and cached locally. */
final class WeatherHistory {
 private final Context context;
 private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(12,TimeUnit.SECONDS).callTimeout(18,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
 WeatherHistory(Context c){context=c.getApplicationContext();}
 static JSONObject delay(long ms,boolean global){try{return new JSONObject().put("retryAfterMs",ms).put("global",global);}catch(Exception e){return new JSONObject();}}
 static boolean valid(JSONObject w){if(w==null)return false;double t=w.optDouble("temp",Double.NaN);int c=w.optInt("code",-1);return Double.isFinite(t)&&t>=-100&&t<=70&&c>=0&&c<=99;}
 static JSONObject journey(JSONObject e){try{JSONObject orig=e.optJSONObject("journeyOriginal"),w=orig==null?null:orig.optJSONObject("weather");if(w==null)return null;int id=w.optInt("id",-1);double temp=w.optDouble("degree_c",Double.NaN);int code=id>=200&&id<300?95:id>=300&&id<400?51:id>=500&&id<600?61:id>=600&&id<700?71:id>=700&&id<800?45:id==800?0:id==801?1:id==802?2:id==803||id==804?3:-1;JSONObject j=new JSONObject().put("temp",temp).put("code",code).put("source","Journey");return valid(j)?j:null;}catch(Exception ignored){return null;}}
 static JSONObject hour(JSONObject root,String date,String time,String source)throws JSONException{
  JSONObject h=root.optJSONObject("hourly");if(h==null)return null;JSONArray times=h.optJSONArray("time"),temps=h.optJSONArray("temperature_2m"),codes=h.optJSONArray("weather_code");if(times==null||temps==null||codes==null)return null;
  String target=date+"T"+time.substring(0,2)+":00";for(int i=0;i<times.length();i++){if(!target.equals(times.optString(i)))continue;if(temps.isNull(i)||codes.isNull(i))continue;JSONObject result=new JSONObject().put("temp",temps.optDouble(i,Double.NaN)).put("code",codes.optInt(i,-1)).put("observedAt",target).put("timezone",root.optString("timezone")).put("source",source);return valid(result)?result:null;}return null;
 }
 JSONObject fetch(double lat,double lon,String date,String time){
  try{
   LocalDate d=LocalDate.parse(date);LocalTime.parse(time);long days=ChronoUnit.DAYS.between(d,LocalDate.now());
   if(d.getYear()<1940||days< -1)return delay(86400000L,false);
   boolean archive=days>7;String source=archive?"Open-Meteo archive":"Open-Meteo forecast";
   String latText=String.format(Locale.US,"%.3f",lat),lonText=String.format(Locale.US,"%.3f",lon);
   File directory=new File(context.getCacheDir(),"weather-days-v1");directory.mkdirs();File cache=new File(directory,latText+"_"+lonText+"_"+date+"_"+(archive?"a":"f")+".json");
   if(cache.isFile()&&(archive||System.currentTimeMillis()-cache.lastModified()<900000L)){
    try{JSONObject value=hour(new JSONObject(new String(MainActivity.read(cache),java.nio.charset.StandardCharsets.UTF_8)),date,time,source);if(value!=null)return value;}catch(Exception ignored){}
   }
   SharedPreferences limits=context.getSharedPreferences("weather_limits",0);long now=System.currentTimeMillis();String today=LocalDate.now().toString();synchronized(WeatherHistory.class){int count=today.equals(limits.getString("day",""))?limits.getInt("count",0):0;
   if(now<limits.getLong("pauseUntil",0))return delay(Math.max(30000L,limits.getLong("pauseUntil",0)-now),true);
   if(count>=800)return delay(3600000L,true);
   limits.edit().putString("day",today).putInt("count",count+1).apply();}
   HttpUrl url=new HttpUrl.Builder().scheme("https").host(archive?"archive-api.open-meteo.com":"api.open-meteo.com").addPathSegment("v1").addPathSegment(archive?"archive":"forecast").addQueryParameter("latitude",latText).addQueryParameter("longitude",lonText).addQueryParameter("hourly","temperature_2m,weather_code").addQueryParameter("start_date",date).addQueryParameter("end_date",date).addQueryParameter("timezone","auto").build();
   try(Response r=http.newCall(new Request.Builder().url(url).build()).execute()){
    if(r.code()==429){limits.edit().putLong("pauseUntil",now+3600000L).apply();return delay(3600000L,true);}
    if(r.code()>=500)return delay(60000L,true);
    if(!r.isSuccessful()||r.body()==null)return delay(86400000L,false);
    String json=r.body().string();JSONObject root=new JSONObject(json);JSONObject result=hour(root,date,time,source);
    if(result==null)return delay(86400000L,false);
    try{android.util.AtomicFile af=new android.util.AtomicFile(cache);synchronized(WeatherHistory.class){FileOutputStream out=af.startWrite();try{out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));af.finishWrite(out);}catch(IOException ex){af.failWrite(out);}}}catch(IOException ignored){}
    return result;
   }
  }catch(java.time.DateTimeException e){return delay(86400000L,false);}catch(Exception e){return delay(60000L,true);}
 }
}
