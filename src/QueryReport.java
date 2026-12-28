package io.github.donghfu.checkin;

import android.content.*;
import android.os.*;
import android.net.*;
import java.util.*;

final class QueryReport {
    private static SharedPreferences history(Context c){
        return c.getSharedPreferences("query_results",Context.MODE_PRIVATE);
    }
    static void record(Context c,Punch run,String detail){
        Calendar date=Calendar.getInstance();date.setTimeInMillis(run.planned);
        String key=CalendarPlan.key(date);
        SharedPreferences h=history(c);
        String entry=Schedule.NAMES[run.slot]+" · "+detail;
        String old=h.getString(key,"");
        SharedPreferences.Editor edit=h.edit().putString(key,old.isEmpty()?entry:old+"\n"+entry)
            .putString(key+"."+run.slot,entry);
        date.add(Calendar.DATE,-6);
        String limit=CalendarPlan.key(date);
        for(String k:h.getAll().keySet())if(k.compareTo(limit)<0)edit.remove(k);
        edit.apply();
    }
    static void cache(Context c,DailyStats stats){
        long now=System.currentTimeMillis();
        SharedPreferences h=history(c);
        String key=CalendarPlan.key(now);
        Calendar cut=Calendar.getInstance();cut.add(Calendar.DATE,-6);
        String min=CalendarPlan.key(cut);
        SharedPreferences.Editor e=h.edit().putString(key+".stats",stats.summary())
            .putLong(key+".synced",now);
        for(int slot:new int[]{0,3}){
            if(!stats.forSlot(slot).actual.isEmpty())e.putBoolean(key+".verified"+slot,true);
        }
        for(String date:h.getAll().keySet())if(date.compareTo(min)<0)e.remove(date);
        e.apply();
    }
    static boolean alreadyRecorded(Context c,Punch run){
        return history(c).getBoolean(CalendarPlan.key(run.planned)+".verified"+run.slot,false);
    }
    static String snapshot(Context c){
        String key=CalendarPlan.key(System.currentTimeMillis());
        SharedPreferences h=history(c);
        long synced=h.getLong(key+".synced",0);
        if(synced==0)return "今天还没有统计缓存，请刷新后查看。";
        return String.format(Locale.CHINA,"企微统计 · 上次同步 %1$tF %1$tT\n",synced)+h.getString(key+".stats","");
    }
    private static String today(Context c){
        String date=CalendarPlan.key(System.currentTimeMillis());
        SharedPreferences h=history(c);
        StringBuilder out=new StringBuilder(snapshot(c)).append("\n\n助手设置\n").append(plan(c));
        if(h.contains(date))out.append("\n\n助手执行日志（独立于企微统计）\n").append(h.getString(date,""));
        return out.append("\n\n实际时间以企微统计记录为准。").toString();
    }
    private static String battery(Context c){
        Intent i=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(i==null)return "电量未知";
        int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,0);
        int state=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        return "电量 "+(level<0 || scale<=0?"未知":Math.round(100f*level/scale)+"%")+" · "+
            (state==BatteryManager.BATTERY_STATUS_FULL?"已充满":state==BatteryManager.BATTERY_STATUS_CHARGING?
                "充电中":state==BatteryManager.BATTERY_STATUS_DISCHARGING || state==BatteryManager.BATTERY_STATUS_NOT_CHARGING?"未充电":"未知");
    }
    private static String network(Context c){
        ConnectivityManager m=c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n=m.getNetworkCapabilities(m.getActiveNetwork());
        if(n==null)return "无活动网络";
        String type=n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)?"VPN":
            n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":
            n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"移动数据":"其他网络";
        return type+(n.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?" · 系统已验证联网":" · 系统未确认联网");
    }
    private static String diagnostic(Context c){
        return "无障碍服务"+(CheckService.live==null?"未连接":"已连接")+"\n精确闹钟"+
            (Schedule.allowed(c)?"可用":"未授权")+"\nQQ 通知监听"+(QqListener.connected?"已连接":"未连接");
    }
    private static String versions(Context c){
        String text=Build.MODEL+" · Android "+Build.VERSION.RELEASE;
        for(String name:new String[]{c.getPackageName(),Rules.PKG,Query.PACKAGE}){
            text+="\n"+(name.equals(Rules.PKG)?"企业微信":name.equals(Query.PACKAGE)?"QQ":"打卡助手")+" ";
            try{text+=c.getPackageManager().getPackageInfo(name,0).versionName;}
            catch(android.content.pm.PackageManager.NameNotFoundException e){text+="未知";}
        }
        return text;
    }
    private static String plan(Context c){
        SharedPreferences p=Schedule.prefs(c);
        StringBuilder b=new StringBuilder(p.getBoolean("armed",false)?"计划已开启":"计划已关闭");
        b.append("\n每周");
        for(int i=0;i<7;i++)if((p.getInt("days",31)&(1<<i))!=0)b.append(" ").append("一二三四五六日".charAt(i));
        for(int i=0;i<4;i++)if(p.getBoolean("use"+i,i==0||i==3)){
            int t=p.getInt("t"+i,Schedule.DEFAULTS[i]);
            b.append("\n").append(Schedule.NAMES[i]).append(String.format(Locale.CHINA," %02d:%02d",t/60,t%60));
        }
        long next=p.getLong("next",0);
        if(p.getBoolean("armed",false))b.append(next==0 || !Schedule.allowed(c)?"\n未登记下一次任务":
            String.format(Locale.CHINA,"\n下次执行 %1$tF %1$tR",next));
        return b.toString();
    }
    static String render(Context c,String cmd){
        switch(cmd){
            case "状态":return battery(c)+"\n"+network(c)+"\n"+diagnostic(c)+"\n"+plan(c)+"\n\n"+render(c,"打卡结果");
            case "电量":return battery(c);
            case "网络":return network(c);
            case "诊断":return diagnostic(c)+"\n"+plan(c);
            case "设置打卡时间":case "计划":return plan(c);
            case "版本":return versions(c);
            case "休假":
                Set<String> dates=Schedule.excluded(c);
                return dates.isEmpty()?"没有设置不打卡日期":"不打卡日期\n"+android.text.TextUtils.join("\n",dates);
            case "打卡结果":case "实际打卡时间":return today(c);
            case "昨天":case "本周":
                return Query.span(Calendar.getInstance(),cmd,history(c).getAll());
            case "帮助":return "用绑定的 QQ 账号私聊发送一条指令，结果会发到已保存的邮箱。";
            default:throw new IllegalArgumentException();
        }
    }
}
