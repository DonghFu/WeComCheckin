package io.github.donghfu.checkin;

import java.util.*;
import java.util.regex.*;

/** Read-only protocol. Never copy QQ message text into responses or preferences. */
final class Query {
    static final String PACKAGE="com.tencent.mobileqq";
    static final long FRESH=120000,COOLDOWN=15000;
    static final String HELP="可用查询：#状态、#电量、#网络、#打卡结果、#昨天、#本周、#计划、#休假、#诊断、#版本、#帮助。每条指令后加一个空格和本机查询码。";
    private static final Pattern COMMAND=Pattern.compile(
        "^(?:#|＃|查看)(状态|电量|网络|打卡结果|昨天|本周|计划|休假|诊断|版本|帮助)[ 　]+([0-9]{10})$");
    static String parse(String text,String code){
        if(text==null || text.length()>64 || code==null)return null;
        Matcher m=COMMAND.matcher(text.trim());
        return m.matches() && code.equals(m.group(2)) ? m.group(1):null;
    }
    static String sender(String title){
        if(title==null || title.length()>150)return "";
        String name=title.trim().replaceFirst("\\s*[（(]\\d+\\+?条新消息[）)]$","").trim();
        if(name.isEmpty() || name.equalsIgnoreCase("QQ") || name.matches(".*[0-9]+条新消息.*")
           || name.contains("群消息") || name.contains("\n") || name.contains("\r"))return "";
        return name;
    }
    static boolean accept(String pkg,boolean multiple,long post,long now,long enabledAt,long last,long lastSent){
        return PACKAGE.equals(pkg) && !multiple && post>=enabledAt && post>last && post<=now+3000
            && now-post<=FRESH && (lastSent==0 || now-lastSent>=COOLDOWN);
    }
    static String result(String outcome){
        if("SUCCESS".equals(outcome))return "识别到成功提示";
        if("FAILED".equals(outcome))return "任务失败";
        return "结果待确认";
    }
    static String span(Calendar today,String cmd,Map<String,?> days){
        Calendar start=(Calendar)today.clone();
        if(cmd.equals("昨天"))start.add(Calendar.DATE,-1);
        int count=cmd.equals("本周")?(start.get(Calendar.DAY_OF_WEEK)+5)%7+1:1;
        start.add(Calendar.DATE,1-count);
        StringBuilder out=new StringBuilder();
        for(int i=0;i<count;i++,start.add(Calendar.DATE,1)){
            String date=CalendarPlan.key(start);
            Object lines=days.get(date);
            out.append(date).append("\n").append(lines==null?"没有本机任务记录":lines).append("\n");
        }
        return out.append("仅含升级后助手记录的结果，请以企微记录为准。").toString();
    }
}
