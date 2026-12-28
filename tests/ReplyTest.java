package io.github.donghfu.checkin;

import static io.github.donghfu.checkin.RulesTest.check;
import static io.github.donghfu.checkin.ReplyRules.Action.*;
import static io.github.donghfu.checkin.ReplyRules.Stage.*;
import static io.github.donghfu.checkin.ReplyRules.decide;

public class ReplyTest {
    public static void main(String[] args){
        String reply=ReplyRules.message("状态","电量 50%\n计划已开启");
        check(reply.contains("电量 50%") && reply.contains("计划已开启"));
        check(decide(READ,true,true,false,"",reply,false)==TYPE);
        check(decide(READ,true,true,false,"旧草稿",reply,true)==STOP);
        check(decide(READ,true,false,false,"",reply,false)==STOP);
        check(decide(READ,true,true,true,"",reply,false)==STOP);
        check(decide(VERIFY,true,true,false,reply,reply,false)==WAIT);
        check(decide(VERIFY,true,true,false,reply,reply,true)==SEND);
        check(decide(VERIFY,true,false,false,reply,reply,true)==STOP);
        check(decide(VERIFY,true,true,false,"用户修改了文本",reply,true)==STOP);
        check(decide(VERIFY,true,true,true,reply,reply,true)==STOP);
        check(decide(SENT,true,false,true,"",reply,false)==CONFIRMED);
        for(ReplyRules.Stage stage:ReplyRules.Stage.values()){
            check(decide(stage,false,true,false,reply,reply,true)==STOP);
            check(decide(stage,true,true,false,null,reply,true)==STOP);
        }
        for(boolean incoming:new boolean[]{true,false})for(boolean visible:new boolean[]{true,false})
            for(String draft:new String[]{"",reply,"新草稿"})for(boolean enabled:new boolean[]{true,false})
                check(decide(SENT,true,incoming,visible,draft,reply,enabled)!=SEND);
        String report="刷新失败 · 缓存\n上次同步 10:00\n上班 · 正常　实际 08:25\n下班 · 未显示打卡记录\n助手执行日志\n旧日志";
        String summary=ReplyRules.message("结果",report);
        check(summary.contains("缓存") && summary.contains("10:00"));
        check(summary.contains("08:25") && summary.contains("未显示打卡记录"));
        check(!summary.contains("旧日志"));
        for(String cmd:new String[]{"状态","结果","结果 昨天","结果 本周","打卡重试 上班","自动打卡 开","打卡时间 08:30 18:00"}){
            String message=ReplyRules.message(cmd,"计划已开启");
            check(message.contains("计划已开启") && Query.parse(message)==null);
            check(message.contains("打卡重试") && message.contains("自动打卡"));
        }
        String longReply=ReplyRules.message("结果 本周",new String(new char[1200]).replace('\0','长'));
        check(longReply.length()<650 && longReply.contains("邮件"));
        System.out.println(RulesTest.count+" reply tests passed");
    }
}
