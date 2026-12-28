package io.github.donghfu.checkin;

import android.accessibilityservice.AccessibilityService;
import android.app.PendingIntent;
import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** One in-memory return address from the accepted notification. Never search contacts. */
final class QqReply {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static QqReply ticket,active;
    private final Context context;
    private final PendingIntent open;
    private final String session,command;
    private final long received;
    private final long created=SystemClock.elapsedRealtime();
    private final Runnable poll=this::check;
    private final Runnable expire=()->{if(ticket==this)ticket=null;};
    private ReplyRules.Stage stage=ReplyRules.Stage.READ;
    private boolean sleep,seen;
    private long deadline;
    private int window=-1;
    private String reply,hint="未打开指定 QQ 私聊";
    private QqReply(Context c,PendingIntent intent,String cmd,long at){
        context=c.getApplicationContext();open=intent;command=cmd;received=at;
        session=QqListener.prefs(c).getString("session","");
        sleep=!c.getSystemService(PowerManager.class).isInteractive();
    }
    static boolean busy(){return active!=null;}
    static void capture(Context c,PendingIntent intent,String cmd,long at){
        clearTicket();
        if(!QqListener.prefs(c).getBoolean("reply",false))return;
        if(intent==null || !Query.PACKAGE.equals(intent.getCreatorPackage())){
            status(c,"通知没有可用的 QQ 会话入口");return;
        }
        ticket=new QqReply(c,intent,cmd,at);
        main.postDelayed(ticket.expire,120000);
        status(c,"等待查询结果");
    }
    private static void clearTicket(){
        if(ticket!=null)main.removeCallbacks(ticket.expire);
        ticket=null;
    }
    static void cancel(){
        clearTicket();
        if(active!=null)active.finish("回复已取消");
    }
    private static void status(Context c,String text){
        Log.i("CheckinQQ",text);
        QqListener.prefs(c).edit().putString("qqDelivery",text).apply();
    }
    private boolean valid(){
        SharedPreferences p=QqListener.prefs(context);
        return QqListener.enabled(context) && p.getBoolean("reply",false) &&
            session.equals(p.getString("session","")) && received==p.getLong("sent",0) &&
            SystemClock.elapsedRealtime()-created<120000;
    }
    static boolean deliver(Context c,String cmd,long at,String report,boolean restore){
        QqReply q=ticket;
        if(q==null || q.received!=at || !q.command.equals(cmd))return false;
        clearTicket();
        if(!q.valid())return false;
        CheckService s=CheckService.live;
        long next=Schedule.prefs(c).getLong("next",0);
        if(s==null || s.busy() || active!=null || StatsSync.active!=null || WakeActivity.busy() ||
                (next>0 && Math.abs(next-System.currentTimeMillis())<40000)){
            status(c,"无障碍未连接或有其他任务，本次仅发邮件");return false;
        }
        q.reply=ReplyRules.message(cmd,report);
        q.sleep|=restore || !c.getSystemService(PowerManager.class).isInteractive();
        active=q;
        try{WakeActivity.forReply(c,q);}
        catch(RuntimeException e){q.finish("QQ 唤醒失败");}
        return true;
    }
    void launch(){
        if(active!=this)return;
        if(!valid()){finish("绑定或指令已变更");return;}
        try{open.send();}
        catch(PendingIntent.CanceledException | RuntimeException e){finish("QQ 通知已失效");return;}
        deadline=SystemClock.elapsedRealtime()+10000;
        main.postDelayed(poll,500);
    }
    private static String text(AccessibilityNodeInfo n){
        return n.getText()==null?"":n.getText().toString();
    }
    private static boolean own(AccessibilityNodeInfo n){
        return n!=null && Query.PACKAGE.contentEquals(String.valueOf(n.getPackageName()));
    }
    private static List<AccessibilityNodeInfo> find(AccessibilityNodeInfo root,String id){
        return root.findAccessibilityNodeInfosByViewId(Query.PACKAGE+":id/"+id);
    }
    private static AccessibilityNodeInfo one(AccessibilityNodeInfo root,String id){
        List<AccessibilityNodeInfo> nodes=find(root,id);
        if(nodes.size()!=1)return null;
        AccessibilityNodeInfo n=nodes.get(0);
        return own(n) && n.isVisibleToUser()?n:null;
    }
    private boolean match(AccessibilityNodeInfo title){
        return title!=null && QqListener.matches(context,text(title).trim());
    }
    private static boolean fill(AccessibilityNodeInfo field,String value){
        Bundle b=new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value);
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
    }
    private void check(){
        if(active!=this)return;
        try{
            CheckService s=CheckService.live;
            if(!valid() || s==null || s.locked() || s.busy() || StatsSync.active!=null){
                finish("设备或指令状态已变化");return;
            }
            if(SystemClock.elapsedRealtime()>deadline){finish(hint);return;}
            AccessibilityNodeInfo root=s.getRootInActiveWindow();
            if(own(root)){
                seen=true;scan(root);
            }else if(seen && root!=null){finish("已离开 QQ");return;}
        }catch(RuntimeException ex){finish("QQ 界面不可用");return;}
        if(active==this)main.postDelayed(poll,400);
    }
    private void scan(AccessibilityNodeInfo root){
        AccessibilityNodeInfo title=one(root,"3it"),input=one(root,"input"),send=one(root,"send_btn");
        if(!match(title)){hint="未匹配绑定的会话标题";return;}
        if(input==null || !input.isEditable() || !input.isEnabled()){hint="无法确认输入框";return;}
        if(window!=-1 && root.getWindowId()!=window){finish("会话窗口已切换");return;}
        Rect screen=new Rect();root.getBoundsInScreen(screen);
        Rect rect=new Rect();
        boolean incoming=false,outgoing=false;
        int bottom=0;
        for(AccessibilityNodeInfo n:find(root,"mhp")){
            if(!own(n) || !n.isVisibleToUser())continue;
            n.getBoundsInScreen(rect);
            if(rect.isEmpty() || rect.bottom<bottom)continue;
            bottom=rect.bottom;
            incoming=rect.centerX()<screen.centerX() && command.equals(Query.parse(text(n)));
            outgoing=rect.centerX()>screen.centerX() && reply.equals(text(n));
        }
        if(!incoming && stage==ReplyRules.Stage.READ){hint="最近一条消息与指令不符";return;}
        boolean ready=send!=null && send.isClickable() && send.isEnabled() && "发送".equals(text(send));
        switch(ReplyRules.decide(stage,true,incoming,outgoing,text(input),reply,ready)){
            case TYPE:
                window=root.getWindowId();
                if(!fill(input,reply)){finish("输入失败");return;}
                stage=ReplyRules.Stage.VERIFY;hint="没有可用的发送按钮";break;
            case SEND:
                if(!send.refresh() || !send.isEnabled() || !send.isClickable() || !"发送".equals(text(send))
                    || !input.refresh() || !reply.equals(text(input)) || !title.refresh() || !match(title)){
                    finish("发送前会话已变化");return;
                }
                // Never retry a click, including when QQ gives no receipt.
                stage=ReplyRules.Stage.SENT;hint="已尝试发送，未确认气泡";
                deadline=SystemClock.elapsedRealtime()+4000;
                send.performAction(AccessibilityNodeInfo.ACTION_CLICK);break;
            case STOP:finish("已有草稿或会话已变化");break;
            case CONFIRMED:finish("已看到 QQ 发出气泡");break;
            case WAIT:break;
        }
    }
    private static boolean isXiaomi(){
        return "Xiaomi".equalsIgnoreCase(Build.MANUFACTURER) || "Redmi".equalsIgnoreCase(Build.BRAND);
    }
    private boolean returnToHelper(CheckService s){
        try{
            s.startActivity(new Intent(s,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }catch(RuntimeException e){return false;}
        if(sleep)main.postDelayed(()->{
            if(active!=null || s!=CheckService.live || s.busy() || StatsSync.active!=null ||
                    WakeActivity.busy() || s.locked() || !valid())return;
            try{
                AccessibilityNodeInfo root=s.getRootInActiveWindow();
                if(root==null)return;
                boolean helper=context.getPackageName().contentEquals(String.valueOf(root.getPackageName()));
                boolean original=own(root) && root.getWindowId()==window && match(one(root,"3it"));
                if(helper || original)Log.i("CheckinQQ","回复结束"+s.restoreScreen());
            }catch(RuntimeException ignored){}
        },850);
        return true;
    }
    void finish(String reason){
        if(active!=this)return;
        active=null;main.removeCallbacks(poll);status(context,reason);
        CheckService s=CheckService.live;
        if(s==null || s.locked())return;
        try{
            AccessibilityNodeInfo root=s.getRootInActiveWindow();
            boolean qq=own(root);
            if(qq && window==root.getWindowId() && match(one(root,"3it"))){
                AccessibilityNodeInfo field=one(root,"input");
                if(stage==ReplyRules.Stage.VERIFY && field!=null && reply.equals(text(field)))fill(field,"");
                if(stage==ReplyRules.Stage.SENT){
                    // MIUI can freeze this process as the launcher comes forward, even
                    // with unrestricted battery use. Leave the chat via our own task.
                    if(isXiaomi() && returnToHelper(s))return;
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
                }
            }
            if(sleep && (qq || s.wecomForeground()))s.restoreScreen();
        }catch(RuntimeException ignored){}
    }
}
