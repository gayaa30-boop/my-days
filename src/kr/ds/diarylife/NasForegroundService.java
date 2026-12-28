package kr.ds.diarylife;

import android.app.*;
import android.content.*;
import android.os.*;
import android.content.pm.ServiceInfo;

public final class NasForegroundService extends Service {
 static final String CHANNEL="mydays-backup";
 static final int ID=16239;
 private Thread worker;
 private PowerManager.WakeLock wake;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private NotificationManager manager;
 private boolean finished=false;
 private Notification notice(String status,boolean ongoing){
  Intent open=new Intent(this,MainActivity.class);
  PendingIntent pi=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_launcher).setContentTitle("my days NAS 백업").setContentText(status).setContentIntent(pi).setOngoing(ongoing).setOnlyAlertOnce(true).setProgress(ongoing?100:0,ongoing?NasBackup.progress:0,false).build();
 }
 private final Runnable tick=new Runnable(){public void run(){if(finished)return;manager.notify(ID,notice(NasBackup.prefs(NasForegroundService.this).getString("message","백업 준비 중"),true));handler.postDelayed(this,1500);}};
 @Override public void onCreate(){super.onCreate();manager=getSystemService(NotificationManager.class);manager.createNotificationChannel(new NotificationChannel(CHANNEL,"NAS 백업",NotificationManager.IMPORTANCE_LOW));}
 @Override public int onStartCommand(Intent i,int flags,int startId){
  if(worker!=null)return START_NOT_STICKY;
  if(Build.VERSION.SDK_INT>=29)startForeground(ID,notice("백업 준비 중",true),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);else startForeground(ID,notice("백업 준비 중",true));
  wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"mydays:backup");wake.acquire(6*60*60*1000L);
  handler.post(tick);
  worker=new Thread(()->{boolean ok=false;for(int attempt=0;attempt<3&&!Thread.currentThread().isInterrupted();attempt++){
    if(attempt>0){NasBackup.message(this,"연결 대기 · 다시 시도 "+attempt+"/2");try{Thread.sleep(attempt*15000L);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}}
    if(NasBackup.run(this,true)){ok=true;break;}
   }
   final boolean success=ok;handler.post(()->{if(finished)return;finished=true;handler.removeCallbacks(tick);stopForeground(STOP_FOREGROUND_REMOVE);manager.notify(ID+1,notice(success?"백업 완료":NasBackup.prefs(this).getString("message","백업 중단"),false));stopSelf();});
  });worker.start();return START_NOT_STICKY;
 }
 @Override public void onTimeout(int startId,int fgsType){NasBackup.message(this,"시스템 백업 시간 한도 초과 · 다시 실행하세요.");stopSelf();}
 @Override public void onDestroy(){finished=true;handler.removeCallbacks(tick);if(worker!=null)worker.interrupt();if(NasBackup.activeCall!=null)NasBackup.activeCall.cancel();if(wake!=null&&wake.isHeld())wake.release();super.onDestroy();}
 @Override public IBinder onBind(Intent i){return null;}
}
