package io.github.donghfu.checkin;

import java.util.*;
import java.util.regex.*;

/** Strict command allowlist. Never copy QQ message text into responses or preferences. */
final class Query {
    static final String PACKAGE="com.tencent.mobileqq";
    static final long FRESH=120000,COOLDOWN=15000;
    static final String HELP="可发送的指令（任选一条）\n"
        +"#打卡结果　#设置打卡时间　#实际打卡时间\n"
        +"#昨天　#本周　#计划　#休假\n"
        +"#状态　#电量　#网络　#诊断　#版本　#帮助\n"
        +"#启动自动打卡　#停止自动打卡（需先在手机允许）\n"
        +"#再次打卡　#再次上班打卡　#再次下班打卡\n"
        +"#设置上班时间 08:30　#设置下班时间 18:00\n"
        +"#设置打卡时间 08:30 18:00（时间为示例）\n"
        +"可省略 #。不带时间只查询。重试和改时间需先在手机允许。";
    private static final Pattern COMMAND=Pattern.compile(
        "^(?:#|＃)?(?:查看|查询)?(状态|电量|网络|打卡结果|打卡时间|设置打卡时间|已设置的打卡时间|实际打卡时间|昨天|本周|计划|休假|诊断|版本|帮助)$");
    static String parse(String text){
        if(text==null || text.length()>64)return null;
        if(text.indexOf('\n')>=0 || text.indexOf('\r')>=0)return null;
        String line=text.trim();
        String action=Remote.parse(line);
        if(action!=null)return action;
        if(line.matches("[#＃]?(启动|停止)自动打卡"))return line.substring(line.length()-6);
        Matcher m=COMMAND.matcher(line);
        if(!m.matches())return null;
        String command=m.group(1);
        if(command.equals("打卡时间") || command.equals("已设置的打卡时间"))return "设置打卡时间";
        return command;
    }
    static boolean control(String command){
        return Remote.edit(command) || Remote.retry(command) || "启动自动打卡".equals(command) || "停止自动打卡".equals(command);
    }
    static boolean freshControl(long when,long now,long since,long previous){
        return when>=since && when>previous && when<=now+3000 && now-when<=30000;
    }
    static boolean matchesSender(String binding,String hash){
        return binding!=null && !binding.isEmpty() && binding.equals(hash);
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
            Object lines=days.get(date+".stats");
            if(lines==null)lines=days.get(date);
            out.append(date).append("\n").append(lines==null?"没有本机任务记录":lines).append("\n");
        }
        return out.append("仅含升级后助手记录的结果，请以企微记录为准。").toString();
    }
}
