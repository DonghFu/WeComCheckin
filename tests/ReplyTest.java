package io.github.donghfu.checkin;

import static io.github.donghfu.checkin.RulesTest.check;
import static io.github.donghfu.checkin.ReplyRules.Action.*;
import static io.github.donghfu.checkin.ReplyRules.Stage.*;
import static io.github.donghfu.checkin.ReplyRules.decide;

public class ReplyTest {
    private static void drafts(String reply){
        ReplyRules.Draft d=new ReplyRules.Draft();
        check(d.next(READ,true,false,"",reply,false,0)==WAIT);
        check(d.next(READ,true,false,"",reply,false,1499)==WAIT);
        check(d.next(READ,true,false,"",reply,false,1500)==TYPE);
        check(d.next(VERIFY,true,false,"",reply,true,1900)==WAIT);
        check(d.next(VERIFY,true,false,"",reply,true,2299)==WAIT);
        check(d.next(VERIFY,true,false,"",reply,true,2300)==TYPE);
        check(d.next(VERIFY,true,false,reply,reply,true,2700)==SEND);
        for(long now=3100;now<7100;now+=400)
            check(d.next(SENT,true,false,"",reply,true,now)==WAIT);
        check(d.next(SENT,false,true,"",reply,false,7100)==CONFIRMED);

        d=new ReplyRules.Draft();
        check(d.next(READ,true,false,"",reply,false,0)==WAIT);
        d.resetWait();
        check(d.next(READ,true,false,"",reply,false,1600)==WAIT);
        check(d.next(READ,true,false,"",reply,false,3100)==TYPE);
        for(int i=0;i<4;i++){
            check(d.next(VERIFY,true,false,"",reply,false,3500+i*800)==WAIT);
            check(d.next(VERIFY,true,false,"",reply,false,3900+i*800)==(i<3?TYPE:STOP));
        }
        d=new ReplyRules.Draft();
        check(d.next(READ,true,false,"",reply,false,0)==WAIT);
        check(d.next(READ,true,false,"恢复的草稿",reply,true,1500)==STOP);
        check(d.next(VERIFY,true,false,"用户输入",reply,true,1900)==STOP);
        check(d.next(VERIFY,false,false,"",reply,true,2300)==STOP);
        check(d.next(VERIFY,true,true,"",reply,true,2700)==STOP);
        check(d.next(VERIFY,true,false,"",reply,false,3100)==WAIT);
        check(d.next(VERIFY,true,false,reply,reply,false,3500)==WAIT);
        check(d.next(VERIFY,true,false,"",reply,false,3900)==WAIT);
        check(d.next(VERIFY,true,false,reply,reply,true,4300)==SEND);
    }
    public static void main(String[] args){
        String reply=ReplyRules.message("状态","电量 50%\n计划已开启");
        drafts(reply);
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
        check(ReplyRules.finalStatus(READ,false,"已取消").equals("已取消"));
        check(ReplyRules.finalStatus(VERIFY,false,"已有草稿").equals("已有草稿"));
        check(ReplyRules.finalStatus(SENT,false,"回复已取消").contains("未确认"));
        check(ReplyRules.finalStatus(SENT,true,"").contains("已看到"));
        for(String bad:new String[]{"","1234","012345","1234567890123","12345&x","１２３４５",null})
            check(!ReplyRules.validTarget(bad));
        check(ReplyRules.profileMatches("123456","QQ号：123456",true));
        check(ReplyRules.profileMatches("123456","QQ号:123456",true));
        check(!ReplyRules.profileMatches("123456","QQ号：1234567",true));
        check(!ReplyRules.profileMatches("123456","QQ号：123456",false));
        check(!ReplyRules.profileMatches("123456","群号：123456",true));
        check(!ReplyRules.profileMatches("123456",null,true));
        for(int slot:new int[]{0,3}){
            Punch task=new Punch(slot,System.currentTimeMillis());
            String shift=slot==0?"上午上班":"下午下班";
            for(Mail.Outcome result:new Mail.Outcome[]{Mail.Outcome.SUCCESS,Mail.Outcome.FAILED,Mail.Outcome.UNKNOWN}){
                task.recorded=result==Mail.Outcome.SUCCESS?"08:49":"";
                String out=ReplyRules.scheduled(task,shift,result,"核对结果");
                check(out.contains(shift) && out.contains("自动打卡") && out.contains("计划 "));
                check(out.contains(result==Mail.Outcome.SUCCESS?"成功":result==Mail.Outcome.FAILED?"失败":"待确认"));
                check(out.contains(task.recorded.isEmpty()?"未读取到":"08:49"));
                check(out.contains("指令") && out.contains("核对结果") && Query.parse(out)==null);
                check(decide(READ,true,false,false,"",out,true)==STOP);
                check(decide(READ,true,true,false,"草稿",out,true)==STOP);
                check(decide(READ,true,true,false,"",out,true)==TYPE);
                check(decide(VERIFY,true,true,false,out,out,true)==SEND);
                check(decide(SENT,true,true,false,out,out,true)==WAIT);
            }
        }
        System.out.println(RulesTest.count+" reply tests passed");
    }
}
