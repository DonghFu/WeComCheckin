package io.github.donghfu.checkin;

import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.util.Log;

/** Separate read-only navigation. No interaction with a punch or update button. */
final class StatsSync {
    static StatsSync active;
    private final Context context;
    private final String query,session,date;
    private final long started=System.currentTimeMillis();
    private final Punch task;
    private final boolean before;
    private final boolean restore;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable poll=this::check;
    private final long deadline=SystemClock.elapsedRealtime()+26000;
    private WeComLaunch pendingLaunch;
    private boolean seen,tabSent,daySent,workSent,entrySent,expandSent;
    private long selected,received;
    private int scrolls;
    private String sample="",hint="未找到企业微信";
    private StatsSync(Context c,String cmd,Punch run,boolean precheck){
        before=precheck;
        context=c.getApplicationContext();
        query=cmd;task=run;
        date=CalendarPlan.key(started);
        session=QqListener.prefs(c).getString("session","");
        restore=!c.getSystemService(PowerManager.class).isInteractive();
    }
    static void request(Context c,String cmd){
        request(c,cmd,System.currentTimeMillis());
    }
    static void request(Context c,String cmd,long at){
        StatsSync sync=new StatsSync(c,cmd,null,false);
        sync.received=at;
        start(c,sync);
    }
    static void precheck(Context c,Punch retry){
        start(c,new StatsSync(c,null,retry,true));
    }
    static void cancelScheduled(){
        StatsSync running=active;
        if(running!=null && running.task!=null && !running.task.remote()){
            active=null;
            running.handler.removeCallbacks(running.poll);
        }
    }
    private static void start(Context c,StatsSync sync){
        CheckService s=CheckService.live;
        long next=Schedule.prefs(c).getLong("next",0);
        if(s==null){sync.reject("无障碍服务未连接");return;}
        if(active!=null || QqReply.busy() || WakeActivity.busy() || s.busy() ||
                (next>0 && Math.abs(next-sync.started)<(sync.before?RetryPolicy.NEXT_GUARD:60000))){
            sync.reject("有其他任务或即将到达打卡时间");return;
        }
        active=sync;
        Schedule.status(c,"正在只读刷新企微统计");
        WakeActivity.forStats(c,sync);
    }
    private void reject(String why){
        if(before && task.automaticRetry())Schedule.failed(context,task,why+"，未执行本次重试");
        else if(before)MailJob.query(context,task.command,task.planned,why+"，未重试");
        else reply(why,false);
    }
    static void afterPunch(CheckService s,Punch run){
        s.stop();
        StatsSync sync=new StatsSync(s,null,run,false);
        active=sync;
        Schedule.status(s,"正在核对企微统计");
        sync.open();
    }
    void open(){
        if(active!=this)return;
        CheckService s=CheckService.live;
        if(s==null || s.locked()){fail("无法唤醒或服务未连接");return;}
        if(task==null || before){
            try{pendingLaunch=WeComLaunch.open(s,before && task.automaticRetry());}
            catch(ActivityNotFoundException e){fail("找不到企业微信启动入口");return;}
            catch(RuntimeException e){fail("无法打开企业微信");return;}
        }
        handler.postDelayed(poll,650);
    }
    private void check(){
        if(active!=this)return;
        CheckService s=CheckService.live;
        if(s==null || s.locked()){fail("无障碍服务断开或屏幕已锁定");return;}
        long now=SystemClock.elapsedRealtime();
        if(now>deadline){fail(hint);return;}
        if(!date.equals(CalendarPlan.key(System.currentTimeMillis()))){fail("日期已变化");return;}
        try{
            AccessibilityNodeInfo root=s.getRootInActiveWindow();
            if(root!=null && Rules.PKG.contentEquals(String.valueOf(root.getPackageName()))){
                WeComPage page=WeComPage.read(root);
                if(task!=null && page.verification && !page.home()){stop("需要本人验证，已停止");return;}
                if(pendingLaunch!=null && !page.home()){
                    hint=WeComLaunch.WAITING;
                }else{
                    pendingLaunch=null;
                    seen=true;
                    read(page,now);
                }
            }else if(pendingLaunch!=null){
                pendingLaunch.missing(s);
            }else if(seen && root!=null){seen=false;fail("已离开企业微信");return;}
        }catch(RuntimeException e){fail("无法读取统计页面");return;}
        if(active==this)handler.postDelayed(poll,650);
    }
    private void read(WeComPage p,long now){
        DailyStats d=p.stats;
        if(d.daily){
            hint="未确认今日日期或统计明细";
            if(d.collapsed){
                hint="未能展开企微日历";
                if(!expandSent && d.canExpand())expandSent=WeComPage.click(d.expand);
                return;
            }
            if(d.today==null || !d.sunday || !d.monthMatches){
                if(d.dayTab!=null && !daySent){daySent=WeComPage.click(d.dayTab);}
                return;
            }
            if(selected==0){
                if(!WeComPage.click(d.today)){fail("无法选中今天");return;}
                selected=now;return;
            }
            if(now-selected<1500 || !d.valid()){sample="";return;}
            String result=d.summary();
            if(!result.equals(sample)){sample=result;return;}
            if(task!=null && d.forSlot(task.slot).actual.isEmpty() && now-selected<5500)return;
            finish(d,"");return;
        }
        if(selected!=0){fail("已离开统计页");return;}
        if(p.attendance){
            hint="未找到统计标签";
            if(!tabSent && p.statsTab!=null)tabSent=WeComPage.click(p.statsTab);
        }else if((task==null || before) && (p.messages || p.canSwitchToWork())){
            hint="未找到工作台";
            if(!workSent)workSent=WeComPage.click(p.workTab);
        }else if((task==null || before) && p.workbench){
            hint="未找到工作台中的打卡入口";
            if(!entrySent && p.entry!=null)entrySent=WeComPage.click(p.entry);
            else if(!entrySent && p.scroller!=null && scrolls++<4)
                p.scroller.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        }else hint="请检查企微登录状态和当前页面";
    }
    void fail(String message){finish(null,message);}
    void stop(String message){
        if(active!=this)return;
        if(task==null){fail(message);return;}
        handler.removeCallbacks(poll);active=null;
        Schedule.result(context,task,Mail.Outcome.UNKNOWN,message);
    }
    private void finish(DailyStats stats,String error){
        if(active!=this)return;
        handler.removeCallbacks(poll);active=null;
        if(stats!=null)QueryReport.cache(context,stats);
        Log.i("CheckinStats",stats!=null?"今日统计同步完成":error);
        CheckService s=CheckService.live;
        boolean sleep=stats!=null && Schedule.prefs(context).getBoolean("sleepStats",false);
        if(before){
            boolean auto=task.automaticRetry();
            if(!(auto?RetryAlarm.enabled(context,task):RemoteControl.current(context,task))){
                Schedule.result(context,task,Mail.Outcome.FAILED,"授权或计划已变化，未重试");return;
            }
            if(auto && stats==null){
                Schedule.recover(context,task,Mail.Outcome.UNKNOWN,"无法确认今日统计，"+error,false);return;
            }
            Remote.Decision decision=auto?RetryPolicy.decide(stats,task.slot):Remote.decide(stats,task.slot);
            Log.i("CheckinStats","重试前核对 "+decision);
            if(decision==Remote.Decision.RETRY){
                if(QueryReport.alreadyRecorded(context,task)){
                    Schedule.result(context,task,Mail.Outcome.UNKNOWN,"今天曾读到该时段的打卡记录，本次统计不一致，未重试");
                    return;
                }
                if(auto && System.currentTimeMillis()-Schedule.prefs(context).getLong("remoteClick"+task.slot,0)<RetryPolicy.CLICK_GAP){
                    Schedule.recover(context,task,Mail.Outcome.UNKNOWN,"刚刚已提交过该时段，未重复点击",false);return;
                }
                CheckService.begin(context,task);
                return;
            }
            String reason=stats==null?"无法确认今日统计，"+error:stats.summary();
            if(decision==Remote.Decision.RECORDED){
                task.recorded=stats.forSlot(task.slot).actual;
                Schedule.result(context,task,Mail.Outcome.SUCCESS,"已有打卡记录，未重复点击\n"+reason);
            }else Schedule.result(context,task,Mail.Outcome.UNKNOWN,"未能确认可重试，未点击\n"+reason);
            return;
        }
        if(task!=null){
            DailyStats.Entry row=stats!=null?stats.forSlot(task.slot):null;
            if(row!=null && !row.actual.isEmpty()){
                task.recorded=row.actual;
                Schedule.result(context,task,Mail.Outcome.SUCCESS,"企微统计 · "+row.text(),
                    sleep || Schedule.prefs(context).getBoolean("sleepAfter",false));
            }else{
                String reason=row==null?"统计刷新失败，"+error:"企微统计 · "+row.text();
                Mail.Outcome outcome=row!=null && ("缺卡".equals(row.status)||"未打卡".equals(row.status))?
                    Mail.Outcome.FAILED:Mail.Outcome.UNKNOWN;
                Schedule.recover(context,task,outcome,reason+"，请核对",sleep);
            }
            return;
        }
        if(query==null && seen){
            try{context.startActivity(new Intent(context,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));}
            catch(RuntimeException ignored){}
        }
        if(reply(error,sleep || restore))return;
        if(s!=null && seen && (sleep || restore) && !s.locked()){
            String result=s.restoreScreen();
            Log.i("CheckinStats","统计结束"+result);
        }
    }
    private boolean reply(String error,boolean sleep){
        String label=error.isEmpty()?"已刷新企微今日统计":"刷新失败 · "+error+"，以下仅供参考（缓存）";
        Schedule.status(context,label);
        if(query!=null && QqListener.enabled(context) && session.equals(QqListener.prefs(context).getString("session","")))
            return MailJob.query(context,query,received,label,sleep);
        return false;
    }
}
