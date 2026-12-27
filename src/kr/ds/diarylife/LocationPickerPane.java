package kr.ds.diarylife;

import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.maps.*;
import com.google.android.gms.maps.model.*;
import org.json.JSONObject;
import java.util.Locale;
import java.util.concurrent.*;

/** Full-screen map selection without changing the Places map or the editor draft until confirmed. */
final class LocationPickerPane {
 private final MainActivity a;
 private final FrameLayout root;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private final ExecutorService geocoder=Executors.newSingleThreadExecutor();
 private FrameLayout pane, mapArea;
 private MapView view;
 private GoogleMap map;
 private TextView address, hint;
 private Button confirm;
 private String request="", gpsRequest="", selectedAddress="";
 private LatLng target, pendingGps;
 private boolean started,resumed, hasPoint, userMoved, moving;
 private int gpsSerial, geoSerial;
 private Future<?> lookup;
 private Runnable debounce;
 private static final int BLUE=0xff124e69;
 LocationPickerPane(MainActivity a, FrameLayout root){this.a=a;this.root=root;}
 int dp(float n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 boolean active(){return pane!=null;}
 void onStart(){started=true;if(view!=null)view.onStart();}
 void onResume(){resumed=true;if(view!=null)view.onResume();}
 void onPause(){if(view!=null&&resumed)view.onPause();resumed=false;}
 void onStop(){if(view!=null&&started)view.onStop();started=false;}
 void onLowMemory(){if(view!=null)view.onLowMemory();}
 void onDestroy(){close();geocoder.shutdownNow();}
 private GradientDrawable rounded(int color,int radius){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));return b;}
 private Button button(String label,int color,int background){Button b=new Button(a);b.setText(label);b.setAllCaps(false);b.setTextColor(color);b.setTextSize(15);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(10),0,dp(10),0);b.setBackground(rounded(background,10));return b;}
 private TextView text(String label,int size,int color){TextView t=new TextView(a);t.setText(label);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
 void show(String id,double lat,double lon){
  if(active())close();
  if(GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(a)!=ConnectionResult.SUCCESS){a.msg("Google Play 서비스가 필요합니다.");a.js("locationPickerCancelled("+JSONObject.quote(id)+")");return;}
  request=id;target=a.validCoords(lat,lon)?new LatLng(lat,lon):null;hasPoint=target!=null;userMoved=false;moving=false;selectedAddress="";pendingGps=null;
  a.hideEditorKeyboard();
  pane=new FrameLayout(a);pane.setBackgroundColor(0xfff3f6f8);pane.setClickable(true);
  LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);pane.addView(content,new FrameLayout.LayoutParams(-1,-1));root.addView(pane,new FrameLayout.LayoutParams(-1,-1));
  LinearLayout header=new LinearLayout(a);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(8),0,dp(12),0);header.setBackgroundColor(0xfff3f6f8);
  Button back=button("‹",BLUE,0xfff3f6f8);back.setTextSize(28);back.setContentDescription("뒤로");back.setOnClickListener(v->cancel());header.addView(back,new LinearLayout.LayoutParams(dp(44),dp(48)));
  TextView title=text("위치 설정",19,BLUE);header.addView(title,new LinearLayout.LayoutParams(0,dp(48),1));content.addView(header,new LinearLayout.LayoutParams(-1,dp(52)));
  mapArea=new FrameLayout(a);content.addView(mapArea,new LinearLayout.LayoutParams(-1,0,1));
  view=new MapView(a);mapArea.addView(view,new FrameLayout.LayoutParams(-1,-1));
  View pin=new View(a){final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);@Override protected void onDraw(Canvas c){float x=getWidth()/2f,y=getHeight()/2f,r=dp(12);paint.setColor(0x33777777);c.drawOval(x-dp(5),y-dp(2),x+dp(5),y+dp(2),paint);paint.setColor(BLUE);Path p=new Path();p.moveTo(x,y);p.cubicTo(x-r,y-dp(15),x-r,y-dp(21),x-r,y-dp(25));p.arcTo(new RectF(x-r,y-dp(37),x+r,y-dp(13)),180,180,false);p.cubicTo(x+r,y-dp(19),x+r,y-dp(15),x,y);p.close();c.drawPath(p,paint);paint.setColor(Color.WHITE);c.drawCircle(x,y-dp(25),dp(4),paint);}};
  pin.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);mapArea.addView(pin,new FrameLayout.LayoutParams(-1,-1)); // pin tip is at the camera target
  Button current=button("◎",BLUE,Color.WHITE);current.setTextSize(24);current.setContentDescription("현재 위치");FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.BOTTOM|Gravity.RIGHT);cp.setMargins(0,0,dp(12),dp(24));mapArea.addView(current,cp);current.setOnClickListener(v->requestGps());
  LinearLayout footer=new LinearLayout(a);footer.setOrientation(LinearLayout.VERTICAL);footer.setPadding(dp(16),dp(10),dp(16),dp(12));footer.setBackgroundColor(Color.WHITE);
  hint=text("현재 위치 확인 중…",12,0xff71828b);footer.addView(hint);
  address=text("위치 확인 중…",15,0xff263743);address.setMinHeight(dp(44));address.setMaxLines(3);footer.addView(address,new LinearLayout.LayoutParams(-1,-2));
  confirm=button("이 위치로 설정",BLUE,0xffd5e7ef);confirm.setEnabled(false);confirm.setOnClickListener(v->select());footer.addView(confirm,new LinearLayout.LayoutParams(-1,dp(44)));content.addView(footer,new LinearLayout.LayoutParams(-1,-2));
  final MapView thisView=view;
  view.onCreate(null);if(started)view.onStart();if(resumed)view.onResume();
  view.getMapAsync(g->{if(view!=thisView)return;map=g;g.getUiSettings().setMapToolbarEnabled(false);g.getUiSettings().setCompassEnabled(false);g.getUiSettings().setTiltGesturesEnabled(false);g.getUiSettings().setRotateGesturesEnabled(false);
   g.setOnCameraMoveStartedListener(reason->{if(reason==GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE){userMoved=true;hasPoint=true;hint.setText("지도를 움직여 위치를 선택하세요.");}moving=true;selectedAddress="";confirm.setEnabled(false);address.setText("위치 확인 중…");invalidateLookup();});
   g.setOnCameraIdleListener(()->{if(!active()||map!=g)return;moving=false;if(hasPoint)updateTarget(g.getCameraPosition().target);});
   if(pendingGps!=null)center(pendingGps);else if(target!=null)center(target);else g.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(36.5,127.8),6));
  });
  requestGps();
 }
 private void requestGps(){if(!active())return;userMoved=false;gpsRequest=request+"-"+(++gpsSerial);hint.setText("현재 위치 확인 중…");a.locate(gpsRequest);}
 void gps(String id,double lat,double lon){if(!active()||!gpsRequest.equals(id)||userMoved||!a.validCoords(lat,lon))return;pendingGps=new LatLng(lat,lon);hasPoint=true;hint.setText("지도를 움직여 위치를 선택하세요.");if(map!=null)center(pendingGps);}
 void gpsFailed(String id){if(!active()||!gpsRequest.equals(id)||userMoved)return;hint.setText("현재 위치를 확인할 수 없습니다. 지도를 이동해 선택하세요.");}
 private void center(LatLng point){if(map==null)return;hasPoint=true;target=point;map.moveCamera(CameraUpdateFactory.newLatLngZoom(point,16));updateTarget(point);}
 private void invalidateLookup(){geoSerial++;if(debounce!=null)handler.removeCallbacks(debounce);if(lookup!=null)lookup.cancel(true);}
 private void updateTarget(LatLng point){
  target=point;moving=false;invalidateLookup();int token=geoSerial;selectedAddress="";confirm.setEnabled(false);address.setText("주소 확인 중…");
  String fallback=String.format(Locale.US,"%.5f, %.5f",point.latitude,point.longitude);
  debounce=()->{if(!active()||token!=geoSerial)return;lookup=geocoder.submit(()->{String resolved=a.address(point.latitude,point.longitude);handler.post(()->{if(!active()||token!=geoSerial)return;selectedAddress=resolved;address.setText(resolved.isEmpty()?fallback:resolved);confirm.setEnabled(true);});});};
  handler.postDelayed(debounce,350);
  handler.postDelayed(()->{if(active()&&token==geoSerial&&!moving&&!confirm.isEnabled()){address.setText(fallback);confirm.setEnabled(true);}},5000);
 }
 private void select(){if(!active()||!hasPoint||moving||target==null||!confirm.isEnabled())return;String id=request,place=selectedAddress;LatLng p=target;close();a.js("locationPickerSelected("+JSONObject.quote(id)+","+p.latitude+","+p.longitude+","+JSONObject.quote(place)+")");}
 void cancel(){if(!active())return;String id=request;close();a.js("locationPickerCancelled("+JSONObject.quote(id)+")");}
 private void close(){invalidateLookup();request="";gpsRequest="";if(view!=null){if(resumed)view.onPause();if(started)view.onStop();view.onDestroy();}view=null;map=null;if(pane!=null)root.removeView(pane);pane=null;target=null;pendingGps=null;}
}
