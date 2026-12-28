package io.github.donghfu.checkin;

import android.app.AlertDialog;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.concurrent.*;

public final class MailActivity extends PanelActivity {
    private EditText sender,recipient,secret;
    private TextView status,server;
    private Button test,save,clear;
    private CheckBox enabled;
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static final int EMAIL=InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
    private static final int PASSWORD=InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private EditText field(String name,String hint,int type){
        TextView label=text(name,15,INK,true);
        EditText e=new EditText(this);
        e.setId(View.generateViewId());label.setLabelFor(e.getId());
        e.setInputType(InputType.TYPE_CLASS_TEXT|type|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setSingleLine(true);e.setTextSize(16);e.setTextColor(INK);e.setHint(hint);
        e.setHintTextColor(MUTED);e.setSaveEnabled(false);e.setMinHeight(dp(48));
        if(Build.VERSION.SDK_INT>=26)e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        card.addView(e,new LinearLayout.LayoutParams(-1,-2));
        return e;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setUpPanel();
        text("打卡助手    /    通知",12,GREEN,true);
        text("邮箱设置",29,INK,true);
        text("使用发件邮箱的 SMTP 授权码。支持 163、126、QQ 和北航邮箱发信，收件邮箱可以不同。",14,MUTED,false);
        section("发件与收件");
        sender=field("发件邮箱","填写完整邮箱地址",EMAIL);
        server=text("自动匹配发信服务器 · TLS 465",13,MUTED,false);
        sender.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                String host=Mail.host(s.toString().trim());
                server.setText((host==null?"自动匹配发信服务器":host)+" · TLS 465");
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        secret=field("SMTP 授权码","输入客户端专用密码",PASSWORD);
        recipient=field("收件邮箱","填写接收打卡结果的邮箱",EMAIL);
        text("测试会向上面填写的地址发送一封邮件，不触发打卡，也不修改已保存的设置。",14,MUTED,false);
        test=button("发送测试邮件",false,v->submit(true));
        status=text("",15,GREEN,true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        section("自动通知");
        enabled=new CheckBox(this);
        enabled.setText("发送打卡结果");enabled.setTextColor(INK);enabled.setTextSize(16);
        enabled.setChecked(MailStore.prefs(this).getBoolean("enabled",false));
        card.addView(enabled,new LinearLayout.LayoutParams(-1,dp(48)));
        text("发送上班或下班、时间、结果和原因。未确认成功会提醒核对。授权码加密存放在本机。",14,MUTED,false);
        save=button("保存邮箱设置",true,v->submit(false));
        clear=button("清除邮箱配置",false,v->new AlertDialog.Builder(this).setTitle("清除邮箱配置？")
            .setMessage("将关闭自动通知并删除本机保存的邮箱和授权码。")
            .setNegativeButton("取消",null).setPositiveButton("清除",(d,k)->{
                try{MailStore.clear(this);finish();}catch(Exception e){feedback("清除失败，请重试",false);}
            }).show());
        button("返回主页",false,v->finish());
        try{
            Mail.Account a=MailStore.read(this);
            if(a!=null){
                sender.setText(a.from);recipient.setText(a.to);
                secret.setHint("已加密保存，留空沿用");
            }
        }catch(Exception e){feedback("无法读取旧配置，请重新填写并保存",false);}
    }
    private void feedback(String message,boolean ok){
        status.setTextColor(ok?GREEN:0xffa03022);status.setText(message);
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();
    }
    private void busy(boolean active){
        for(View v:new View[]{sender,recipient,secret,test,save,enabled,clear})v.setEnabled(!active);
        test.setText(active?"正在发送…":"发送测试邮件");
    }
    private void submit(boolean trial){
        try{
            String from=sender.getText().toString().trim(),to=recipient.getText().toString().trim();
            String pass=secret.getText().toString();
            if(pass.isEmpty()){
                Mail.Account old=MailStore.read(this);
                if(old!=null && old.from.equalsIgnoreCase(from))pass=old.password;
            }
            Mail.Account account=new Mail.Account(from,to,pass);
            if(!trial){
                MailStore.save(this,account,enabled.isChecked());
                secret.setText("");
                Toast.makeText(this,enabled.isChecked()?"已保存，自动通知已开启":"已保存，自动通知已关闭",Toast.LENGTH_LONG).show();
                finish();return;
            }
            busy(true);status.setTextColor(MUTED);status.setText("正在连接 "+account.host+" …");
            worker.execute(()->{
                String message=Mail.send(account,new Mail.Notice(Mail.Outcome.TEST,0,"",System.currentTimeMillis()));
                runOnUiThread(()->{
                    if(isFinishing() || isDestroyed())return;
                    busy(false);feedback(message,Mail.OK.equals(message));
                });
            });
        }catch(IllegalArgumentException e){feedback(e.getMessage(),false);}
        catch(Exception e){feedback("本机密钥不可用，请重新填写授权码并保存",false);}
    }
}
