package io.github.donghfu.checkin;

import java.util.regex.*;

/** Only explicit commands. No free-form text is forwarded or executed. */
final class Remote {
    static final String AUTO="再次打卡", IN="再次上班打卡", OUT="再次下班打卡";
    static final String BOTH="设置打卡时间 ", START="设置上班时间 ", END="设置下班时间 ";
    private static final String TIME="([01]?[0-9]|2[0-3]):([0-5][0-9])";
    private static final Pattern PAIR=Pattern.compile("(?:设置|修改|调整)打卡时间 *"+TIME+" +"+TIME);
    private static final Pattern SINGLE=Pattern.compile("(?:设置|修改|调整)(上班|下班)(?:打卡)?时间 *"+TIME);
    private static int minute(Matcher m,int i){
        return Integer.parseInt(m.group(i))*60+Integer.parseInt(m.group(i+1));
    }
    static String parse(String line){
        String s=line.replaceFirst("^[#＃]","").replace('：',':').replace('　',' ');
        if(s.matches("(再次|立即|重试)打卡"))return AUTO;
        if(s.matches("(再次|立即|重试)上班打卡"))return IN;
        if(s.matches("(再次|立即|重试)下班打卡"))return OUT;
        Matcher m=PAIR.matcher(s);
        if(m.matches())return BOTH+Punch.hm(minute(m,1))+" "+Punch.hm(minute(m,3));
        m=SINGLE.matcher(s);
        if(m.matches())return ("上班".equals(m.group(1))?START:END)+Punch.hm(minute(m,2));
        return null;
    }
    static boolean retry(String s){return AUTO.equals(s)||IN.equals(s)||OUT.equals(s);}
    static boolean edit(String s){
        return s!=null && (s.startsWith(BOTH)||s.startsWith(START)||s.startsWith(END));
    }
    static int slot(String cmd,int now,int start,int end){
        if(IN.equals(cmd))return 0;
        if(OUT.equals(cmd))return 3;
        if(!AUTO.equals(cmd) || start>=end || now<start)return -1;
        return now>=end?3:0;
    }
    static int[] changes(String cmd,int[] times){
        int[] result=times.clone();
        Matcher m=PAIR.matcher(cmd);
        if(m.matches()){result[0]=minute(m,1);result[3]=minute(m,3);}
        else {
            m=SINGLE.matcher(cmd);
            if(!m.matches())return null;
            result["上班".equals(m.group(1))?0:3]=minute(m,2);
        }
        return result[0]<result[3]?result:null;
    }
    enum Decision { SKIP, RECORDED, RETRY }
    static Decision decide(DailyStats stats,int slot){
        if(stats==null || !stats.valid() || stats.entries.size()!=2 || (slot!=0 && slot!=3))
            return Decision.SKIP;
        DailyStats.Entry row=stats.forSlot(slot);
        if(!row.actual.isEmpty())return Decision.RECORDED;
        if(!row.status.matches("未显示打卡记录|未打卡|缺卡|待打卡"))return Decision.SKIP;
        // If check-out already exists, never attempt a new check-in on that day.
        if(slot==0 && !stats.forSlot(3).actual.isEmpty())return Decision.SKIP;
        return Decision.RETRY;
    }
}
