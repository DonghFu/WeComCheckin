package io.github.donghfu.checkin;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class QueryActivity extends PanelActivity {
    private TextView access,state,status;
    private Button start,stop;
    private CheckBox controls,actions,reply;
    private final Handler handler=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        QqListener.migrate(this);
        setUpPanel();
        text("打卡助手    /    远程查询",12,GREEN,true);
        text("QQ 与邮箱回复",24,INK,true);
        text("结果始终发往已保存的邮箱，可同时回复 QQ 私聊。「结果」和「打卡重试」会唤醒手机打开企微统计，请关闭企微快捷打卡。",15,MUTED,false);
        section("1   连接通知");
        access=text("",15,GREEN,true);
        text("系统授权范围包含其他应用的通知。本功能只处理手机 QQ 的新通知，不保存聊天原文。请在 QQ 开启私聊通知和消息预览。",14,MUTED,false);
        button("打开通知使用权设置",false,v->{
            try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
            catch(ActivityNotFoundException e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
        });
        section("2   绑定并查询");
        state=text("",15,GREEN,true);
        text("只接收绑定显示名发来的指令。用大号私聊小号，直接发送 状态 或 结果。无需查询码。",14,MUTED,false);
        start=button("开启 QQ 查询",true,v->{
            if(!MailStore.prefs(this).contains("account")){toast("请先保存邮箱设置");return;}
            if(!QqListener.connected){toast("请先允许通知使用权，等待服务连接");return;}
            EditText input=new EditText(this);
            input.setHint("填写 QQ 私聊通知中显示的备注或昵称");
            input.setSingleLine(true);input.setSaveEnabled(false);
            new AlertDialog.Builder(this).setTitle("绑定 QQ 通知显示名").setView(input)
                .setMessage("请只填写名字，省略未读条数。相同显示名也可能触发邮件，建议给大号设置独特备注。")
                .setNegativeButton("取消",null).setPositiveButton("绑定",(d,k)->{
                    String name=Query.sender(input.getText().toString());
                    if(name.isEmpty()){toast("请填写有效显示名");return;}
                    QqListener.enable(this,name);refresh();
                }).show();
        });
        stop=button("关闭并清除绑定",false,v->{QqReply.cancel();QqListener.prefs(this).edit().clear().apply();refresh();});
        reply=new CheckBox(this);
        reply.setText("同时在 QQ 私聊回复指令结果");
        reply.setTextColor(INK);reply.setTextSize(16);
        reply.setOnClickListener(v->{
            boolean on=reply.isChecked();
            if(!on)QqReply.cancel();
            QqListener.prefs(this).edit().putBoolean("reply",on).remove("qqDelivery").apply();
            refresh();
        });
        card.addView(reply,new LinearLayout.LayoutParams(-1,dp(54)));
        text("开启后会唤醒手机并通过原通知打开 QQ，核对显示名和最新指令后自动发送。无法核验 QQ 号码，同名联系人可能收到结果。请使用独特备注。定时任务只发邮件。",14,MUTED,false);
        section("3   远程启停");
        controls=new CheckBox(this);
        controls.setText("允许 QQ 启动和停止自动打卡");
        controls.setTextColor(INK);controls.setTextSize(16);
        controls.setOnClickListener(v->{
            boolean allow=controls.isChecked();
            QqListener.prefs(this).edit().putBoolean("controls",allow)
                .putLong("lastControl",System.currentTimeMillis()).apply();
            refresh();
        });
        card.addView(controls,new LinearLayout.LayoutParams(-1,dp(54)));
        text("QQ 只提供显示名，同名联系人可能启停计划。建议设置独特备注。启动只恢复后续时段，停止无法撤销已提交的打卡。",14,MUTED,false);
        section("4   远程重试与时间调整");
        actions=new CheckBox(this);
        actions.setText("允许 QQ 重试打卡和调整时间");
        actions.setTextColor(INK);actions.setTextSize(16);
        actions.setOnClickListener(v->{
            QqListener.prefs(this).edit().putBoolean("actions",actions.isChecked())
                .putLong("lastControl",System.currentTimeMillis()).apply();
            refresh();
        });
        card.addView(actions,new LinearLayout.LayoutParams(-1,dp(54)));
        text("同名联系人也可能提交打卡或改时间。仅支持每天两次的计划。重试先查今日统计，已有记录就回报时间。改时间会立即重新安排闹钟，停用中的计划保持停用。",14,MUTED,false);
        section("最近查询");
        status=text("",15,INK,false);
        section("五组指令");
        text(Query.HELP,15,INK,false);
        text("QQ 通知无法验证真实号码，请保护好收件邮箱。请间隔 15 秒发送，每小时最多 30 次。重新保存邮箱后需要重新开启。",14,MUTED,false);
        button("返回主页",false,v->finish());
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void refresh(){
        SharedPreferences p=QqListener.prefs(this);
        boolean active=QqListener.enabled(this);
        access.setText((QqListener.connected?"通知服务已连接":"通知服务未连接")+"  ·  "+
            (MailStore.prefs(this).contains("account")?"已设置邮箱":"请先设置邮箱"));
        reply.setEnabled(active);
        reply.setChecked(active && p.getBoolean("reply",false));
        actions.setEnabled(active);
        actions.setChecked(active && p.getBoolean("actions",false));
        controls.setEnabled(active);
        controls.setChecked(active && p.getBoolean("controls",false));
        state.setText(active?"已绑定 · 直接发送指令即可":"QQ 查询已关闭");
        start.setText(active?"更换绑定显示名":"绑定显示名并开启");
        stop.setVisibility(p.contains("session")?View.VISIBLE:View.GONE);
        status.setText(p.contains("last")?String.format(Locale.CHINA,"%1$tm/%1$td %1$tR  %2$s\n%3$s",
            p.getLong("sent",0),p.getString("last",""),p.getString("delivery","等待发送")+(reply.isChecked()?"\nQQ · "+p.getString("qqDelivery","等待新指令"):"")):"还没有查询记录");
    }
    private final Runnable tick=new Runnable(){public void run(){refresh();handler.postDelayed(this,1200);}};
    @Override public void onResume(){super.onResume();tick.run();}
    @Override public void onPause(){handler.removeCallbacks(tick);refresh();super.onPause();}
}
