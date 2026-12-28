package io.github.donghfu.checkin;

import java.util.*;
import static io.github.donghfu.checkin.RulesTest.check;

public class QueryTest {
    public static void main(String[] args){
        String code="0123456789";
        for(String q:new String[]{"状态","电量","网络","打卡结果","昨天","本周","计划","休假","诊断","版本","帮助"}){
            check(q.equals(Query.parse("#"+q+" "+code,code)));
        }
        check("电量".equals(Query.parse("查看电量 "+code,code)));
        check("打卡结果".equals(Query.parse("＃打卡结果　"+code,code)));
        for(String q:new String[]{"#电量","#状态 9876543210","#电量0123456789","#打卡 0123456789",
            "小明: #状态 0123456789","#电量 0123456789 x","#状态 0123456789\n#计划 0123456789",
            "#发邮件 0123456789","#修改邮箱 0123456789","#查看 0123456789",null})
            check(Query.parse(q,code)==null);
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
        check(Query.span(day,"昨天",map).contains("上班成功"));
        check(Query.span(day,"本周",map).contains("2026-12-28"));
        check(!Query.span(day,"本周",map).contains("2026-12-27"));
        check(Query.span(day,"打卡结果",map).contains("没有本机任务记录"));
        check(!Query.span(day,"打卡结果",map).contains("上班成功"));
        check(!Query.result("UNKNOWN").contains("成功"));
        Mail.Notice n=new Mail.Notice("状态","电量 50%\n网络",now);
        check(n.body.contains("电量 50%\r\n网络") && !n.body.contains(code));
        System.out.println(RulesTest.count+" query tests passed");
    }
}
