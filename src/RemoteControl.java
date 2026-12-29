package io.github.donghfu.checkin;

import android.content.*;
import android.os.PowerManager;
import java.util.Calendar;

final class RemoteControl {
    static boolean allowed(Context c,String session){
        SharedPreferences q=QqListener.prefs(c);
        return QqListener.enabled(c) && session.equals(q.getString("session","")) && q.getBoolean("actions",false);
    }
    static boolean current(Context c,Punch run){
        return allowed(c,run.session) && Schedule.prefs(c).getBoolean("armed",false) &&
            Schedule.todayAllowed(c) && CalendarPlan.key(run.planned).equals(CalendarPlan.key(System.currentTimeMillis()));
    }
    // Called on the main thread with an accepted, bound, fresh notification.
    static void run(Context c,String command,long now){
        String session=QqListener.prefs(c).getString("session","");
        SharedPreferences p=Schedule.prefs(c);
        int[] times=new int[4];
        boolean pair=true;
        for(int i=0;i<4;i++){
            boolean expected=i==0||i==3;
            if(p.getBoolean("use"+i,expected)!=expected)pair=false;
            times[i]=p.getInt("t"+i,Schedule.DEFAULTS[i]);
        }
        String response;
        if(!allowed(c,session))response="请在助手的 QQ 设置中允许重试打卡和调整时间";
        else if(!pair)response="仅支持每天上午上班、下午下班两个时段，请在手机检查计划";
        else if(QqReply.busy() || WakeActivity.busy() || StatsSync.active!=null || (CheckService.live!=null && CheckService.live.busy()))
            response="已有任务正在运行，本次未执行，请稍后重发";
        else if(Remote.edit(command))response=change(c,command,times);
        else if(!p.getBoolean("armed",false))response="自动打卡已停止，未执行重试";
        else if(!Schedule.todayAllowed(c))response="今天无计划或已设为不打卡，未操作";
        else{
            Calendar t=Calendar.getInstance();
            int slot=Remote.slot(command,t.get(Calendar.HOUR_OF_DAY)*60+t.get(Calendar.MINUTE),times[0],times[3]);
            if(slot<0)response="今日还没有到点的时段，请明确指定上班或下班";
            else if(now-p.getLong("remoteClick"+slot,0)<RetryPolicy.CLICK_GAP)
                response="刚刚已提交过该时段，请先发送「结果」核对";
            else{
                Punch retry=new Punch(slot,now,command,session,!c.getSystemService(PowerManager.class).isInteractive());
                StatsSync.precheck(c,retry);
                return;
            }
        }
        Schedule.status(c,response);
        MailJob.query(c,command,now,response);
    }
    private static String change(Context c,String cmd,int[] before){
        int[] after=Remote.changes(cmd,before);
        if(after==null)return "时间未修改，上班时间必须早于下班时间";
        SharedPreferences p=Schedule.prefs(c);
        boolean armed=p.getBoolean("armed",false);
        if(armed && !Schedule.allowed(c))return "精确闹钟未授权，时间未修改";
        save(c,after);
        android.util.Log.i("CheckinQuery","已重新安排计划，闹钟登记 "+registered(p));
        if(!armed)return "已保存新时间，自动打卡仍处于停止状态";
        if(!registered(p)){
            save(c,before);
            return registered(p)?"新闹钟登记失败，已恢复原计划":"已恢复原时间，闹钟登记异常，请在手机检查";
        }
        return "新时间已生效，已重排闹钟。已过的时间不会补打。";
    }
    private static boolean registered(SharedPreferences p){
        return p.getLong("due0",0)>0 && p.getLong("due3",0)>0;
    }
    private static void save(Context c,int[] times){
        Schedule.prefs(c).edit().putInt("t0",times[0]).putInt("t3",times[3]).apply();
        Schedule.plan(c);
    }
}
