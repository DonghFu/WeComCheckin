package io.github.donghfu.checkin;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public class MainActivity extends PanelActivity {
    private SharedPreferences prefs;
    private TextView mail;
    private TextView skipped;
    private TextView service,summary,details,next;
    private Button arm,check,trial;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private void settings(Intent target){
        try {startActivity(target);} catch(ActivityNotFoundException e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private String time(int t){return String.format(Locale.CHINA,"%02d:%02d",t/60,t%60);}
    private void update() {
        if(prefs.getBoolean("armed",false)){
            WakeActivity.cancel();
            prefs.edit().putBoolean("armed",false).apply();
            toast("计划已修改，请重新启用");
        }
        Schedule.plan(this);show();
    }
    private void toggle(){
        if(prefs.getBoolean("armed",false)){
            WakeActivity.cancel();
            prefs.edit().putBoolean("armed",false).apply();
            if(CheckService.live!=null)CheckService.live.stop();
            Schedule.plan(this);show();return;
        }
        if(testPending()){toast("请先结束唤醒测试");return;}
        if(CheckService.live==null){toast("请先开启本应用的无障碍服务");return;}
        if(!Schedule.allowed(this)){
            settings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));return;
        }
        int count=0;
        java.util.HashSet<Integer> seen=new java.util.HashSet<>();
        for(int i=0;i<4;i++)if(prefs.getBoolean("use"+i,i==0||i==3)){
            count++;seen.add(prefs.getInt("t"+i,Schedule.DEFAULTS[i]));
        }
        if(seen.size()!=count){toast("启用的时段不能重复");return;}
        if(count==0 || prefs.getInt("days",31)==0){toast("请至少选择一天和一个时段");return;}
        new AlertDialog.Builder(this).setTitle("启用定时操作？")
          .setMessage("到点后，助手会尝试唤醒无密码设备。确认已解锁后将打开企业微信，并在范围提示和班次匹配时点击对应按钮。请确保符合所在单位规定，停用其他打卡工具和企微快捷打卡，避免重复操作。")
          .setNegativeButton("取消",null).setPositiveButton("确认启用",(d,i)->{
              CheckService.liveStop();
              prefs.edit().putBoolean("armed",true).apply();Schedule.plan(this);show();
          }).show();
    }
    private void showDates(){
        java.util.Set<String> dates=Schedule.excluded(this);
        skipped.setText(dates.isEmpty()?"尚未设置，按每周计划执行":android.text.TextUtils.join("  ·  ",dates));
    }
    private void addDate(){
        java.util.Calendar now=java.util.Calendar.getInstance();
        DatePickerDialog picker=new DatePickerDialog(this,(view,y,m,d)->{
            java.util.Calendar chosen=java.util.Calendar.getInstance();
            chosen.set(y,m,d);
            String day=CalendarPlan.key(chosen);
            if(day.compareTo(CalendarPlan.key(System.currentTimeMillis()))<0){toast("不能选择过去的日期");return;}
            Schedule.changeDate(this,day,true);
            showDates();show();toast(day+" 当天全部时段将跳过");
        },now.get(java.util.Calendar.YEAR),now.get(java.util.Calendar.MONTH),now.get(java.util.Calendar.DAY_OF_MONTH));
        picker.getDatePicker().setMinDate(System.currentTimeMillis());
        picker.show();
    }
    private void undoDate(){
        String[] dates=Schedule.excluded(this).toArray(new String[0]);
        if(dates.length==0){toast("没有可撤销的日期");return;}
        new AlertDialog.Builder(this).setTitle("选择要恢复的日期").setItems(dates,(d,index)->
            new AlertDialog.Builder(this).setTitle("恢复 "+dates[index]+" 的计划？")
            .setMessage("只恢复这一天尚未到点的时段，仍按每周设置执行。")
            .setPositiveButton("恢复",(dlg,b)->{
                Schedule.changeDate(this,dates[index],false);
                showDates();show();
            }).setNegativeButton("取消",null).show()).show();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs=Schedule.prefs(this);
        setUpPanel();
        text("AUTOCHECKIN    /    兼容版 1.3",12,GREEN,true);
        text("打卡助手",30,INK,true);
        next=text("",15,MUTED,false);
        section("设备状态");
        service=text("",15,GREEN,true);
        summary=text("",14,MUTED,false);
        button("无障碍设置",false,v->settings(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        if(Build.VERSION.SDK_INT>=31) button("闹钟与提醒权限",false,v->
            settings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName()))));
        section("邮件通知");
        mail=text("",14,MUTED,false);
        button("设置邮箱和测试发信",false,v->startActivity(new Intent(this,MailActivity.class)));
        button("QQ 查询 · 邮箱回复",false,v->startActivity(new Intent(this,QueryActivity.class)));
        section("息屏唤醒");
        text("到点尝试唤醒无密码设备。需要验证时跳过。测试只唤醒屏幕，不打开企微。",14,MUTED,false);
        trial=button("15 秒后测试唤醒",false,v->{
            if(prefs.getBoolean("armed",false)){toast("请先关闭定时任务");return;}
            Schedule.testWake(this);show();
        });
        if("Xiaomi".equalsIgnoreCase(Build.MANUFACTURER) || "Redmi".equalsIgnoreCase(Build.BRAND)){
            button("小米权限设置",false,v->{
                try{
                    startActivity(new Intent("miui.intent.action.APP_PERM_EDITOR")
                        .setPackage("com.miui.securitycenter").putExtra("extra_pkgname",getPackageName()));
                }catch(ActivityNotFoundException | SecurityException ex){
                    settings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
                }
            });
            text("测试超时请检查「锁屏显示」和「后台弹出界面」。",14,MUTED,false);
        }
        if(Build.VERSION.SDK_INT>=28){
            CheckBox sleep=new CheckBox(this);
            sleep.setText("打卡成功后自动息屏"); sleep.setTextSize(16);sleep.setTextColor(INK);
            sleep.setChecked(prefs.getBoolean("sleepAfter",false));
            sleep.setOnCheckedChangeListener((v,b)->prefs.edit().putBoolean("sleepAfter",b).apply());
            card.addView(sleep,new LinearLayout.LayoutParams(-1,dp(52)));
            text("仅在识别到新成功提示后息屏。开启后，息屏唤醒测试也会自动恢复息屏。",14,MUTED,false);
        }
        section("只读检查");
        text("开启后，90 秒内手动切换到企微的消息、工作台和打卡页。助手只识别控件，不会点击。请先关闭企微快捷打卡。",14,MUTED,false);
        details=text("",14,INK,false);
        check=button("开始检查",true,v->{
            if(prefs.getBoolean("armed",false)){toast("请先关闭定时任务");return;}
            if(testPending()){toast("请先结束唤醒测试");return;}
            if(CheckService.live!=null && CheckService.live.checking()){
                CheckService.live.stop();Schedule.status(this,"已停止检查");
            } else CheckService.begin(this,0);
            show();
        });
        section("定时任务");
        text("仅在确认解锁、班次和范围匹配时执行。编辑时会暂停已启用的计划。",14,MUTED,false);
        button("选择重复日期",false,v->{
            boolean[] on=new boolean[7];for(int i=0;i<7;i++)on[i]=(prefs.getInt("days",31)&(1<<i))!=0;
            new AlertDialog.Builder(this).setTitle("重复日期").setMultiChoiceItems(new String[]{"星期一","星期二","星期三","星期四","星期五","星期六","星期日"},on,(d,k,b)->on[k]=b)
                .setPositiveButton("保存",(d,k)->{int mask=0;for(int j=0;j<7;j++)if(on[j])mask|=1<<j;
                prefs.edit().putInt("days",mask).apply();update();}).setNegativeButton("取消",null).show();
        });
        days=text("",15,MUTED,false);
        for(int j=0;j<4;j++){
            final int i=j;
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);card.addView(row);
            CheckBox cb=new CheckBox(this);cb.setText(Schedule.NAMES[i]);cb.setTextSize(16);cb.setTextColor(INK);
            cb.setChecked(prefs.getBoolean("use"+i,i==0||i==3));
            cb.setOnCheckedChangeListener((v,b)->{prefs.edit().putBoolean("use"+i,b).apply();update();});
            row.addView(cb,new LinearLayout.LayoutParams(0,dp(56),1));
            Button b=new Button(this);b.setText(time(prefs.getInt("t"+i,Schedule.DEFAULTS[i])));
            b.setBackground(background(0xffeef4f1,10));b.setTextColor(GREEN);b.setTextSize(17);
            b.setOnClickListener(v->{
                int t=prefs.getInt("t"+i,Schedule.DEFAULTS[i]);
                new TimePickerDialog(this,(p,h,m)->{prefs.edit().putInt("t"+i,h*60+m).apply();
                    b.setText(time(h*60+m));update();},t/60,t%60,true).show();
            });
            row.addView(b,new LinearLayout.LayoutParams(dp(102),dp(46)));
        }
        arm=button("启用定时任务",true,v->toggle());
        section("不打卡日期");
        text("添加当天或未来的日期，跳过该日所有剩余时段。立即生效，不改变每周计划。",14,MUTED,false);
        skipped=text("",15,INK,true);
        button("添加不打卡日期",false,v->addDate());
        button("撤销指定日期",false,v->undoDate());
        showDates();
        card=list;
        text("  仅限授权使用 · 本地识别 · 邮件通知可选",12,MUTED,false);
    }
    TextView days;
    private boolean testPending(){
        return prefs.getLong("trial",0)>System.currentTimeMillis() || WakeActivity.busy();
    }
    private void show(){
        mail.setText(MailStore.summary(this));
        long left=prefs.getLong("trial",0)-System.currentTimeMillis();
        trial.setText(left>0?"取消测试（"+((left+999)/1000)+" 秒）":"15 秒后测试唤醒");
        boolean active=prefs.getBoolean("armed",false);
        StringBuilder s=new StringBuilder("每周 ");
        for(int i=0;i<7;i++)if((prefs.getInt("days",31)&(1<<i))!=0)s.append("一二三四五六日".charAt(i)).append(' ');
        days.setText(s);
        long at=prefs.getLong("next",0);
        next.setText(!active?"定时任务已关闭":!Schedule.allowed(this)||at==0?"定时任务暂停，请检查闹钟权限":
            String.format(Locale.CHINA,"下次执行  %1$tm 月 %1$td 日  %1$tR",at));
        service.setText((CheckService.live==null?"无障碍未连接":"无障碍已连接")+"    ·    "+(Schedule.allowed(this)?"闹钟可用":"未授权精确闹钟"));
        summary.setText(prefs.getString("last","首次使用，请先做只读检查。"));
        details.setText("消息　　"+prefs.getString("m","待检查")+"\n工作台　"+prefs.getString("w","待检查")+"\n打卡页　"+prefs.getString("a","待检查"));
        check.setText(CheckService.live!=null && CheckService.live.checking()?"停止检查":"开始检查");
        arm.setText(active?"关闭定时任务":"启用定时任务");
    }
    final Runnable refresh=new Runnable(){public void run(){show();handler.postDelayed(this,1200);}};
    @Override public void onResume(){super.onResume();showDates();refresh.run();}
    @Override public void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
