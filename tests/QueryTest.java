package io.github.donghfu.checkin;

import java.util.*;
import static io.github.donghfu.checkin.RulesTest.check;

public class QueryTest {
    public static void main(String[] args){
        for(String q:new String[]{"状态","结果","结果 昨天","结果 本周","自动打卡 开","自动打卡 关"}){
            check(q.equals(Query.parse("#"+q)));
            check(q.equals(Query.parse(q)));
            check(Query.control(q)==q.startsWith("自动打卡 "));
        }
        check("结果 昨天".equals(Query.parse("＃结果　昨天")));
        check(Query.HELP.split("\n").length==6);
        for(String old:new String[]{"电量","网络","打卡结果","昨天","本周","计划","休假","诊断","版本","帮助",
                "实际打卡时间","设置打卡时间","启动自动打卡","停止自动打卡","打卡时间","已设置的打卡时间",
                "查看状态","查询状态","再次打卡","再次上班打卡","再次下班打卡","立即打卡","重试打卡",
                "重试上班打卡","立即下班打卡","调整上班时间 08:30","设置打卡时间 08:30 18:00",
                "设置下班时间 18:00","设置上班时间 08:30","修改下班打卡时间 18:00"}){
            check(Query.parse(old)==null);
            check(Query.parse("#"+old)==null);
        }
        for(String q:new String[]{"自动打卡","自动打卡 开关","自动打卡开","结果 下班","请打卡重试",
                "状态 结果","打卡","打卡重试 今天","群友: 结果","查询自动打卡 开","自动打卡 开!",
                "#状态\n#结果","#发邮件","#修改邮箱","",null})
            check(Query.parse(q)==null);
        check(!Query.matchesSender(null,"a"));
        check(!Query.matchesSender("a","b"));
        check(Query.matchesSender("a","a"));
        check(Query.freshControl(50000,50001,10000,49999));
        check(!Query.freshControl(50000,50001,10000,50000));
        check(!Query.freshControl(50000,90000,10000,40000));
        check(!Query.freshControl(50000,50001,50001,40000));
        check(Query.duplicateControl(true,126000,200000,109000));
        check(!Query.duplicateControl(true,139000,200000,109000));
        check(!Query.duplicateControl(false,199999,200000,126000));
        check(Query.duplicateControl(false,199999,200000,185000));
        for(String retry:new String[]{"打卡重试","打卡重试 上班","打卡重试 下班"}){
            long sent=200000,previous=100000;
            check(Query.freshControl(sent,sent+30000,1000,previous));
            check(!Query.lateRetry(retry,sent,sent+30000,1000,previous));
            for(long delay:new long[]{30001,74000,91000,120000}){
                check(!Query.freshControl(sent,sent+delay,1000,previous));
                check(Query.lateRetry(retry,sent,sent+delay,1000,previous));
            }
            check(!Query.lateRetry(retry,sent,sent+120001,1000,previous));
            check(!Query.lateRetry(retry,sent,sent+74000,sent+1,previous));
            check(!Query.lateRetry(retry,sent,sent+74000,1000,sent));
            check(!Query.lateRetry(retry,0,60000,0,0));
        }
        for(String cmd:new String[]{"自动打卡 开","自动打卡 关","打卡时间 08:30 18:00","状态","结果","打卡时间"})
            check(!Query.lateRetry(cmd,200000,270000,1000,100000));
        check("张三".equals(Query.sender("张三(2条新消息)")));
        check("张三".equals(Query.sender("张三（99+条新消息）")));
        check("张三".equals(Query.sender("张三")));
        check(Query.sender("QQ").isEmpty() && Query.sender(null).isEmpty());
        check(Query.sender("2条新消息").isEmpty());
        long now=1000000;
        String qq=Query.PACKAGE;
        check(Query.accept(qq,false,now,now,now-5000,0,0));
        check(!Query.accept(qq,true,now,now,0,0,0));
        check(!Query.accept("other",false,now,now,0,0,0));
        check(!Query.accept(qq,false,now-120001,now,0,0,0));
        check(!Query.accept(qq,false,now,now,now+5000,0,0));
        check(!Query.accept(qq,false,now,now,0,now,0));
        check(!Query.accept(qq,false,now,now,0,0,now-1000));
        Calendar day=new GregorianCalendar(2027,0,1);
        Map<String,String> map=new HashMap<>();
        map.put("2026-12-31","上班成功");
        check(Query.span(day,"结果 昨天",map).contains("上班成功"));
        check(Query.span(day,"结果 本周",map).contains("2026-12-28"));
        check(!Query.span(day,"结果 本周",map).contains("2026-12-27"));
        check(Query.span(day,"结果",map).contains("没有本机任务记录"));
        check(!Query.span(day,"结果",map).contains("上班成功"));
        check(!Query.result("UNKNOWN").contains("成功"));
        Mail.Notice n=new Mail.Notice("状态","电量 50%\n网络",now);
        check(n.body.contains("电量 50%") && n.body.contains("网络"));
        for(Mail.Notice notice:new Mail.Notice[]{n,new Mail.Notice(Mail.Outcome.FAILED,1,"未识别",now)}){
            check(notice.body.contains("## QQ 私聊指令"));
            for(String command:new String[]{"状态","结果","打卡重试","打卡时间 08:30 18:00","自动打卡 开"}){
                check(notice.body.contains("`"+command+"`"));
                check(notice.html.contains(">"+command+"</code>"));
            }
        }
        check(Punch.pending(999,now,false,true).contains("已停止"));
        check(Punch.pending(999,now,true,false).contains("今日不执行"));
        Punch a=new Punch(0,now),b=new Punch(3,now);
        check(a.direction==1 && b.direction==2);
        a.clicked=now+500;
        check(a.details("UNKNOWN","待确认").contains("企微实际时间 未读取到"));
        check(b.details("FAILED","失败").contains("助手点击 未点击"));
        System.out.println(RulesTest.count+" query tests passed");
    }
}
