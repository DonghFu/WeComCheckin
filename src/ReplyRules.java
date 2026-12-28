package io.github.donghfu.checkin;

/** QQ chat checks independent of Android. A cached report is never an instruction. */
final class ReplyRules {
    enum Stage { READ, VERIFY, SENT }
    enum Action { WAIT, TYPE, SEND, CONFIRMED, STOP }

    static Action decide(Stage stage,boolean sameTitle,boolean incoming,boolean replyVisible,
                         String draft,String reply,boolean sendEnabled){
        if(!sameTitle || draft==null || reply.isEmpty())return Action.STOP;
        if(stage==Stage.SENT)
            return draft.isEmpty() && replyVisible?Action.CONFIRMED:Action.WAIT;
        if(!incoming || replyVisible)return Action.STOP;
        if(stage==Stage.READ)return draft.isEmpty()?Action.TYPE:Action.STOP;
        if(!draft.equals(reply))return draft.isEmpty()?Action.WAIT:Action.STOP;
        return sendEnabled?Action.SEND:Action.WAIT;
    }

    static String message(String cmd,String report){
        String title=cmd.equals("结果")?"今日打卡结果":cmd;
        StringBuilder text=new StringBuilder("【打卡助手 · ").append(title).append("】\n");
        int logs=report.indexOf("\n助手执行日志");
        String body=logs<0?report:report.substring(0,logs);
        // Keep the two shifts and plan in the foreground. Long logs stay in the email.
        for(String line:body.split("\n")){
            if(line.isEmpty() || line.equals("助手设置") || line.startsWith("实际时间以企微统计"))continue;
            if(text.length()+line.length()>550){text.append("更多详情请查看邮件。\n");break;}
            text.append(line).append('\n');
        }
        return text.append("\n指令：状态｜结果｜打卡重试｜打卡时间｜自动打卡").toString();
    }
}
