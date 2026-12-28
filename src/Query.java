package io.github.donghfu.checkin;

import java.util.*;

/** Strict command allowlist. Never copy QQ message text into responses or preferences. */
final class Query {
    static final String PACKAGE="com.tencent.mobileqq";
    static final long FRESH=120000,COOLDOWN=15000;
    static final String ON="自动打卡 开", OFF="自动打卡 关";
    static final String HELP="QQ 私聊指令（每次一条）\n"
        +"状态　设备、计划和休假\n"
        +"结果　刷新今日统计，历史用「结果 昨天」或「结果 本周」\n"
        +"打卡重试　最近到点的时段，也可发「打卡重试 上班」或「打卡重试 下班」\n"
        +"打卡时间 08:30 18:00　单改示例「打卡时间 下班 18:00」\n"
        +"自动打卡 开　或　自动打卡 关";
    static String parse(String text){
        if(text==null || text.length()>64 || text.indexOf('\n')>=0 || text.indexOf('\r')>=0)return null;
        String line=text.replace('　',' ').trim().replaceFirst("^[#＃]","").replaceAll(" +"," ");
        switch(line){
            case "状态":case "结果":case "结果 昨天":case "结果 本周":
            case ON:case OFF:return line;
            default:return Remote.parse(line);
        }
    }
    static boolean control(String command){
        return Remote.edit(command) || Remote.retry(command) || ON.equals(command) || OFF.equals(command);
    }
    static boolean freshControl(long when,long now,long since,long previous){
        return when>=since && when>previous && when<=now+3000 && now-when<=30000;
    }
    // Late retries may receive an explanation, but must never enter RemoteControl.
    static boolean lateRetry(String command,long when,long now,long since,long previous){
        return Remote.retry(command) && when>0 && when>=since && when>previous &&
            now-when>30000 && now-when<=FRESH;
    }
    // Coalesce a batch of expired duplicates. A newly sent retry after expiry is still allowed.
    static boolean duplicateControl(boolean late,long when,long now,long previous){
        return previous>0 && (late?when:now)-previous<30000;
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
        if(cmd.equals("结果 昨天"))start.add(Calendar.DATE,-1);
        int count=cmd.equals("结果 本周")?(start.get(Calendar.DAY_OF_WEEK)+5)%7+1:1;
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
