package io.github.donghfu.checkin;

/** Scheduled operations only. A manual QQ command never creates a new alarm. */
final class RetryPolicy {
    static final int MAX=2;
    static final long DELAY=60000L, CLICK_GAP=120000L, NEXT_GUARD=105000L;

    static long next(Punch run,long now,long lastClick,long nextSlot){
        if(run.remote() || run.retry>=MAX || !CalendarPlan.inWindow(run.planned,run.received)
                || now<run.received || lastClick>now)return 0;
        long due=Math.max(now+DELAY,lastClick+CLICK_GAP);
        if(!CalendarPlan.key(run.planned).equals(CalendarPlan.key(due)) ||
                (nextSlot>0 && nextSlot<=due+NEXT_GUARD))return 0;
        return due;
    }

    static boolean current(int retry,long expected,long due,long planned,long handled,boolean enabled){
        return enabled && planned>0 && planned==handled && retry>=1 && retry<=MAX &&
            due>planned && due==expected;
    }

    static boolean onTime(long planned,long due,long now){
        return CalendarPlan.inWindow(due,now) && CalendarPlan.key(planned).equals(CalendarPlan.key(now));
    }

    static Remote.Decision decide(DailyStats stats,int slot){
        if(stats==null || !stats.valid() || slot<0 || slot>3)return Remote.Decision.SKIP;
        if(stats.entries.size()==2 && slot!=0 && slot!=3)return Remote.Decision.SKIP;
        DailyStats.Entry row=stats.forSlot(slot);
        if(!row.actual.isEmpty())return Remote.Decision.RECORDED;
        if(!row.status.matches("未显示打卡记录|未打卡|缺卡|待打卡"))return Remote.Decision.SKIP;
        for(int i=slot+1;i<stats.entries.size();i++)
            if(!stats.forSlot(i).actual.isEmpty())return Remote.Decision.SKIP;
        return Remote.Decision.RETRY;
    }
}
