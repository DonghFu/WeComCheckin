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
    private String priorTime;
    private long confirmedAt;
    String sleepIfEnabled(){
        if(Build.VERSION.SDK_INT<28 || !Schedule.prefs(this).getBoolean("sleepAfter",false))return "";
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
        if(live==this){WakeActivity.serviceLost();live=null;}
        super.onDestroy();
    }
    @Override public void onInterrupt(){if(deadline!=0)finish("服务中断，已停止");}
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // A single timer samples the active window only during an explicit task.
    }
    boolean busy(){return deadline!=0;}
    boolean checking(){return deadline!=0 && direction==0;}
    static void liveStop(){if(live!=null)live.stop();}
    void stop(){handler.removeCallbacks(poll);deadline=0;}
    private void finish(String msg){
        complete(submitted?Mail.Outcome.UNKNOWN:Mail.Outcome.FAILED,msg);
    }
    private void complete(Mail.Outcome outcome,String msg){
        stop();
        Schedule.result(this,run,outcome,msg);
    }
    private boolean locked(){
        KeyguardManager k=getSystemService(KeyguardManager.class);
        return k.isDeviceLocked() || k.isKeyguardLocked() ||
            !getSystemService(PowerManager.class).isInteractive();
    }
    static void begin(Context c,Punch run) {
        int requested=run==null?0:run.direction;
        CheckService s=live;
        if(s==null){Schedule.failed(c,run,"无障碍服务未连接，未执行"); return;}
        if(s.deadline!=0 || WakeActivity.busy()){Schedule.failed(c,run,"已有任务，本次跳过"); return;}
        if(s.locked()){Schedule.failed(c,run,"设备锁屏或息屏，已跳过");return;}
        s.run=run;
        s.direction=requested;
        s.steps=s.scrolls=0;
        if(requested!=0 && !Schedule.todayAllowed(c)){Schedule.status(c,"当天无计划，已跳过");return;}
        s.wasHere=false;
        s.submitted=false;
        s.confirmedAt=0;
        s.hint="未找到企业微信窗口";
        s.deadline=SystemClock.elapsedRealtime()+(requested==0 ? 90000 : 30000);
        if(requested==0) {
            Schedule.prefs(c).edit().remove("m").remove("w").remove("a").apply();
            Schedule.status(c,"只读检查中，请手动切换到企业微信");
        } else {
            Intent open=c.getPackageManager().getLaunchIntentForPackage(Rules.PKG);
            if(open==null){s.finish("找不到企业微信");return;}
            try{s.startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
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
            if(wasHere && direction!=0) finish("已离开企业微信，已停止");
            return;
        }
        wasHere=true;
        WeComPage p=WeComPage.read(root);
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
        if(submitted){
            if(p.failed && p.attendance){
                complete(Mail.Outcome.FAILED,"企微提示打卡失败，请核对记录");return;
            }
            if(p.needsAttention){finish("需要本人核对结果，未息屏");return;}
            String observed=p.actualTime(direction);
            if(!observed.isEmpty() && !observed.equals(priorTime))run.recorded=observed;
            if(p.confirmedSince(priorResults,direction) && confirmedAt==0)confirmedAt=SystemClock.elapsedRealtime();
            if(confirmedAt!=0){
                long now=SystemClock.elapsedRealtime();
                if(run.recorded.isEmpty() && now-confirmedAt<1800 && deadline-now>500)return;
                String msg=(direction==1?"上班":"下班")+" · 已识别成功提示";
                complete(Mail.Outcome.SUCCESS,msg+sleepIfEnabled());
            }
            return;
        }
        if(p.messages) {
            hint="未找到工作台入口";
            if(steps==0 && WeComPage.click(p.workTab))steps=1;
        } else if(p.workbench) {
            hint="未找到打卡入口";
            if(steps<2 && p.entry!=null && WeComPage.click(p.entry))steps=2;
            else if(steps<2 && p.entry==null && p.scroller!=null && scrolls++<3)
                p.scroller.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        } else if(p.attendance) {
            if(p.completed){complete(Mail.Outcome.UNKNOWN,"企微显示今日已完成，未重复操作");return;}
            if(p.waiting){finish("未到企微允许的打卡时间");return;}
            if(p.needsAttention){finish("需要本人确认，已停止");return;}
            if(p.ambiguous){finish("多个可选按钮，已停止");return;}
            if(p.disabled){hint=p.description();return;}
            hint=p.range?"当前按钮与时段不匹配":"未确认打卡范围";
            if(p.button==null || p.direction!=direction) return;
            priorResults=p.resultBits();
            priorTime=p.actualTime(direction);
            if(!WeComPage.click(p.button)){finish("点击未执行，请手动核对");return;}
            run.clicked=System.currentTimeMillis();
            submitted=true;
            deadline=SystemClock.elapsedRealtime()+15000;
            hint="未见新的成功提示，请核对企微记录";
            Schedule.status(this,"已点击"+(direction==1?"上班":"下班")+"，等待结果");
        } else hint="未识别当前页面，请返回消息或工作台";
    }
}
