package io.github.donghfu.checkin;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.*;
import android.os.Build;
import java.util.Calendar;
import java.util.Set;
import java.util.TreeSet;
import java.util.Collections;
import java.util.Locale;

public class Schedule extends BroadcastReceiver {
    static final String[] NAMES={"上午上班","上午下班","下午上班","下午下班"};
    static final int[] DEFAULTS={540,720,810,1080};
    private static final String TRIAL="io.github.donghfu.checkin.TEST_WAKE";
    static final String FIRE="io.github.donghfu.checkin.SLOT";
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("local",Context.MODE_PRIVATE);
    }
    static void status(Context c,String msg) {
        prefs(c).edit().putString("last",String.format(Locale.CHINA,"%1$tm/%1$td %1$tR  %2$s",Calendar.getInstance(),msg)).apply();
    }
    static void result(Context c,Punch run,Mail.Outcome outcome,String msg){
        result(c,run,outcome,msg,false);
    }
    static void result(Context c,Punch run,Mail.Outcome outcome,String msg,boolean restore){
        if(run!=null && run.remote()){
            CheckService service=CheckService.live;
            boolean sleep=run.restore || prefs(c).getBoolean("sleepStats",false) ||
                (outcome==Mail.Outcome.SUCCESS && prefs(c).getBoolean("sleepAfter",false));
            status(c,msg);
            String detail=run.details(outcome.name(),msg);
            QueryReport.record(c,run,detail);
            if(QqListener.enabled(c) && run.session.equals(QqListener.prefs(c).getString("session","")) &&
                MailJob.query(c,run.command,run.planned,NAMES[run.slot]+" · "+detail,sleep))return;
            if(sleep && service!=null && !service.locked() && service.wecomForeground())service.restoreScreen();
            return;
        }
        status(c,msg);
        if(run!=null && prefs(c).getBoolean("armed",false) && todayAllowed(c)){
            String detail=run.details(outcome.name(),msg);
            QueryReport.record(c,run,detail);
            try{MailJob.enqueue(c,run.direction,outcome,detail);}
            catch(RuntimeException e){android.util.Log.w("CheckinQuery","定时邮件未能加入队列");}
            if(QqReply.scheduled(c,run,outcome,msg,restore))return;
        }
        CheckService service=CheckService.live;
        if(restore && service!=null && !service.locked() && service.wecomForeground())service.restoreScreen();
    }
    static void failed(Context c,Punch run,String msg){
        recover(c,run,Mail.Outcome.FAILED,msg,false);
    }
    static void recover(Context c,Punch run,Mail.Outcome outcome,String msg,boolean restore){
        if(RetryAlarm.enqueue(c,run,msg)){
            CheckService s=CheckService.live;
            if(s!=null && !s.busy() && StatsSync.active==null && !WakeActivity.busy() &&
                    !QqReply.busy() && !s.locked() && s.wecomForeground())s.restoreScreen();
            return;
        }
        result(c,run,outcome,msg,restore);
    }
    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
    static Set<String> excluded(Context c){
        TreeSet<String> copy=new TreeSet<>(prefs(c).getStringSet("excluded",Collections.emptySet()));
        copy.headSet(CalendarPlan.key(System.currentTimeMillis())).clear();
        return copy;
    }
    static boolean todayAllowed(Context c){
        return CalendarPlan.eligible(Calendar.getInstance(),prefs(c).getInt("days",31),excluded(c));
    }
    static void changeDate(Context c,String day,boolean skip){
        Set<String> dates=excluded(c);
        if(skip) dates.add(day); else dates.remove(day);
        prefs(c).edit().putStringSet("excluded",dates).apply();
        if(skip && day.equals(CalendarPlan.key(System.currentTimeMillis()))){
            RetryAlarm.cancelAll(c);
            StatsSync.cancelScheduled();
            WakeActivity.cancel();
            CheckService.liveStop();
        }
        plan(c,-1);
    }
    static synchronized String control(Context c,boolean enable){
        SharedPreferences p=prefs(c);
        boolean active=p.getBoolean("armed",false);
        if(!enable){
            if(active){
                p.edit().putBoolean("armed",false).putBoolean("approved",true).apply();
                StatsSync.cancelScheduled();
                WakeActivity.cancel();
                CheckService.liveStop();
            }
            plan(c);
            return "自动打卡已停止，保留原时间。已提交的操作无法撤回。";
        }
        if(active)return "自动打卡已开启，未重复启动";
        if(p.getLong("trial",0)>System.currentTimeMillis() || WakeActivity.busy())
            return "无法启动，请先结束唤醒测试";
        if(CheckService.live==null)return "无法启动，无障碍服务未连接";
        if(CheckService.live.busy())return "无法启动，请先结束只读检查";
        if(!allowed(c))return "无法启动，请授权闹钟与提醒";
        Set<Integer> times=new TreeSet<>();
        for(int i=0;i<4;i++)if(p.getBoolean("use"+i,i==0||i==3)){
            int minute=p.getInt("t"+i,DEFAULTS[i]);
            if(minute<0 || minute>=1440 || !times.add(minute))return "无法启动，请检查重复或无效时间";
        }
        if(times.isEmpty() || (p.getInt("days",31)&127)==0)return "无法启动，请先选择星期和时段";
        p.edit().putBoolean("armed",true).apply();
        plan(c);
        for(int i=0;i<4;i++)if(p.getBoolean("use"+i,i==0||i==3) && p.getLong("due"+i,0)==0){
            p.edit().putBoolean("armed",false).apply();
            plan(c);
            return "启动失败，系统未登记全部闹钟";
        }
        p.edit().putBoolean("approved",true).apply();
        return "自动打卡已启动，仅按未来时段执行";
    }
    static void setClock(Context c,AlarmManager am,long at,PendingIntent call){
        // Tapping the system's next-alarm indicator must only show settings.
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent show=PendingIntent.getActivity(c,0,open,PendingIntent.FLAG_IMMUTABLE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(at,show),call);
    }
    static void plan(Context c) {RetryAlarm.cancelAll(c);plan(c,-1);}
    private static synchronized void plan(Context c,int fired) {
        AlarmManager am=c.getSystemService(AlarmManager.class);
        SharedPreferences p=prefs(c);
        boolean armed=p.getBoolean("armed",false);
        Set<String> dates=excluded(c);
        long earliest=0,now=System.currentTimeMillis();
        for(int i=0;i<4;i++) {
            // Leave other slots intact, including broadcasts already queued for delivery.
            if(fired>=0 && i!=fired){
                long due=p.getLong("due"+i,0);
                if(due>0 && (earliest==0 || due<earliest))earliest=due;
                continue;
            }
            long at=armed && allowed(c) && p.getBoolean("use"+i,i==0||i==3)
                ? CalendarPlan.next(now,p.getInt("t"+i,DEFAULTS[i]),p.getInt("days",31),dates) : 0;
            if(at>0 && at==p.getLong("handled"+i,0))
                at=CalendarPlan.next(at,p.getInt("t"+i,DEFAULTS[i]),p.getInt("days",31),dates);
            Intent job=new Intent(c,Schedule.class).setAction(FIRE).putExtra("slot",i).putExtra("at",at);
            PendingIntent call=PendingIntent.getBroadcast(c,i,job,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            am.cancel(call);
            if(at>0) {
                try {
                    setClock(c,am,at,call);
                    earliest=earliest==0?at:Math.min(earliest,at);
                } catch(SecurityException e) {at=0;}
            }
            p.edit().putLong("due"+i,at).apply();
        }
        p.edit().putLong("next",earliest).apply();
    }
    static void testWake(Context c) {
        SharedPreferences p=prefs(c);
        if(p.getBoolean("armed",false) || WakeActivity.busy())return;
        if(!allowed(c)){status(c,"请先允许闹钟与提醒");return;}
        if(CheckService.live==null){status(c,"请先连接无障碍服务");return;}
        if(CheckService.live.busy()){status(c,"请先结束只读检查");return;}
        long previous=p.getLong("trial",0);
        boolean cancel=previous>System.currentTimeMillis();
        long at=cancel?0:System.currentTimeMillis()+15000;
        Intent task=new Intent(c,Schedule.class).setAction(TRIAL).putExtra("at",at);
        PendingIntent pi=PendingIntent.getBroadcast(c,100,task,
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am=c.getSystemService(AlarmManager.class);
        am.cancel(pi);
        if(!cancel){
            try{setClock(c,am,at,pi);}
            catch(SecurityException e){status(c,"未获精确闹钟权限");return;}
        }
        p.edit().putLong("trial",at).apply();
        status(c,cancel?"已取消测试":"请现在按电源键息屏，15 秒后只测试唤醒");
    }
    @Override public void onReceive(Context c,Intent intent) {
        long received=System.currentTimeMillis();
        if(RetryAlarm.ACTION.equals(intent.getAction())){RetryAlarm.receive(c,intent,received);return;}
        SharedPreferences p=prefs(c);
        if(TRIAL.equals(intent.getAction())){
            long at=intent.getLongExtra("at",0);
            if(at<=0 || p.getLong("trial",0)!=at)return;
            p.edit().remove("trial").apply();
            long age=System.currentTimeMillis()-at;
            if(!p.getBoolean("armed",false) && age>=0 && age<30000)
                WakeActivity.start(c,null);
            else status(c,"唤醒测试已过期");
            return;
        }
        if(!FIRE.equals(intent.getAction())) {p.edit().remove("trial").apply();plan(c);return;}
        int slot=intent.getIntExtra("slot",-1);
        long at=intent.getLongExtra("at",0);
        if(slot<0 || slot>=NAMES.length || !CalendarPlan.currentAlarm(at,p.getLong("due"+slot,0),
                p.getLong("handled"+slot,0),p.getBoolean("armed",false)))return;
        if(received<at){plan(c,slot);return;}
        Punch run=new Punch(slot,at);
        run.received=received;
        android.util.Log.i("CheckinAlarm",NAMES[slot]+" 计划 "+Punch.clock(at)+run.timing());
        p.edit().putLong("handled"+slot,at).apply();
        plan(c,slot);
        if(!todayAllowed(c) || !CalendarPlan.key(at).equals(CalendarPlan.key(received)))
            result(c,run,Mail.Outcome.FAILED,"日期已变化或当天无计划，已跳过");
        else if(!CalendarPlan.inWindow(at,received))
            result(c,run,Mail.Outcome.FAILED,"闹钟延迟超过 "+CalendarPlan.GRACE_MINUTES+" 分钟，已跳过");
        else if(p.getLong("remoteClick"+slot,0)>=at)
            result(c,run,Mail.Outcome.UNKNOWN,"此时段已提交过，未重复点击，请核对企微统计");
        else WakeActivity.start(c,run);
    }
}
