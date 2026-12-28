package io.github.donghfu.checkin;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class QueryActivity extends PanelActivity {
    private TextView access,state,code,status;
    private Button start,stop,reveal;
    private boolean visible;
    private final Handler handler=new Handler(Looper.getMainLooper());
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setUpPanel();
        text("打卡助手    /    远程查询",12,GREEN,true);
        text("QQ 查询 · 邮箱回复",24,INK,true);
        text("只查询，不执行打卡。结果仅发往已保存的收件邮箱。",15,MUTED,false);
        section("1   连接通知");
        access=text("",15,GREEN,true);
        text("系统授权范围包含其他应用的通知。本功能只处理手机 QQ 的新通知，不保存聊天原文。请在 QQ 开启私聊通知和消息预览。",14,MUTED,false);
        button("打开通知使用权设置",false,v->{
            try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}
            catch(ActivityNotFoundException e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
        });
        section("2   绑定并查询");
        state=text("",15,GREEN,true);
        text("开启后 5 分钟内，用大号私聊这部手机上的小号。首次有效指令绑定通知显示名。每次都要带查询码，请勿发到群里。",14,MUTED,false);
        code=text("",19,INK,true);
        reveal=button("显示查询码",false,v->{visible=!visible;refresh();});
        start=button("开启 QQ 查询",true,v->{
            if(!MailStore.prefs(this).contains("account")){toast("请先保存邮箱设置");return;}
            if(!QqListener.connected){toast("请先允许通知使用权，等待服务连接");return;}
            if(QqListener.enabled(this)){
                new AlertDialog.Builder(this).setMessage("旧查询码将立即失效，需重新绑定。")
                    .setNegativeButton("取消",null).setPositiveButton("重置",(d,k)->enable()).show();
            }else enable();
        });
        stop=button("关闭并清除绑定",false,v->{QqListener.prefs(this).edit().clear().apply();visible=false;refresh();});
        section("最近查询");
        status=text("",15,INK,false);
        section("口令说明");
        text(Query.HELP,15,INK,false);
        text("QQ 通知不能保证提供真实账号。仅限本人使用，发现泄露请重置。请间隔 15 秒发送，每小时最多 30 次。重新保存邮箱后需要重新开启。",14,MUTED,false);
        button("返回主页",false,v->finish());
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void enable(){QqListener.enable(this);visible=true;refresh();}
    private void refresh(){
        SharedPreferences p=QqListener.prefs(this);
        boolean active=QqListener.enabled(this),paired=p.contains("sender");
        boolean expired=!paired && System.currentTimeMillis()-p.getLong("since",0)>300000;
        access.setText((QqListener.connected?"通知服务已连接":"通知服务未连接")+"  ·  "+
            (MailStore.prefs(this).contains("account")?"已设置邮箱":"请先设置邮箱"));
        state.setText(!active?"QQ 查询已关闭":paired?"已绑定 · 每条指令需带查询码":
            expired?"绑定超时，请重置查询码":"等待首条指令 · 5 分钟内有效");
        code.setText(active && visible?"#电量 "+p.getString("code",""):"格式　#电量  查询码");
        reveal.setVisibility(active?View.VISIBLE:View.GONE);
        reveal.setText(visible?"隐藏查询码":"显示查询码");
        start.setText(active?"重置查询码并重新绑定":"开启 QQ 查询");
        stop.setVisibility(p.contains("code")?View.VISIBLE:View.GONE);
        status.setText(p.contains("last")?String.format(Locale.CHINA,"%1$tm/%1$td %1$tR  %2$s\n%3$s",
            p.getLong("sent",0),p.getString("last",""),p.getString("delivery","等待发送")):"还没有查询记录");
    }
    private final Runnable tick=new Runnable(){public void run(){refresh();handler.postDelayed(this,1200);}};
    @Override public void onResume(){super.onResume();tick.run();}
    @Override public void onPause(){handler.removeCallbacks(tick);visible=false;refresh();super.onPause();}
}
