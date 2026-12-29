package io.github.donghfu.checkin;

import java.util.Calendar;
import java.util.Locale;
import java.util.Set;

/** Local civil dates: a trip or a timezone change does not turn a day off into a UTC instant. */
final class CalendarPlan {
    static final int GRACE_MINUTES=5;
    static boolean inWindow(long planned,long received){
        return planned>0 && received>=planned && received-planned<=GRACE_MINUTES*60000L &&
            key(planned).equals(key(received));
    }
    static boolean currentAlarm(long planned,long due,long handled,boolean armed){
        return armed && planned>0 && planned==due && planned!=handled;
    }
    static String key(Calendar day) {
        return String.format(Locale.ROOT,"%04d-%02d-%02d",day.get(Calendar.YEAR),
            day.get(Calendar.MONTH)+1,day.get(Calendar.DAY_OF_MONTH));
    }
    static String key(long ms){
        Calendar day=Calendar.getInstance();
        day.setTimeInMillis(ms);
        return key(day);
    }
    static boolean eligible(Calendar day,int mask,Set<String> excluded) {
        int weekday=(day.get(Calendar.DAY_OF_WEEK)+5)%7;
        return (mask & (1<<weekday))!=0 && !excluded.contains(key(day));
    }
    static long next(long now,int minutes,int mask,Set<String> excluded) {
        if((mask & 127)==0 || minutes<0 || minutes>=1440)return 0;
        Calendar time=Calendar.getInstance();
        time.setTimeInMillis(now);
        // In the worst case a single eligible weekday is excluded for N consecutive weeks.
        int limit=7*(excluded.size()+1);
        for(int i=0;i<=limit;i++,time.add(Calendar.DATE,1)){
            time.set(Calendar.HOUR_OF_DAY,minutes/60);
            time.set(Calendar.MINUTE,minutes%60);
            time.set(Calendar.SECOND,0);
            time.set(Calendar.MILLISECOND,0);
            if(time.getTimeInMillis()>now && time.get(Calendar.HOUR_OF_DAY)==minutes/60 &&
                time.get(Calendar.MINUTE)==minutes%60 && eligible(time,mask,excluded))
                return time.getTimeInMillis();
        }
        return 0;
    }
}
