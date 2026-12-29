package io.github.donghfu.checkin;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.*;

/** Independent one-shot alarms. Never overwrite the next regular occurrence. */
final class RetryAlarm {
    static final String ACTION="io.github.donghfu.checkin.RETRY";
    private static String key(int slot){return "retryDue"+slot;}
    private static Intent intent(Context c){return new Intent(c,Schedule.class).setAction(ACTION);}

    static void cancelAll(Context c){
        SharedPreferences p=Schedule.prefs(c);
        for(int slot=0;slot<Schedule.NAMES.length;slot++){
            if(!p.contains(key(slot)))continue;
            p.edit().remove(key(slot)).apply();
            PendingIntent pi=PendingIntent.getBroadcast(c,slot,intent(c),
                    PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
            if(pi!=null){c.getSystemService(AlarmManager.class).cancel(pi);pi.cancel();}
        }
    }

    static boolean enabled(Context c,Punch run){
        SharedPreferences p=Schedule.prefs(c);
        return p.getBoolean("armed",false) && p.getBoolean("use"+run.slot,run.slot==0 || run.slot==3)
            && p.getLong("handled"+run.slot,0)==run.planned && Schedule.todayAllowed(c)
            && CalendarPlan.key(run.planned).equals(CalendarPlan.key(System.currentTimeMillis()));
    }

    static boolean enqueue(Context c,Punch run,String reason){
        if(run==null || run.remote() || run.retry>=RetryPolicy.MAX || !enabled(c,run) || !Schedule.allowed(c))return false;
        SharedPreferences p=Schedule.prefs(c);
        int slot=run.slot;
        long lastClick=p.getLong("remoteClick"+slot,0);
        long due=RetryPolicy.next(run,System.currentTimeMillis(),lastClick,p.getLong("next",0));
        if(due==0)return false;
        Intent job=intent(c).putExtra("slot",slot).putExtra("planned",run.planned)
            .putExtra("received",run.received).putExtra("retry",run.retry+1)
            .putExtra("due",due).putExtra("clicked",run.clicked);
        try{
            PendingIntent call=PendingIntent.getBroadcast(c,slot,job,
                    PendingIntent.FLAG_CANCEL_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            Schedule.setClock(c,c.getSystemService(AlarmManager.class),due,call);
        }catch(RuntimeException e){
            android.util.Log.w("CheckinAlarm","重试闹钟登记失败");
            return false;
        }
        p.edit().putLong(key(slot),due).apply();
        String msg=reason+"，"+Punch.clock(due)+" 自动重试 "+(run.retry+1)+"/"+RetryPolicy.MAX;
        Schedule.status(c,msg);
        QueryReport.record(c,run,run.details("UNKNOWN",msg));
        android.util.Log.i("CheckinAlarm",Schedule.NAMES[slot]+" 已安排自动重试 "+(run.retry+1)+"，"+Punch.clock(due));
        return true;
    }

    static void receive(Context c,Intent job,long now){
        SharedPreferences p=Schedule.prefs(c);
        int slot=job.getIntExtra("slot",-1),retry=job.getIntExtra("retry",0);
        long planned=job.getLongExtra("planned",0),due=job.getLongExtra("due",0);
        if(slot<0 || slot>=Schedule.NAMES.length || !RetryPolicy.current(retry,p.getLong(key(slot),0),
                due,planned,p.getLong("handled"+slot,0),p.getBoolean("armed",false)))return;
        p.edit().remove(key(slot)).apply();
        Punch run=new Punch(slot,planned);
        run.retry=retry;
        run.received=job.getLongExtra("received",0);
        run.clicked=job.getLongExtra("clicked",0);
        if(!enabled(c,run) || !RetryPolicy.onTime(planned,due,now)){
            Schedule.result(c,run,Mail.Outcome.UNKNOWN,"重试已过期，未操作");return;
        }
        android.util.Log.i("CheckinAlarm",Schedule.NAMES[slot]+" 自动重试 "+retry+"/"+RetryPolicy.MAX);
        StatsSync.precheck(c,run);
    }
}
