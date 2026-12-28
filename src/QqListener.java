package io.github.donghfu.checkin;

import android.app.Notification;
import android.content.*;
import android.os.Bundle;
import android.service.notification.*;
import android.util.Base64;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class QqListener extends NotificationListenerService {
    static boolean connected;
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("qq_query",Context.MODE_PRIVATE);}
    static boolean enabled(Context c){
        SharedPreferences p=prefs(c);
        return p.contains("session") && p.contains("sender") && p.getString("revision","").equals(MailStore.prefs(c).getString("revision","missing"))
            && MailStore.prefs(c).contains("account");
    }
    static boolean matches(Context c,String title){
        SharedPreferences p=prefs(c);
        return Query.matchesSender(p.getString("sender",null),fingerprint(p.getString("session",""),title));
    }
    static void enable(Context c,String title){
        QqReply.cancel();
        String session=UUID.randomUUID().toString();
        prefs(c).edit().clear().putString("sender",fingerprint(session,title))
            .putString("session",session)
            .putString("revision",MailStore.prefs(c).getString("revision",""))
            .putLong("since",System.currentTimeMillis()).apply();
    }
    static void migrate(Context c){
        SharedPreferences p=prefs(c);
        if(p.contains("code"))p.edit().remove("code").putLong("since",System.currentTimeMillis()).apply();
    }
    private static String fingerprint(String session,String sender){
        try{
            byte[] bytes=(session+"\n"+sender).getBytes(StandardCharsets.UTF_8);
            return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes),Base64.NO_WRAP);
        }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    @Override public void onListenerConnected(){migrate(this);connected=true;}
    @Override public void onListenerDisconnected(){QqReply.cancel();connected=false;}
    @Override public void onDestroy(){QqReply.cancel();connected=false;super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification item){
        if(item==null || !Query.PACKAGE.equals(item.getPackageName()) || !enabled(this))return;
        try{receive(item);}catch(RuntimeException ignored){
            trace("处理异常 "+ignored.getClass().getSimpleName());
            prefs(this).edit().putString("delivery","无法处理此次通知，请检查系统权限").apply();
        }
    }
    // Fixed reason labels only. Do not log notification titles, text or account identifiers.
    private void trace(String reason){
        android.util.Log.i("CheckinIngress",reason);
    }
    private void receive(StatusBarNotification item){
        Notification n=item.getNotification();
        Bundle b=n.extras;
        if(b==null)return;
        boolean multi=(n.flags&(Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_ONGOING_EVENT))!=0 ||
            b.getBoolean("android.isGroupConversation",false) || b.getCharSequence("android.conversationTitle")!=null;
        SharedPreferences p=prefs(this);
        long now=System.currentTimeMillis(),post=item.getPostTime();
        CharSequence value=b.getCharSequence(Notification.EXTRA_TEXT);
        if(value==null || value.length()>64)return;
        String command=Query.parse(value.toString());
        if(command==null)return;
        boolean control=Query.control(command);
        long since=p.getLong("since",0);
        if(multi){trace("汇总或群聊通知");return;}
        if(!Query.accept(item.getPackageName(),false,post,now,since,p.getLong("post",0),
                control?0:p.getLong("sent",0))){
            trace(post<=p.getLong("post",0)?"重复的系统通知":
                post<since || post>now+3000 || now-post>Query.FRESH?"通知时间无效":"查询间隔过短");
            return;
        }
        long previous=p.getLong("lastControl",0);
        boolean late=Query.lateRetry(command,n.when,now,since,previous);
        if(control && !late && !Query.freshControl(n.when,now,since,previous)){
            trace(n.when<=0?"控制通知缺少时间":now-n.when>30000?"控制通知已过期":
                n.when>now+3000?"控制通知时间超前":"控制通知早于上次指令或绑定");
            return;
        }
        if(control && command.equals(p.getString("previousControl","")) &&
            Query.duplicateControl(late,n.when,now,previous)){trace("30 秒内重复控制");return;}
        CharSequence title=b.getCharSequence(Notification.EXTRA_TITLE);
        String sender=Query.sender(title==null?null:title.toString());
        if(sender.isEmpty()){trace("未识别私聊标题");return;}
        if(!matches(this,sender)){trace("未匹配绑定显示名");return;}
        long start=p.getLong("start",0);
        int count=p.getInt("count",0);
        if(now-start>=3600000L){start=now;count=0;}
        if(count>=30){trace("达到每小时上限");return;}
        trace(late?"超时重试，仅回复":control?"已接受控制指令":"已接受查询");
        // Reserve the notification before scheduling. Never read stored notifications on reconnect.
        p.edit().putLong("post",post).putLong("sent",now)
            .putLong("start",start).putInt("count",count+1).putString("last",command).apply();
        QqReply.capture(this,n.contentIntent,command,now);
        String response="";
        if(control){
            p.edit().putLong("lastControl",n.when).putString("previousControl",command).apply();
            if(late){
                MailJob.query(this,command,now,"收到重试指令时已超过 30 秒，未执行打卡。请重新发送。");
                return;
            }
            if(Remote.retry(command) || Remote.edit(command)){
                RemoteControl.run(this,command,now);
                return;
            }
            if(!p.getBoolean("controls",false))response="手机未允许 QQ 启停，未改变计划";
            else response=Schedule.control(this,command.equals(Query.ON));
        }
        if(command.equals("结果")){
            StatsSync.request(this,command,now);
        }else MailJob.query(this,command,now,response);
    }
}
