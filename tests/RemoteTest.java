package io.github.donghfu.checkin;

import java.util.*;
import static io.github.donghfu.checkin.RulesTest.check;
import static io.github.donghfu.checkin.StatsTest.*;

public class RemoteTest {
    static DailyStats pair(String in,String out){
        return WeComPage.read(report().add(row("上班","08:00",in)).add(row("下班","18:00",out))).stats;
    }
    public static void main(String[] args){
        for(String cmd:new String[]{"再次上班打卡","再次下班打卡","再次打卡","设置打卡时间 08:30 18:00",
                "设置上班时间 08:30","设置下班时间 18:00"}){
            check(cmd.equals(Query.parse("#"+cmd)));
            check(Query.control(Query.parse(cmd)));
            check(Query.HELP.contains(cmd));
        }
        check("设置上班时间 08:04".equals(Query.parse("＃修改上班打卡时间8：04")));
        check("设置下班时间 23:59".equals(Query.parse("调整下班时间　23:59")));
        check(Remote.IN.equals(Query.parse("立即上班打卡")));
        check(Remote.OUT.equals(Query.parse("重试下班打卡")));
        check(!Query.control(Query.parse("设置打卡时间")));
        for(String bad:new String[]{"设置打卡时间 08:00","设置下班时间 24:00","设置上班时间 7:60",
                "设置上班时间 7:6","设置下班时间 18:30:00","上班打卡","更新打卡","重试上班打卡!",
                "查看再次打卡","群友: 再次打卡","再次打卡\n设置上班时间 08:00","确认打卡","再次打卡\n",
                "修改上班时间 -3:15","修改上班时间 08:05 明天","设置打卡时间 08:10 18:20 19:30"})
            check(Query.parse(bad)==null);
        int[] old={540,720,810,1080};
        check(Arrays.equals(Remote.changes(Query.parse("调整上班时间 08:10"),old),new int[]{490,720,810,1080}));
        check(Arrays.equals(Remote.changes(Query.parse("调整下班时间 18:20"),old),new int[]{540,720,810,1100}));
        check(Arrays.equals(Remote.changes(Query.parse("设置打卡时间 00:00 23:59"),old),new int[]{0,720,810,1439}));
        check(Remote.changes("设置打卡时间 17:00 07:00",old)==null);
        check(Remote.changes("设置下班时间 09:00",old)==null);
        check(old[0]==540 && old[3]==1080);
        check(Remote.slot(Remote.AUTO,539,540,1080)==-1);
        check(Remote.slot(Remote.AUTO,540,540,1080)==0);
        check(Remote.slot(Remote.AUTO,1079,540,1080)==0);
        check(Remote.slot(Remote.AUTO,1080,540,1080)==3);
        check(Remote.slot(Remote.IN,1090,540,1080)==0);
        check(Remote.slot(Remote.OUT,1079,540,1080)==3);
        check(Remote.decide(null,0)==Remote.Decision.SKIP);
        DailyStats in=pair("正常 (08:02)",null);
        check(Remote.decide(in,0)==Remote.Decision.RECORDED);
        check(Remote.decide(in,3)==Remote.Decision.RETRY);
        check(Remote.decide(pair("未打卡",null),0)==Remote.Decision.RETRY);
        check(Remote.decide(pair("缺卡","正常 (18:01)"),0)==Remote.Decision.SKIP);
        check(Remote.decide(pair("迟到 (08:32)","早退 (17:59)"),3)==Remote.Decision.RECORDED);
        check(Remote.decide(pair("迟到 (08:32)","早退 (17:59)"),0)==Remote.Decision.RECORDED);
        check(Remote.decide(pair("无需打卡",null),0)==Remote.Decision.SKIP);
        check(Remote.decide(pair(null,"未到时间"),3)==Remote.Decision.SKIP);
        check(Remote.decide(pair(null,"未知"),3)==Remote.Decision.SKIP);
        check(Remote.decide(in,1)==Remote.Decision.SKIP);
        in.monthMatches=false;
        check(Remote.decide(in,3)==Remote.Decision.SKIP);
        Punch retry=new Punch(3,System.currentTimeMillis(),Remote.OUT,"session",true);
        check(retry.remote() && retry.restore && retry.direction==2);
        check(retry.details("FAILED","未点击").contains("QQ 重试请求"));
        check(!new Punch(0,System.currentTimeMillis()).remote());
        System.out.println(RulesTest.count+" remote tests passed");
    }
}
