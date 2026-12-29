package io.github.donghfu.checkin;

import java.util.*;
import java.util.regex.*;

/** One scheduled or explicitly requested attempt. Keep the original slot even if the schedule changes. */
final class Punch {
    final int slot,direction;
    final long planned;
    final String command,session;
    final boolean restore;
    boolean remote(){return command!=null;}
    int retry;
    boolean automaticRetry(){return !remote() && retry>0;}
    long received,clicked;
    String recorded="";
    Punch(int slot,long planned){this(slot,planned,null,null,false);}
    Punch(int slot,long planned,String command,String session,boolean restore){
        this.command=command;this.session=session;this.restore=restore;
        this.slot=slot;this.direction=slot%2+1;this.planned=planned;
    }
    static final String TIME="(?:[01]?[0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?";
    static final Pattern CLOCK=Pattern.compile("^("+TIME+")$");
    static String compact(String text){return text.replace('：',':').replace(" ","").replace("·","").replace("\n","");}
    static String hm(int minutes){return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);}
    static String clock(long time){return String.format(Locale.ROOT,"%tT",time);}
    String timing(){
        if(remote() || received==0)return "";
        long delay=received-planned;
        String delta=delay<0?"提前 "+(-delay)+" 毫秒":
            delay<1000?"延迟 "+delay+" 毫秒":"延迟 "+(delay/1000)+" 秒";
        return "　闹钟送达 "+clock(received)+"（"+delta+"）";
    }
    String details(String outcome,String reason){
        return (remote()?"QQ 重试请求 ":"计划 ")+String.format(Locale.ROOT,"%tR",planned)
            +timing()+(automaticRetry()?"\n自动重试 "+retry+"/"+RetryPolicy.MAX:"")
            +"　助手点击 "+(clicked==0?"未点击":clock(clicked))
            +"\n企微实际时间 "+(recorded.isEmpty()?"未读取到":recorded)
            +"　"+Query.result(outcome)+"\n"+reason;
    }
    static String pending(int minute,long now,boolean armed,boolean eligible){
        Calendar t=Calendar.getInstance();t.setTimeInMillis(now);
        int current=t.get(Calendar.HOUR_OF_DAY)*60+t.get(Calendar.MINUTE);
        String state=!eligible?"今日不执行":!armed?"计划已停止":current<minute?"未到时间":
            current<=minute+1?"等待结果":"暂无本机记录";
        return "计划 "+hm(minute)+"　"+state+"\n企微实际时间 未读取到";
    }
}
