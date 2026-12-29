package io.github.donghfu.checkin;

import android.app.PendingIntent;
import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

/** Commands use the incoming notification. Scheduled results use a verified QQ profile. */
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
    private final ReplyRules.Draft draft=new ReplyRules.Draft();
    private boolean sleep,seen,profileOpened,confirmed;
    private String target,encryptedTarget;
    private int profileWindow=-1;
    private boolean push(){return target!=null;}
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
    private void report(String reason){
        if(!push()){status(context,reason);return;}
        Log.i("CheckinQQ","定时推送 · "+reason);
        SharedPreferences p=QqListener.prefs(context);
        if(session.equals(p.getString("session","")) && encryptedTarget.equals(p.getString("pushTarget","")))
            p.edit().putString("pushStatus",String.format(java.util.Locale.CHINA,"%1$tm/%1$td %1$tT  %2$s",
                System.currentTimeMillis(),reason)).apply();
    }
    static void cancelPush(){
        if(active!=null && active.push())active.finish("定时推送已取消");
    }
    static boolean scheduled(Context c,Punch run,Mail.Outcome outcome,String reason,boolean restore){
        if(run==null || run.remote() || outcome==Mail.Outcome.TEST)return false;
        return push(c,ReplyRules.scheduled(run,Schedule.NAMES[run.slot],outcome,reason),restore,run);
    }
    private static Runnable testPending;
    static void test(Context c){
        if(testPending!=null || busy())return;
        Context app=c.getApplicationContext();
        SharedPreferences p=QqListener.prefs(app);
        String binding=p.getString("pushTarget","");
        if(binding.isEmpty())return;
        long started=SystemClock.elapsedRealtime();
        p.edit().putString("pushStatus","等待 8 秒后发送测试消息").apply();
        testPending=()->{
            testPending=null;
            if(!binding.equals(p.getString("pushTarget","")) || !QqListener.enabled(app))return;
            if(SystemClock.elapsedRealtime()-started>20000){
                p.edit().putString("pushStatus","测试已超时，未发送").apply();return;
            }
            push(app,ReplyRules.message("定时推送测试","这是一条测试消息，未执行打卡。\n测试时间 "+Punch.clock(System.currentTimeMillis())),false,null);
        };
        main.postDelayed(testPending,8000);
    }
    private static boolean push(Context c,String message,boolean restore,Punch run){
        SharedPreferences p=QqListener.prefs(c);
        String encrypted=p.getString("pushTarget","");
        if(encrypted.isEmpty() || !QqListener.enabled(c))return false;
        QqReply q=new QqReply(c,null,null,0);
        q.encryptedTarget=encrypted;
        q.target="";
        try{
            q.target=MailStore.target(q.session,encrypted);
            if(!ReplyRules.validTarget(q.target))throw new IllegalArgumentException();
        }catch(Exception e){q.report("请重新绑定定时推送 QQ 号");return false;}
        CheckService s=CheckService.live;
        long next=Schedule.prefs(c).getLong("next",0);
        if(s==null || s.busy() || active!=null || StatsSync.active!=null || WakeActivity.busy() ||
            (next>0 && (run==null || next!=run.planned) && Math.abs(next-System.currentTimeMillis())<40000)){
            q.report("无障碍未连接或有其他任务，已跳过");return false;
        }
        if(run!=null){
            String key="pushed"+run.slot;
            if(p.getLong(key,0)==run.planned)return false;
            p.edit().putLong(key,run.planned).apply();
        }
        q.sleep|=restore;
        q.reply=message;
        q.hint="未找到指定 QQ 好友资料";
        q.report("正在核对收件人");
        active=q;
        try{WakeActivity.forReply(c,q);}
        catch(RuntimeException e){q.finish("QQ 唤醒失败");}
        return true;
    }
    private boolean valid(){
        SharedPreferences p=QqListener.prefs(context);
        if(!QqListener.enabled(context) || !session.equals(p.getString("session","")) ||
                SystemClock.elapsedRealtime()-created>=120000)return false;
        if(push())return encryptedTarget.equals(p.getString("pushTarget",""));
        return p.getBoolean("reply",false) && received==p.getLong("sent",0);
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
        try{
            if(push()){
                android.net.Uri uri=android.net.Uri.parse("mqqapi://card/show_pslcard").buildUpon()
                    .appendQueryParameter("src_type","internal").appendQueryParameter("version","1")
                    .appendQueryParameter("uin",target).appendQueryParameter("card_type","person")
                    .appendQueryParameter("source","qrcode").build();
                CheckService.live.startActivity(new Intent(Intent.ACTION_VIEW,uri).setPackage(Query.PACKAGE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }else open.send();
        }
        catch(PendingIntent.CanceledException | RuntimeException e){finish(push()?"无法打开 QQ 好友资料":"QQ 通知已失效");return;}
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
                seen=true;
                if(push() && !profileOpened)profile(root);
                else scan(root);
            }else if(seen && root!=null){finish("已离开 QQ");return;}
            else draft.resetWait();
        }catch(RuntimeException ex){finish("QQ 界面不可用");return;}
        if(active==this)main.postDelayed(poll,400);
    }
    private void profile(AccessibilityNodeInfo root){
        AccessibilityNodeInfo number=one(root,"gmx"),name=one(root,"vs3");
        if(number==null || name==null){profileWindow=-1;return;}
        if(!ReplyRules.profileMatches(target,text(number),match(name))){
            finish("好友号码或备注不匹配，已停止");return;
        }
        AccessibilityNodeInfo chat=null;
        for(AccessibilityNodeInfo n:find(root,"qju")){
            if(!own(n) || !n.isVisibleToUser() || !"发消息".equals(text(n)))continue;
            if(chat!=null){finish("好友资料有多个入口，已停止");return;}
            chat=n;
        }
        if(chat==null || !chat.isEnabled() || !chat.isClickable()){hint="没有可用的发消息入口";return;}
        if(profileWindow!=root.getWindowId()){profileWindow=root.getWindowId();return;}
        if(!number.refresh() || !name.refresh() || !ReplyRules.profileMatches(target,text(number),match(name)) ||
            !chat.refresh() || !"发消息".equals(text(chat)) || !chat.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
            finish("未能从好友资料进入私聊");return;
        }
        profileOpened=true;
        hint="未打开已核对的私聊";
        deadline=SystemClock.elapsedRealtime()+8000;
    }
    private void scan(AccessibilityNodeInfo root){
        AccessibilityNodeInfo title=one(root,"3it"),input=one(root,"input"),send=one(root,"send_btn");
        if(!match(title)){
            if(window!=-1){finish("会话标题已变化");return;}
            hint="未匹配绑定的会话标题";return;
        }
        if(input==null || !input.isEditable() || !input.isEnabled()){
            draft.resetWait();hint="无法确认输入框";return;
        }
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
            incoming=!push() && rect.centerX()<screen.centerX() && command.equals(Query.parse(text(n)));
            outgoing=rect.centerX()>screen.centerX() && reply.equals(text(n));
        }
        boolean authorized=push()?profileOpened:incoming;
        if(!authorized && stage==ReplyRules.Stage.READ){
            draft.resetWait();hint="最近一条消息与指令不符";return;
        }
        if(window==-1)window=root.getWindowId();
        boolean ready=send!=null && send.isClickable() && send.isEnabled() && "发送".equals(text(send));
        if(stage==ReplyRules.Stage.VERIFY){
            hint=text(input).isEmpty()?"QQ 输入框内容被清空，未发送":"发送按钮不可用，未发送";
        }
        switch(draft.next(stage,authorized,outgoing,text(input),reply,ready,SystemClock.elapsedRealtime())){
            case TYPE:
                if(!title.refresh() || !match(title) || !input.refresh() || !input.isEditable() ||
                    !input.isEnabled() || !text(input).isEmpty()){
                    finish("输入前会话或草稿已变化");return;
                }
                if(stage==ReplyRules.Stage.VERIFY)Log.i("CheckinQQ","输入框持续为空，重新填写");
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
            case STOP:
                finish(stage==ReplyRules.Stage.VERIFY && authorized && !outgoing && text(input).isEmpty()
                    ?"三次重填后输入框仍为空，未发送":"已有草稿或会话已变化");break;
            case CONFIRMED:confirmed=true;finish("");break;
            case WAIT:break;
        }
    }
    private void returnToHelper(CheckService s){
        try{
            s.startActivity(new Intent(s,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }catch(RuntimeException e){Log.w("CheckinQQ","未能返回助手，跳过息屏");return;}
        main.postDelayed(()->restoreAfterReturn(5),650);
    }
    // A service reconnect can interrupt the receipt check. Retry only screen restoration.
    private void restoreAfterReturn(int remaining){
        if(active!=null || StatsSync.active!=null || WakeActivity.busy() || !valid())return;
        CheckService service=CheckService.live;
        try{
            if(service!=null){
                if(service.busy() || service.locked())return;
                AccessibilityNodeInfo root=service.getRootInActiveWindow();
                if(MainActivity.focused && (root==null || context.getPackageName().contentEquals(String.valueOf(root.getPackageName())))){
                    Log.i("CheckinQQ","已返回助手"+service.restoreScreen());return;
                }
                if(root!=null && !context.getPackageName().contentEquals(String.valueOf(root.getPackageName())) &&
                    !(own(root) && root.getWindowId()==window && match(one(root,"3it"))))return;
            }
        }catch(RuntimeException ignored){return;}
        if(remaining>0)main.postDelayed(()->restoreAfterReturn(remaining-1),400);
        else Log.w("CheckinQQ","未确认助手在前台，跳过息屏");
    }
    void finish(String reason){
        if(active!=this)return;
        active=null;main.removeCallbacks(poll);report(ReplyRules.finalStatus(stage,confirmed,reason));
        CheckService s=CheckService.live;
        if(s==null || s.locked())return;
        try{
            AccessibilityNodeInfo root=s.getRootInActiveWindow();
            boolean qq=own(root);
            if(qq && window!=-1 && window==root.getWindowId() && match(one(root,"3it"))){
                AccessibilityNodeInfo field=one(root,"input");
                if(field==null || !field.refresh())return;
                // Leave user drafts untouched and never clear anything after a send click.
                if(!text(field).isEmpty()){
                    if(stage==ReplyRules.Stage.READ || !reply.equals(text(field)))return;
                    if(stage==ReplyRules.Stage.VERIFY && !fill(field,""))return;
                }
                if(valid() && !s.busy() && StatsSync.active==null && !WakeActivity.busy())returnToHelper(s);
                return;
            }
            if(sleep && s.wecomForeground())s.restoreScreen();
        }catch(RuntimeException ignored){}
    }
}
