package io.github.donghfu.checkin;

/** QQ chat checks independent of Android. A cached report is never an instruction. */
final class ReplyRules {
    enum Stage { READ, VERIFY, SENT }
    enum Action { WAIT, TYPE, SEND, CONFIRMED, STOP }

    /** One instance per notification. Only an empty field may be filled again. */
    static final class Draft {
        private static final int MAX_REFILLS=3;
        private long emptySince=-1;
        private int writes;
        void resetWait(){emptySince=-1;}
        Action next(Stage stage,boolean authorized,boolean visible,String field,String reply,
                    boolean sendEnabled,long now){
            Action action=decide(stage,true,authorized,visible,field,reply,sendEnabled);
            if(stage==Stage.SENT || action==Action.STOP || !field.isEmpty()){
                resetWait();
                return action;
            }
            // QQ may reset the editor while loading its saved draft, including
            // after ACTION_SET_TEXT has reported success.
            if(emptySince<0)emptySince=now;
            if(now-emptySince<(stage==Stage.READ?1500:400))return Action.WAIT;
            if(writes>=1+MAX_REFILLS)return Action.STOP;
            writes++;
            resetWait();
            return Action.TYPE;
        }
    }

    static Action decide(Stage stage,boolean sameTitle,boolean authorized,boolean replyVisible,
                         String draft,String reply,boolean sendEnabled){
        if(!sameTitle || draft==null || reply.isEmpty())return Action.STOP;
        if(stage==Stage.SENT)
            return draft.isEmpty() && replyVisible?Action.CONFIRMED:Action.WAIT;
        if(!authorized || replyVisible)return Action.STOP;
        if(stage==Stage.READ)return draft.isEmpty()?Action.TYPE:Action.STOP;
        if(!draft.equals(reply))return draft.isEmpty()?Action.WAIT:Action.STOP;
        return sendEnabled?Action.SEND:Action.WAIT;
    }

    static String finalStatus(Stage stage,boolean confirmed,String reason){
        if(stage!=Stage.SENT)return reason;
        return confirmed?"已看到 QQ 发出气泡":"已尝试发送，未确认气泡，请查看 QQ";
    }
    static boolean validTarget(String number){
        return number!=null && number.matches("[1-9][0-9]{4,11}");
    }
    static boolean profileMatches(String target,String label,boolean bound){
        return bound && validTarget(target) && label!=null &&
            ("QQ号："+target).equals(label.trim().replace(':','：'));
    }
    static String scheduled(Punch run,String shift,Mail.Outcome outcome,String reason){
        String state=outcome==Mail.Outcome.SUCCESS?"成功":outcome==Mail.Outcome.FAILED?"失败":"待确认";
        String date=String.format(java.util.Locale.CHINA,"%1$tm月%1$td日",run.planned);
        return message("自动打卡 · "+shift+" · "+state,date+"　"+run.details(outcome.name(),reason));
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
