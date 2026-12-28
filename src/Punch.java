package io.github.donghfu.checkin;

import java.util.*;
import java.util.regex.*;

/** One scheduled attempt. Keep the original slot even if the schedule changes. */
final class Punch {
    final int slot,direction;
    final long planned;
    long clicked;
    String recorded="";
    Punch(int slot,long planned){
        this.slot=slot;this.direction=slot%2+1;this.planned=planned;
    }
    static final String TIME="(?:[01]?[0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?";
    static final Pattern CLOCK=Pattern.compile("^("+TIME+")$");
    private static final Pattern EXPLICIT=Pattern.compile("^(上班|下班)(?:打卡成功|打卡正常|正常|打卡时间|打卡于|实际打卡时间)[:]?("+TIME+")$");
    private static final Pattern REVERSE=Pattern.compile("^("+TIME+")(上班|下班)(?:打卡成功|打卡正常|正常)$");
    static String compact(String text){return text.replace('：',':').replace(" ","").replace("·","").replace("\n","");}
    static String extract(String text,int direction){
        String label=direction==1?"上班":"下班";
        String clean=compact(text);
        Matcher m=EXPLICIT.matcher(clean);
        if(m.matches() && label.equals(m.group(1)))return m.group(2);
        m=REVERSE.matcher(clean);
        if(m.matches() && label.equals(m.group(2)))return m.group(1);
        return "";
    }
    static String hm(int minutes){return String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);}
    static String clock(long time){return String.format(Locale.ROOT,"%tT",time);}
    String details(String outcome,String reason){
        return "计划 "+String.format(Locale.ROOT,"%tR",planned)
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
