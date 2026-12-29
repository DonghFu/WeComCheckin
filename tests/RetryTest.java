package io.github.donghfu.checkin;

import java.util.TimeZone;
import static io.github.donghfu.checkin.RulesTest.check;
import static io.github.donghfu.checkin.PageTest.*;
import static io.github.donghfu.checkin.StatsTest.*;
import static io.github.donghfu.checkin.RemoteTest.pair;
import static io.github.donghfu.checkin.CalendarTest.day;
import static io.github.donghfu.checkin.Remote.Decision.*;

public class RetryTest {
    public static void main(String[] args){
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        long at=day(28,17,50),tomorrow=day(29,8,48);
        Punch run=new Punch(3,at);
        run.received=at;
        long first=RetryPolicy.next(run,at+30000,0,tomorrow);
        check(first==at+90000);
        check(RetryPolicy.current(1,first,first,at,at,true));
        check(!RetryPolicy.current(1,first,first,at,at,false));
        check(!RetryPolicy.current(1,0,first,at,at,true));
        check(!RetryPolicy.current(1,first,first,at,tomorrow,true));
        check(!RetryPolicy.current(1,first+1,first,at,at,true));
        check(!RetryPolicy.current(0,first,first,at,at,true));
        check(!RetryPolicy.current(3,first,first,at,at,true));
        check(RetryPolicy.onTime(at,first,first));
        check(!RetryPolicy.onTime(at,first,first-1));
        check(!RetryPolicy.onTime(at,first,first+300001));
        check(!RetryPolicy.onTime(at,tomorrow,tomorrow));
        run.retry=1;
        check(run.automaticRetry());
        long second=RetryPolicy.next(run,first+26000,0,tomorrow);
        check(second==first+86000 && RetryPolicy.current(2,second,second,at,at,true));
        check(RetryPolicy.next(run,first+26000,first+11000,tomorrow)==first+131000);
        check(RetryPolicy.next(run,first+26000,0,first+90000)==0);
        check(RetryPolicy.next(run,day(28,23,59),0,tomorrow)==0);
        run.retry=2;
        check(RetryPolicy.next(run,second+10000,0,tomorrow)==0);
        check(run.details("FAILED","超时").contains("自动重试 2/2"));
        Punch qq=new Punch(3,at,Remote.OUT,"session",true);
        qq.received=at;
        check(RetryPolicy.next(qq,at+5000,0,tomorrow)==0);
        run.retry=0;
        run.received=at+300001;
        check(RetryPolicy.next(run,at+310000,0,tomorrow)==0);

        check(RetryPolicy.decide(null,0)==SKIP);
        check(RetryPolicy.decide(pair("正常 (08:10)",null),3)==RETRY);
        check(RetryPolicy.decide(pair("正常 (08:10)",null),0)==RECORDED);
        check(RetryPolicy.decide(pair("缺卡","正常 (18:00)"),0)==SKIP);
        check(RetryPolicy.decide(pair("正常 (08:10)","未打卡"),1)==SKIP);
        check(RetryPolicy.decide(pair("正常 (08:10)","无需打卡"),3)==SKIP);
        check(RetryPolicy.decide(pair("正常 (08:10)","正常 (17:51)"),3)==RECORDED);
        DailyStats split=WeComPage.read(report().add(row("上班","08:00","正常 (07:59)"))
            .add(row("下班","11:30","缺卡")).add(row("上班","13:30","正常 (13:19)"))
            .add(row("下班","17:30","未打卡"))).stats;
        check(RetryPolicy.decide(split,1)==SKIP);
        check(RetryPolicy.decide(split,2)==RECORDED);
        check(RetryPolicy.decide(split,3)==RETRY);
        for(String label:new String[]{"请拍照","人脸识别","确认打卡","刷脸打卡"})
            check(WeComPage.read(screen().add(node("",label,400,50,true))).verification);
        check(!WeComPage.read(screen().add(node("","网络异常",400,50,true))).verification);
        System.out.println(RulesTest.count+" scheduled retry tests passed");
    }
}
