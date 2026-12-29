package io.github.donghfu.checkin;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import static io.github.donghfu.checkin.RulesTest.check;
import static io.github.donghfu.checkin.PageTest.*;

public class StatsTest {
    static AccessibilityNodeInfo row(String label,String required,String result){
        AccessibilityNodeInfo details=node("noi","",750,180,false)
            .add(node("idd","",760,60,false).add(node("idb",label,765,50,false)));
        if(result!=null)details.add(node("","",820,60,false).add(node("n64",result,825,45,false)));
        return node("lr2","",740,200,true)
            .add(node("n1k","",740,100,false).add(node("dgt",required,750,60,false))).add(details);
    }
    static AccessibilityNodeInfo report(){return report(42);}
    static AccessibilityNodeInfo report(int cells){
        Calendar now=Calendar.getInstance();
        AccessibilityNodeInfo grid=node("grid","",420,180,false);
        for(int i=0;i<cells;i++)grid.add(node("","",420,50,true));
        return screen().add(node("o7i","统计",110,60,true))
            .add(node("au9",String.format(Locale.CHINA,"%1$tY年%1$tm月",now),220,50,false))
            .add(node("c0s","日",395,25,false))
            .add(node("c1o","",415,200,false).add(grid))
            .add(node("nye","上下班打卡（工时-）",675,50,false));
    }
    public static void main(String[] args){
        check(DailyStats.index(new GregorianCalendar(2025,5,1))==0);
        check(DailyStats.index(new GregorianCalendar(2024,1,29))==32);
        AccessibilityNodeInfo toggle=node("c0b","",570,48,true).add(node("c0c","",580,26,false));
        DailyStats week=WeComPage.read(report(7).add(toggle)).stats;
        check(week.canExpand() && week.today==null && week.expand==toggle && !week.valid());
        check(toggle.clicks==0);
        check(!WeComPage.read(report(7)).stats.canExpand());
        check(!WeComPage.read(report(7).add(node("c0b","",570,48,true))).stats.canExpand());
        check(!WeComPage.read(report(42).add(toggle)).stats.canExpand());
        check(!WeComPage.read(report(14).add(toggle)).stats.canExpand());
        check(!WeComPage.read(report(7).add(toggle).add(toggle)).stats.canExpand());
        DailyStats missing=WeComPage.read(report().add(row("上班","08:30","未打卡  |  处理异常"))
            .add(row("下班","17:30",null))).stats;
        check(missing.valid() && missing.forSlot(0).status.equals("未打卡") && missing.forSlot(0).actual.isEmpty());
        check(DailyStats.decode("上班","08:30","迟到（08:50）｜处理异常").actual.equals("08:50"));
        check(DailyStats.decode("上班","08:30","未打卡 | 其他") == null);
        check(DailyStats.decode("上班","08:30","| 处理异常") == null);
        DailyStats s=WeComPage.read(report().add(row("上班","08:00","正常 (08:17)"))
            .add(row("下班(晚到晚走 i)","18:17",null))).stats;
        check(s.valid());
        check(s.forSlot(0).actual.equals("08:17"));
        check(s.forSlot(3).actual.isEmpty());
        check(s.forSlot(3).required.equals("18:17"));
        check(!s.summary().contains("实际 18:17"));
        check(s.today!=null && s.today.clicks==0);
        DailyStats done=WeComPage.read(report().add(row("上班","08:00","迟到（08:19）"))
            .add(row("下班","18:00","正常 (18:22)"))).stats;
        check(done.valid() && done.forSlot(3).actual.equals("18:22"));
        check(done.forSlot(0).status.equals("迟到"));
        check(!WeComPage.read(report().add(row("上班","08:00",null))).stats.valid());
        check(!WeComPage.read(report().add(row("上班","08:00","09:31"))
            .add(row("下班","18:00",null))).stats.valid());
        check(DailyStats.decode("下班","17:30","正常 (28:10)")==null);
        check(DailyStats.decode("下班","17:30","未打卡").actual.isEmpty());
        check(DailyStats.decode("下班","17:30","缺卡").status.equals("缺卡"));
        check(DailyStats.decode("其他","17:30","正常 (17:42)")==null);
        DailyStats split=WeComPage.read(report().add(row("上班","08:00","正常 (07:59)"))
            .add(row("下班","11:30","正常 (11:31)")).add(row("上班","13:30","正常 (13:19)"))
            .add(row("下班","17:30","正常 (18:02)"))).stats;
        check(split.valid() && split.forSlot(1).actual.equals("11:31") && split.forSlot(3).actual.equals("18:02"));
        AccessibilityNodeInfo tab=node("n0k","",2110,80,true).add(node("aua","统计",0,0,false));
        WeComPage a=WeComPage.read(screen().add(node("o7i","打卡",111,60,true)).add(tab));
        check(a.statsTab==tab && a.button==null);
        System.out.println(RulesTest.count+" stats tests passed");
    }
}
