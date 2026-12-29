package io.github.donghfu.checkin;

import android.app.*;
import android.content.*;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.TextView;

/** Short-lived, internal foreground window. No lock credentials or input events. */
public final class WakeActivity extends Activity {
    private static final long LIMIT=12000;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static Attempt pending;
    private boolean requested;
    private Attempt current;
    private static final class Attempt {
        final Punch run;
        final StatsSync sync;
        final QqReply reply;
        final boolean test;
        final long end=SystemClock.elapsedRealtime()+LIMIT;
        final Context context;
        boolean off;
        Attempt(Context c,Punch run,StatsSync sync,QqReply reply){
            context=c.getApplicationContext();
            this.run=run;
            this.sync=sync;this.reply=reply;this.test=run==null && sync==null && reply==null;
            off=!c.getSystemService(PowerManager.class).isInteractive();
        }
        WakePolicy.Action state(boolean started, boolean sent){
            KeyguardManager k=context.getSystemService(KeyguardManager.class);
            return WakePolicy.decide(context.getSystemService(PowerManager.class).isInteractive(),
                k.isKeyguardLocked(),k.isDeviceLocked(),k.isDeviceSecure() || k.isKeyguardSecure(),
                started,sent,SystemClock.elapsedRealtime()>=end);
        }
        final Runnable timeout=()->fail("唤醒超时，请检查锁屏显示和后台弹出权限");
        void fail(String cause){fail(cause,true);}
        void fail(String cause,boolean retry){
            if (pending!=this) return;
            pending=null;
            main.removeCallbacks(timeout);
            if(reply!=null)reply.finish(cause);
            else if(sync!=null){if(retry)sync.fail(cause);else sync.stop(cause);}
            else if(test)status(cause);
            else if(!retry)Schedule.result(context,run,Mail.Outcome.FAILED,cause);
            else Schedule.failed(context,run,cause);
        }
        void status(String text){
            if(reply!=null){Log.i("CompatWake","QQ 回复 · "+text);return;}
            String result=(sync!=null?"统计查询 · ":test?"唤醒测试 · ":"定时任务 · ")+text;
            Log.i("CompatWake",result);
            Schedule.status(context,result);
        }
        void complete(){
            if (pending!=this) return;
            pending=null;
            main.removeCallbacks(timeout);
            if(reply!=null){reply.launch();return;}
            if(sync!=null){sync.open();return;}
            if(test){
                String restore=off && CheckService.live!=null ? CheckService.live.sleepIfEnabled() : "";
                status(off?"息屏唤醒成功，已确认解锁，未打开企微"+restore:"屏幕原本已亮，未验证息屏唤醒");
                return;
            }
            if(WakePolicy.canContinue(test,run.direction,Schedule.prefs(context).getBoolean("armed",false)))
                CheckService.begin(context,run);
            else status("计划已经关闭，已停止");
        }
    }

    static void serviceLost(){
        if(pending!=null)pending.fail("无障碍服务已断开，未执行");
    }
    static void cancel(){
        if(pending!=null){
            if(pending.sync!=null || pending.reply!=null){pending.fail("已取消");return;}
            main.removeCallbacks(pending.timeout);
            pending.status("已取消");
            pending=null;
        }
    }
    static boolean busy(){return pending!=null;}
    static void forStats(Context c,StatsSync sync){
        launch(c,null,sync,null);
    }
    static void start(Context c,Punch run){
        if(StatsSync.active!=null){Schedule.failed(c,run,"正在同步统计，已跳过");return;}
        launch(c,run,null,null);
    }
    static void forReply(Context c,QqReply reply){
        launch(c,null,null,reply);
    }
    private static void launch(Context c,Punch run,StatsSync sync,QqReply reply){
        CheckService s=CheckService.live;
        if(s==null || pending!=null || s.busy()){
            String cause=s==null?"无障碍服务未连接，未执行":"已有任务，本次跳过";
            if(reply!=null)reply.finish(cause);
            else if(sync!=null)sync.fail(cause);else Schedule.failed(c,run,cause);
            return;
        }
        Attempt a=new Attempt(c,run,sync,reply);
        pending=a;
        WakePolicy.Action action=a.state(false,false);
        if(action==WakePolicy.Action.READY){a.complete();return;}
        if(action!=WakePolicy.Action.WAKE){a.fail("需要解锁，已跳过",false);return;}
        a.status(a.off?"检测到息屏，正在唤醒":"正在确认滑动锁屏");
        main.postDelayed(a.timeout,LIMIT);
        try{
            s.startActivity(new Intent(s,WakeActivity.class)
                .putExtra("until",a.end).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }catch(RuntimeException e){a.fail("无法启动唤醒窗口，请检查后台弹出权限");}
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        current=pending;
        if(current==null || current.end!=getIntent().getLongExtra("until",0)
                || current.state(true,false)==WakePolicy.Action.STOP){finish();return;}
        if(Build.VERSION.SDK_INT>=27){
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }else{
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED |
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        TextView message=new TextView(this);
        message.setGravity(Gravity.CENTER);
        message.setTextSize(19);
        message.setTextColor(0xffe2f5ed);
        message.setBackgroundColor(0xff12382e);
        message.setText(current.reply!=null?"正在回复 QQ 私聊":current.sync!=null?"正在只读刷新企微统计":current.test?"正在测试唤醒\n不会打开企业微信":"打卡助手\n正在确认屏幕状态");
        setContentView(message);
    }
    @Override public void onResume(){
        super.onResume();
        if(!isFinishing()) main.postDelayed(poll,200);
    }
    private final Runnable poll=this::advance;
    private void advance(){
        if(isFinishing() || current!=pending || current==null){finish();return;}
        switch(current.state(true,requested)){
            case STOP:
                current.fail("未确认解锁，已停止",false);finish();return;
            case READY:
                current.complete();finish();return;
            case DISMISS_SWIPE:
                if(!hasWindowFocus())break;
                requested=true;
                KeyguardManager k=getSystemService(KeyguardManager.class);
                if(k.isDeviceSecure() || k.isKeyguardSecure() || k.isDeviceLocked()){
                    current.fail("设备要求验证，已停止",false);finish();return;
                }
                if(Build.VERSION.SDK_INT>=26){
                    try{
                        k.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback(){
                            @Override public void onDismissCancelled(){current.fail("解锁已取消",false);}
                            @Override public void onDismissError(){current.fail("系统未允许解除滑动锁屏");}
                        });
                    }catch(RuntimeException ex){current.fail("系统未允许解除滑动锁屏");}
                }else{
                    current.fail("滑动锁屏需要 Android 8 或更高版本");
                }
                break;
            default:break;
        }
        main.postDelayed(poll,200);
    }
    @Override protected void onDestroy(){
        main.removeCallbacks(poll);
        if(current!=null && !isChangingConfigurations())current.fail("唤醒窗口关闭");
        super.onDestroy();
    }
}
