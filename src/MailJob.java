package io.github.donghfu.checkin;

import android.app.job.*;
import android.content.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MailJob extends JobService {
    private static final ExecutorService workers=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<JobParameters> running=new HashSet<>();
    private static void delivery(Context c,PersistableBundle data,String text){
        SharedPreferences p=data.containsKey("query")?QqListener.prefs(c):MailStore.prefs(c);
        p.edit().putString("delivery",
            String.format(Locale.CHINA,"%1$tm/%1$td %1$tR  %2$s",Calendar.getInstance(),text)).apply();
    }
    // Extras contain only a local result, never the account, authorization code or page text.
    static void enqueue(Context c,int direction,Mail.Outcome outcome,String detail){
        SharedPreferences p=MailStore.prefs(c);
        if(!p.getBoolean("enabled",false) || direction==0 || outcome==Mail.Outcome.TEST)return;
        PersistableBundle data=new PersistableBundle();
        data.putString("revision",p.getString("revision",""));
        data.putString("result",outcome.name());
        data.putString("reason",detail);
        data.putInt("direction",direction);
        data.putLong("at",System.currentTimeMillis());
        submit(c,data);
    }
    static void query(Context c,String command,long now){
        SharedPreferences p=MailStore.prefs(c);
        PersistableBundle data=new PersistableBundle();
        data.putString("revision",p.getString("revision",""));
        data.putString("session",QqListener.prefs(c).getString("session",""));
        data.putString("query",command);
        data.putString("report",QueryReport.render(c,command));
        data.putLong("at",now);
        submit(c,data);
    }
    private static void submit(Context c,PersistableBundle data){
        SharedPreferences p=MailStore.prefs(c);
        try{
            int id=p.getInt("seq",0)+1;
            p.edit().putInt("seq",id).apply();
            JobInfo job=new JobInfo.Builder(id,new ComponentName(c,MailJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExtras(data).build();
            if(c.getSystemService(JobScheduler.class).schedule(job)==JobScheduler.RESULT_SUCCESS){
                delivery(c,data,"通知等待联网或系统调度");return;
            }
        }catch(RuntimeException ignored){}
        delivery(c,data,"无法安排邮件通知");
    }
    private boolean current(PersistableBundle b){
        SharedPreferences p=MailStore.prefs(this);
        if(!b.getString("revision").equals(p.getString("revision","")))return false;
        if(!b.containsKey("query"))return p.getBoolean("enabled",false);
        return QqListener.enabled(this) && b.getString("session").equals(QqListener.prefs(this).getString("session",""));
    }
    @Override public boolean onStartJob(JobParameters params){
        PersistableBundle b=params.getExtras();
        if(!current(b))return false;
        if(System.currentTimeMillis()-b.getLong("at")>(b.containsKey("query")?600000L:86400000L)){
            delivery(this,b,"通知已过期，未发信");return false;
        }
        running.add(params);
        workers.execute(()->{
            String result;
            try{
                Mail.Account a=MailStore.read(this);
                Mail.Notice note=b.containsKey("query")?
                    new Mail.Notice(b.getString("query"),b.getString("report"),b.getLong("at")):
                    new Mail.Notice(Mail.Outcome.valueOf(b.getString("result")),b.getInt("direction"),
                    b.getString("reason"),b.getLong("at"));
                result=current(b)?Mail.send(a,note):"配置已更改";
            }catch(Exception e){result="请重新保存邮箱配置";}
            final String status=result;
            main.post(()->{
                if(!running.remove(params))return;
                if(current(b))delivery(this,b,status);
                jobFinished(params,false);
            });
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        running.remove(params);
        if(current(params.getExtras()))delivery(this,params.getExtras(),"邮件任务中断，请核对收件箱");
        return false; // Delivery may already have occurred. Do not send twice.
    }
}
