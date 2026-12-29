package io.github.donghfu.checkin;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.view.accessibility.*;

public final class CheckService extends AccessibilityService {
    static CheckService live;
    final Handler handler=new Handler(Looper.getMainLooper());
    private long deadline;
    private int direction,steps,scrolls;
    private boolean wasHere, submitted;
    private int priorResults;
    private Punch run;
    private boolean leftStats;
    private WeComLaunch pendingLaunch;
    String sleepIfEnabled(){
        if(Build.VERSION.SDK_INT<28 || !Schedule.prefs(this).getBoolean("sleepAfter",false))return "";
        return restoreScreen();
    }
    String restoreScreen(){
        if(Build.VERSION.SDK_INT<28)return "，系统版本不支持息屏";
        try{
            if(performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN))return "，已请求息屏";
        }catch(RuntimeException ignored){}
        return "，系统未允许息屏";
    }
    private String hint;
    private final Runnable poll=this::check;
    @Override protected void onServiceConnected(){live=this;}
    @Override public void onDestroy(){
        if(deadline!=0)finish("服务已断开，本次任务结束");
        if(live==this){QqReply.cancel();WakeActivity.serviceLost();live=null;if(StatsSync.active!=null)StatsSync.active.fail("无障碍已断开");}
        super.onDestroy();
    }
    @Override public void onInterrupt(){if(deadline!=0)finish("服务中断，已停止");}
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // A single timer samples the active window only during an explicit task.
    }
    boolean busy(){return deadline!=0;}
    boolean checking(){return deadline!=0 && direction==0;}
    static void liveStop(){
        if(live==null)return;
        if(live.busy() && live.run!=null && live.run.remote())live.finish("计划已取消，重试停止");
        else live.stop();
    }
    boolean wecomForeground(){
        AccessibilityNodeInfo root=getRootInActiveWindow();
        return root!=null && Rules.PKG.contentEquals(String.valueOf(root.getPackageName()));
    }
    void stop(){handler.removeCallbacks(poll);deadline=0;}
    private void finish(String msg){
        complete(submitted?Mail.Outcome.UNKNOWN:Mail.Outcome.FAILED,msg);
    }
    private void complete(Mail.Outcome outcome,String msg){
        stop();
        Schedule.recover(this,run,outcome,msg,false);
    }
    private void stopForVerification(){
        stop();
        Schedule.result(this,run,submitted?Mail.Outcome.UNKNOWN:Mail.Outcome.FAILED,"需要本人确认，已停止");
    }
    boolean locked(){
        KeyguardManager k=getSystemService(KeyguardManager.class);
        return k.isDeviceLocked() || k.isKeyguardLocked() ||
            !getSystemService(PowerManager.class).isInteractive();
    }
    static void begin(Context c,Punch run) {
        int requested=run==null?0:run.direction;
        CheckService s=live;
        if(s==null){Schedule.failed(c,run,"无障碍服务未连接，未执行"); return;}
        if(s.deadline!=0 || QqReply.busy() || WakeActivity.busy() || StatsSync.active!=null){Schedule.failed(c,run,"已有任务，本次跳过"); return;}
        if(s.locked()){Schedule.failed(c,run,"设备锁屏或息屏，已跳过");return;}
        s.run=run;
        s.direction=requested;
        s.steps=s.scrolls=0;
        if(requested!=0 && !Schedule.todayAllowed(c)){Schedule.status(c,"当天无计划，已跳过");return;}
        s.wasHere=false;
        s.submitted=false;
        s.leftStats=false;
        s.pendingLaunch=null;
        s.hint="未找到企业微信窗口";
        s.deadline=SystemClock.elapsedRealtime()+(requested==0 ? 90000 : 30000);
        if(requested==0) {
            Schedule.prefs(c).edit().remove("m").remove("w").remove("a").apply();
            Schedule.status(c,"只读检查中，请手动切换到企业微信");
        } else if(run.remote() || run.automaticRetry()){
            // The retry already navigated to today's report. Relaunching WeCom here
            // can freeze the service and lose the exact screen that was verified.
            try{
                if(!s.wecomForeground()){s.finish("已离开企微统计，未重试");return;}
            }catch(RuntimeException e){s.finish("无法确认企微窗口，未重试");return;}
            s.wasHere=true;
            Schedule.status(c,"正在从统计切回打卡页");
        } else {
            try{s.pendingLaunch=WeComLaunch.open(s);}
            catch(ActivityNotFoundException ex){s.finish("找不到企业微信启动入口");return;}
            catch(RuntimeException ex){s.finish("无法打开企业微信，请检查后台权限");return;}
            Schedule.status(c,"正在查找"+(requested==1?"上班":"下班")+"按钮");
        }
        s.handler.postDelayed(s.poll,800);
    }
    private void check() {
        if(deadline==0)return;
        if(SystemClock.elapsedRealtime()>deadline || locked()){
            finish(direction==0 ? "只读检查已结束" : "已停止 · "+hint);return;
        }
        try { scan(); }
        catch(RuntimeException ex){finish("界面已变化，已停止。请手动核对。");}
        if(deadline!=0)handler.postDelayed(poll,submitted?350:(direction==0?850:1100));
    }
    private void scan() {
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null || !Rules.PKG.contentEquals(String.valueOf(root.getPackageName()))) {
            if(pendingLaunch!=null)pendingLaunch.missing(this);
            if(wasHere && direction!=0) finish("已离开企业微信，已停止");
            return;
        }
        WeComPage p=WeComPage.read(root);
        if(direction!=0 && p.verification && !p.home()){stopForVerification();return;}
        if(pendingLaunch!=null && !p.home()){hint=WeComLaunch.WAITING;return;}
        pendingLaunch=null;
        wasHere=true;
        if(direction==0){
            SharedPreferences.Editor edit=Schedule.prefs(this).edit();
            if(p.messages)edit.putString("m",p.workTab==null?"标题已识别":"标题和工作台入口已识别");
            if(p.workbench)edit.putString("w",p.entry==null?"请滑到打卡入口":"打卡入口已识别");
            if(p.attendance)edit.putString("a",p.description());
            edit.apply();
            return;
        }
        if(!Schedule.prefs(this).getBoolean("armed",false)){finish("任务已关闭");return;}
        if(!Schedule.todayAllowed(this)){finish("当天无计划，已跳过");return;}
        if(!run.remote() && !submitted && !CalendarPlan.key(run.planned).equals(CalendarPlan.key(System.currentTimeMillis()))){
            finish("日期已变化，已停止");return;
        }
        if(run.remote() && !submitted && !RemoteControl.current(this,run)){
            finish("授权或日期已变化，取消重试");return;
        }
        if(submitted){
            if(p.failed && p.attendance){
                complete(Mail.Outcome.FAILED,"企微提示打卡失败，请核对记录");return;
            }
            if(p.needsAttention){finish("企微提示异常，未确认结果");return;}
            if(p.stats.daily || p.confirmedSince(priorResults,direction) ||
                (p.attendance && p.statsTab!=null && System.currentTimeMillis()-run.clicked>4500)){
                StatsSync.afterPunch(this,run);
            }
            return;
        }
        if(p.stats.daily){
            if(!leftStats)leftStats=WeComPage.click(p.attendanceTab);
            hint="未能从统计切回打卡页";
            return;
        }
        if(p.messages || p.canSwitchToWork()) {
            hint="未找到工作台入口";
            if(steps==0 && WeComPage.click(p.workTab))steps=1;
        } else if(p.workbench) {
            hint="未找到打卡入口";
            if(steps<2 && p.entry!=null && WeComPage.click(p.entry))steps=2;
            else if(steps<2 && p.entry==null && p.scroller!=null && scrolls++<3)
                p.scroller.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        } else if(p.attendance) {
            if(p.completed){StatsSync.afterPunch(this,run);return;}
            if(p.waiting){finish("未到企微允许的打卡时间");return;}
            if(p.needsAttention){finish("企微页面有提示，未点击");return;}
            if(p.ambiguous){finish("多个可选按钮，已停止");return;}
            if(p.disabled){hint=p.description();return;}
            hint=p.range?"当前按钮与时段不匹配":"未确认打卡范围";
            if(p.button==null || p.direction!=direction) return;
            priorResults=p.resultBits();
            if(!WeComPage.click(p.button)){finish("点击未执行，请手动核对");return;}
            run.clicked=System.currentTimeMillis();
            Schedule.prefs(this).edit().putLong("remoteClick"+run.slot,run.clicked).apply();
            submitted=true;
            deadline=SystemClock.elapsedRealtime()+15000;
            hint="未见新的成功提示，请核对企微记录";
            Schedule.status(this,"已点击"+(direction==1?"上班":"下班")+"，等待结果");
        } else hint="未识别当前页面，请返回消息或工作台";
    }
}
