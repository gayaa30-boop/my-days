package kr.ds.diarylife;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.maps.*;
import com.google.android.gms.maps.model.*;
import org.json.*;
import java.io.File;
import java.util.*;

/** A native Google Maps view above the WebView's Places content; other screens stay unchanged. */
final class GoogleMapPane {
 private final MainActivity a; private final FrameLayout root; private FrameLayout pane;
 private MapView view; private GoogleMap map; private boolean started,resumed,shown,initial=true;
 private Bundle saved;
 private LatLng focus; private final List<Record> records=new ArrayList<>();
 private final Map<Marker,List<String>> groups=new HashMap<>();
 private final Map<String,BitmapDescriptor> icons=new LinkedHashMap<String,BitmapDescriptor>(32,0.75f,true){
  @Override protected boolean removeEldestEntry(Map.Entry<String,BitmapDescriptor> e){return size()>128;}
 };
 private static final int BLUE=0xff124e69;
 private static final class Record {String id,photo;LatLng point;Record(String id,String photo,LatLng point){this.id=id;this.photo=photo;this.point=point;}}
 GoogleMapPane(MainActivity a,FrameLayout root,Bundle saved){this.a=a;this.root=root;this.saved=saved;}
 int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 void onStart(){started=true;if(view!=null)view.onStart();}
 void onResume(){resumed=true;if(view!=null)view.onResume();}
 void onPause(){if(view!=null&&resumed)view.onPause();resumed=false;}
 void onStop(){if(view!=null&&started)view.onStop();started=false;}
 void onDestroy(){if(view!=null)view.onDestroy();view=null;map=null;icons.clear();}
 void onLowMemory(){icons.clear();if(view!=null)view.onLowMemory();}
 void onSaveInstanceState(Bundle b){if(view!=null)view.onSaveInstanceState(b);else if(saved!=null)b.putAll(saved);}
 void hide(){shown=false;if(pane!=null)pane.setVisibility(View.GONE);}
 private Button control(String text,String desc,Runnable action){Button b=new Button(a);b.setText(text);b.setTextSize(text.length()>1?13:25);b.setTextColor(BLUE);b.setAllCaps(false);b.setPadding(0,0,0,0);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setBackground(bg(0xffffffff,9));b.setElevation(dp(2));b.setContentDescription(desc);b.setOnClickListener(v->action.run());return b;}
 private void create(){
  pane=new FrameLayout(a);pane.setBackgroundColor(0xffedf3f5);root.addView(pane,new FrameLayout.LayoutParams(1,1));
  if(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(a)!=ConnectionResult.SUCCESS){
   TextView t=new TextView(a);t.setGravity(Gravity.CENTER);t.setText("Google Play 서비스가 필요합니다.");t.setTextColor(BLUE);pane.addView(t,new FrameLayout.LayoutParams(-1,-1));
  }else{
   view=new MapView(a);pane.addView(view,new FrameLayout.LayoutParams(-1,-1));view.onCreate(saved);saved=null;
   if(started)view.onStart();if(resumed)view.onResume();
   view.getMapAsync(g->{map=g;g.getUiSettings().setMapToolbarEnabled(false);g.getUiSettings().setZoomControlsEnabled(false);g.getUiSettings().setCompassEnabled(true);
    g.setOnCameraIdleListener(()->{if(shown)draw();});g.setOnMarkerClickListener(m->{List<String> ids=groups.get(m);if(ids!=null){a.js("showCluster("+new JSONArray(ids).toString()+")");return true;}return false;});
    if(shown)applyCamera();});
  }
  LinearLayout controls=new LinearLayout(a);controls.setOrientation(LinearLayout.VERTICAL);
  Button[] bs={control("전체","전체 기록 위치",this::fit),control("현재","현재 위치",()->a.locate("map")),control("+","지도 확대",()->zoom(1)),control("−","지도 축소",()->zoom(-1))};
  for(Button b:bs){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.bottomMargin=dp(6);controls.addView(b,lp);}
  FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(dp(44),-2,Gravity.TOP|Gravity.RIGHT);cp.topMargin=dp(12);cp.rightMargin=dp(10);pane.addView(controls,cp);
  Button add=control("＋  새 일기","새 일기",()->a.js("openEditor()"));add.setTextColor(0xffffffff);add.setTextSize(16);add.setBackground(bg(BLUE,18));add.setPadding(dp(19),0,dp(19),0);add.setElevation(dp(5));
  FrameLayout.LayoutParams ap=new FrameLayout.LayoutParams(-2,dp(49),Gravity.BOTTOM|Gravity.RIGHT);ap.rightMargin=dp(18);ap.bottomMargin=dp(32);pane.addView(add,ap);
  // Google logo and legal attributions remain visible, without overlaying the bottom-right controls.
  if(map!=null)map.setPadding(0,0,0,0);
 }
 void show(String json,String focusJson,double left,double top,double width,double height,double cssWidth){
  if(cssWidth<=0||width<=0||height<=0)return;
  records.clear();try{JSONArray array=new JSONArray(json);for(int i=0;i<array.length();i++){JSONObject o=array.getJSONObject(i);double lat=o.optDouble("lat"),lon=o.optDouble("lon");if(!a.validCoords(lat,lon))continue;String id=o.optString("id"),photo=o.optString("photo");if(!id.isEmpty())records.add(new Record(id,photo,new LatLng(lat,lon)));}}catch(Exception ignored){}
  focus=null;try{JSONObject o=new JSONObject(focusJson);double lat=o.optDouble("lat"),lon=o.optDouble("lon");if(a.validCoords(lat,lon))focus=new LatLng(lat,lon);}catch(Exception ignored){}
  shown=true; if(pane==null)create();
  resize(left,top,width,height,cssWidth);pane.setVisibility(View.VISIBLE);pane.bringToFront();
  if(map!=null)pane.post(this::applyCamera);
 }
 void resize(double left,double top,double width,double height,double cssWidth){
  if(pane==null||cssWidth<=0||width<=0||height<=0)return;
  double scale=a.web.getWidth()/cssWidth;if(!Double.isFinite(scale)||scale<=0)return;
  FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(Math.max(1,(int)Math.round(width*scale)),Math.max(1,(int)Math.round(height*scale)),Gravity.TOP|Gravity.LEFT);
  p.leftMargin=Math.max(0,(int)Math.round(left*scale));p.topMargin=Math.max(0,(int)Math.round(top*scale));pane.setLayoutParams(p);
 }
 private void applyCamera(){if(map==null||!shown)return;
  if(focus!=null){LatLng p=focus;focus=null;initial=false;map.moveCamera(CameraUpdateFactory.newLatLngZoom(p,16));}
  else if(initial){initial=false;fit();}else draw();
 }
 private void zoom(float delta){if(map!=null)map.animateCamera(CameraUpdateFactory.zoomBy(delta));}
 void go(double lat,double lon){if(map!=null&&shown&&a.validCoords(lat,lon))map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat,lon),15));}
 private void fit(){if(map==null)return;if(records.isEmpty()){map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(36.5,127.8),6));return;}
  LatLng first=records.get(0).point;boolean same=true;LatLngBounds.Builder b=new LatLngBounds.Builder();for(Record r:records){b.include(r.point);if(!first.equals(r.point))same=false;}
  if(same){map.moveCamera(CameraUpdateFactory.newLatLngZoom(first,15));return;}
  if(view.getWidth()>dp(100)&&view.getHeight()>dp(100))map.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(),view.getWidth(),view.getHeight(),dp(48)));
  else view.post(()->{if(shown&&view.getWidth()>dp(100)&&view.getHeight()>dp(100))fit();});
 }
 private void draw(){if(map==null||!shown||view.getWidth()==0)return;
  map.clear();groups.clear();Projection projection=map.getProjection();int cell=dp(64),w=view.getWidth(),h=view.getHeight();
  Map<String,List<Record>> buckets=new LinkedHashMap<>();
  for(Record r:records){Point p=projection.toScreenLocation(r.point);if(p.x < -cell||p.x>w+cell||p.y < -cell||p.y>h+cell)continue;String key=Math.floorDiv(p.x,cell)+":"+Math.floorDiv(p.y,cell);buckets.computeIfAbsent(key,k->new ArrayList<>()).add(r);}
  for(List<Record> group:buckets.values()){
   Record first=group.get(0);List<String> ids=new ArrayList<>();String photo="";
   for(Record r:group){ids.add(r.id);if(photo.isEmpty()&&!r.photo.isEmpty())photo=r.photo;}
   MarkerOptions options=new MarkerOptions().position(first.point).anchor(.5f,.6f);
   BitmapDescriptor image=markerImage(photo,group.size());if(image!=null)options.icon(image);
   Marker m=map.addMarker(options);if(m!=null)groups.put(m,ids);
  }
 }
 private BitmapDescriptor markerImage(String name,int count){
  String key=name+"|"+count;BitmapDescriptor hit=icons.get(key);if(hit!=null)return hit;
  int side=dp(50),border=dp(2);Bitmap out=Bitmap.createBitmap(side+dp(8),side+dp(8),Bitmap.Config.ARGB_8888);
  Canvas c=new Canvas(out);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  RectF card=new RectF(border,dp(5),side,side+dp(3));p.setColor(Color.WHITE);c.drawRoundRect(card,dp(8),dp(8),p);
  RectF inside=new RectF(card.left+border,card.top+border,card.right-border,card.bottom-border);
  Bitmap image=null;
  if(name.matches("[a-zA-Z0-9_\\-]+\\.[a-zA-Z0-9]+")){
   try{File f=new File(a.media,name);BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getPath(),opts);opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>side*2)opts.inSampleSize*=2;opts.inJustDecodeBounds=false;image=BitmapFactory.decodeFile(f.getPath(),opts);}catch(Exception ignored){}
  }
  if(image!=null){Path path=new Path();path.addRoundRect(inside,dp(6),dp(6),Path.Direction.CW);c.save();c.clipPath(path);int sz=Math.min(image.getWidth(),image.getHeight()),x=(image.getWidth()-sz)/2,y=(image.getHeight()-sz)/2;c.drawBitmap(image,new Rect(x,y,x+sz,y+sz),inside,p);c.restore();image.recycle();}
  else{p.setColor(BLUE);c.drawRoundRect(inside,dp(6),dp(6),p);float cx=inside.centerX(),cy=inside.centerY()-dp(3);p.setColor(Color.WHITE);c.drawCircle(cx,cy,dp(7),p);Path pin=new Path();pin.moveTo(cx-dp(6),cy+dp(3));pin.lineTo(cx,cy+dp(13));pin.lineTo(cx+dp(6),cy+dp(3));pin.close();c.drawPath(pin,p);p.setColor(BLUE);c.drawCircle(cx,cy,dp(3),p);}
  if(count>1){String s=count>999?"999+":String.valueOf(count);p.setTextSize(dp(10));p.setTypeface(Typeface.DEFAULT_BOLD);float bw=Math.max(dp(19),p.measureText(s)+dp(9));RectF badge=new RectF(out.getWidth()-bw,0,out.getWidth(),dp(19));p.setColor(BLUE);c.drawRoundRect(badge,dp(9),dp(9),p);p.setColor(Color.WHITE);p.setTextAlign(Paint.Align.CENTER);c.drawText(s,badge.centerX(),badge.centerY()-(p.ascent()+p.descent())/2,p);}
  BitmapDescriptor descriptor=BitmapDescriptorFactory.fromBitmap(out);icons.put(key,descriptor);out.recycle();return descriptor;
 }
}
