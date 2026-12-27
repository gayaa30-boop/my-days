package kr.ds.diarylife;
import android.app.job.*;
import java.util.concurrent.ConcurrentHashMap;
public final class NasJobService extends JobService {
 private final ConcurrentHashMap<Integer,Thread> workers=new ConcurrentHashMap<>();
 @Override public boolean onStartJob(JobParameters p){Thread worker=new Thread(()->{boolean ok=NasBackup.run(this);workers.remove(p.getJobId());if(!Thread.currentThread().isInterrupted())jobFinished(p,!ok);});workers.put(p.getJobId(),worker);worker.start();return true;}
 @Override public boolean onStopJob(JobParameters p){Thread t=workers.remove(p.getJobId());if(t!=null)t.interrupt();return true;}
}
