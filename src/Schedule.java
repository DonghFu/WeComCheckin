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
    static void result(Context c,int direction,Mail.Outcome outcome,String msg){
        status(c,msg);
        if(direction!=0 && prefs(c).getBoolean("armed",false) && todayAllowed(c)){
            QueryReport.record(c,direction,outcome,msg);
            MailJob.enqueue(c,direction,outcome,msg);
        }
    }
    static void failed(Context c,int direction,String msg){
        result(c,direction,Mail.Outcome.FAILED,msg);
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
            WakeActivity.cancel();
            CheckService.liveStop();
        }
        plan(c);
    }
    static synchronized void plan(Context c) {
        AlarmManager am=c.getSystemService(AlarmManager.class);
        SharedPreferences p=prefs(c);
        boolean armed=p.getBoolean("armed",false);
        Set<String> dates=excluded(c);
        long earliest=0,now=System.currentTimeMillis();
        for(int i=0;i<4;i++) {
            long at=armed && allowed(c) && p.getBoolean("use"+i,i==0||i==3)
                ? CalendarPlan.next(now,p.getInt("t"+i,DEFAULTS[i]),p.getInt("days",31),dates) : 0;
            Intent job=new Intent(c,Schedule.class).setAction(FIRE).putExtra("slot",i).putExtra("at",at);
            PendingIntent call=PendingIntent.getBroadcast(c,i,job,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            am.cancel(call);
            if(at>0) {
                try {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,call);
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
            try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);}
            catch(SecurityException e){status(c,"未获精确闹钟权限");return;}
        }
        p.edit().putLong("trial",at).apply();
        status(c,cancel?"已取消测试":"请现在按电源键息屏，15 秒后只测试唤醒");
    }
    @Override public void onReceive(Context c,Intent intent) {
        SharedPreferences p=prefs(c);
        if(TRIAL.equals(intent.getAction())){
            long at=intent.getLongExtra("at",0);
            if(at<=0 || p.getLong("trial",0)!=at)return;
            p.edit().remove("trial").apply();
            long age=System.currentTimeMillis()-at;
            if(!p.getBoolean("armed",false) && age>=0 && age<30000)
                WakeActivity.start(c,0,true);
            else status(c,"唤醒测试已过期");
            return;
        }
        if(!FIRE.equals(intent.getAction())) {p.edit().remove("trial").apply();plan(c);return;}
        int slot=intent.getIntExtra("slot",-1);
        long at=intent.getLongExtra("at",0);
        if(slot<0 || slot>3 || at<=0 || !p.getBoolean("armed",false) || p.getLong("due"+slot,0)!=at) return;
        long age=System.currentTimeMillis()-at;
        if(age>=0 && age<120000 && todayAllowed(c) && CalendarPlan.key(at).equals(CalendarPlan.key(System.currentTimeMillis()))) WakeActivity.start(c,slot%2+1,false);
        else failed(c,slot%2+1,"任务已过期，已跳过");
        plan(c);
    }
}
