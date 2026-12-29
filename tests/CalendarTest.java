package io.github.donghfu.checkin;
import java.util.*;
import static io.github.donghfu.checkin.RulesTest.check;
public final class CalendarTest {
    static long day(int dec,int h,int m) {
        Calendar c=Calendar.getInstance();c.clear();c.set(2026,11,dec,h,m);return c.getTimeInMillis();
    }
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        Set<String> skip=new HashSet<>();
        int morning=8*60,evening=18*60;
        check(CalendarPlan.next(day(25,19,0),morning,31,skip)==day(28,8,0));
        check(CalendarPlan.next(day(28,8,0),morning,31,skip)==day(29,8,0));
        check(CalendarPlan.next(day(28,8,0),evening,31,skip)==day(28,18,0));
        skip.add("2026-12-28");skip.add("2026-12-29");
        check(CalendarPlan.next(day(25,19,0),morning,31,skip)==day(30,8,0));
        check(CalendarPlan.next(day(28,7,0),evening,31,skip)==day(30,18,0));
        skip.remove("2026-12-28");
        check(CalendarPlan.next(day(28,7,0),morning,31,skip)==day(28,8,0));
        check(CalendarPlan.next(day(28,7,0),morning,0,skip)==0);
        for(int i=0;i<8;i++)skip.add(CalendarPlan.key(day(28+i*7,0,0)));
        check(CalendarPlan.next(day(28,7,0),morning,1,skip)==day(28+8*7,8,0));
        check(CalendarPlan.key(day(32,0,0)).equals("2027-01-01"));
        check(CalendarPlan.next(day(26,7,0),morning,127,skip)==day(26,8,0));
        long due=day(28,19,10),delayed=due+226000;
        check(CalendarPlan.inWindow(due,due));
        check(CalendarPlan.inWindow(due,delayed));
        check(!CalendarPlan.inWindow(due,due-1));
        check(CalendarPlan.inWindow(due,due+300000));
        check(!CalendarPlan.inWindow(due,due+300001));
        check(!CalendarPlan.inWindow(day(28,23,59),day(29,0,1)));
        check(CalendarPlan.currentAlarm(due,due,0,true));
        check(!CalendarPlan.currentAlarm(due,due,due,true));
        check(!CalendarPlan.currentAlarm(due,due,0,false));
        check(!CalendarPlan.currentAlarm(due,day(29,19,10),0,true));
        Punch run=new Punch(3,due);
        run.received=delayed;
        String message=ReplyRules.scheduled(run,"下午下班",Mail.Outcome.UNKNOWN,"核对");
        check(message.contains("计划 19:10") && message.contains("闹钟送达 19:13:46") && message.contains("延迟 226 秒"));
        check(new Punch(3,due,Remote.OUT,"session",false).timing().isEmpty());
        System.out.println(RulesTest.count+" calendar tests passed");
    }
}
