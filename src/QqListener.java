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
        return p.contains("code") && p.getString("revision","").equals(MailStore.prefs(c).getString("revision","missing"))
            && MailStore.prefs(c).contains("account");
    }
    static void enable(Context c){
        StringBuilder token=new StringBuilder();
        SecureRandom random=new SecureRandom();
        for(int i=0;i<10;i++)token.append(random.nextInt(10));
        prefs(c).edit().clear().putString("code",token.toString())
            .putString("session",UUID.randomUUID().toString())
            .putString("revision",MailStore.prefs(c).getString("revision",""))
            .putLong("since",System.currentTimeMillis()).apply();
    }
    private static String fingerprint(String session,String sender){
        try{
            byte[] bytes=(session+"\n"+sender).getBytes(StandardCharsets.UTF_8);
            return Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes),Base64.NO_WRAP);
        }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    @Override public void onListenerConnected(){connected=true;}
    @Override public void onListenerDisconnected(){connected=false;}
    @Override public void onDestroy(){connected=false;super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification item){
        if(item==null || !Query.PACKAGE.equals(item.getPackageName()) || !enabled(this))return;
        try{receive(item);}catch(RuntimeException ignored){
            prefs(this).edit().putString("delivery","无法处理此次通知，请检查系统权限").apply();
        }
    }
    private void receive(StatusBarNotification item){
        Notification n=item.getNotification();
        Bundle b=n.extras;
        if(b==null)return;
        boolean multi=(n.flags&(Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_ONGOING_EVENT))!=0 ||
            b.getBoolean("android.isGroupConversation",false) || b.getCharSequence("android.conversationTitle")!=null;
        SharedPreferences p=prefs(this);
        long now=System.currentTimeMillis(),post=item.getPostTime();
        if(!Query.accept(item.getPackageName(),multi,post,now,p.getLong("since",0),
            p.getLong("post",0),p.getLong("sent",0)))return;
        CharSequence value=b.getCharSequence(Notification.EXTRA_TEXT);
        if(value==null || value.length()>64)return;
        String command=Query.parse(value.toString(),p.getString("code",""));
        if(command==null)return;
        CharSequence title=b.getCharSequence(Notification.EXTRA_TITLE);
        String sender=Query.sender(title==null?null:title.toString());
        if(sender.isEmpty())return;
        String hash=fingerprint(p.getString("session",""),sender);
        if(!hash.equals(p.getString("sender",hash)))return;
        if(!p.contains("sender") && now-p.getLong("since",0)>300000)return;
        long start=p.getLong("start",0);
        int count=p.getInt("count",0);
        if(now-start>=3600000L){start=now;count=0;}
        if(count>=30)return;
        // Reserve the notification before scheduling. Never read stored notifications on reconnect.
        p.edit().putString("sender",hash).putLong("post",post).putLong("sent",now)
            .putLong("start",start).putInt("count",count+1).putString("last",command).apply();
        MailJob.query(this,command,now);
    }
}
