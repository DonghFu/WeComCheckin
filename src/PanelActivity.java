package io.github.donghfu.checkin;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

abstract class PanelActivity extends Activity {
    LinearLayout list,card;
    static final int INK=0xff14322e, MUTED=0xff526960, GREEN=0xff006854;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable background(int c,int radius){
        GradientDrawable bg=new GradientDrawable();bg.setColor(c);bg.setCornerRadius(dp(radius));return bg;
    }
    void section(String title) {
        card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18),dp(14),dp(18),dp(16));
        card.setBackground(background(Color.WHITE,20));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(14);list.addView(card,lp);
        text(title,19,INK,true);
    }
    TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0,dp(4),0,dp(4));t.setLineSpacing(0,1.15f);
        card.addView(t);return t;
    }
    Button button(String s,boolean primary,View.OnClickListener l) {
        Button b=new Button(this); b.setAllCaps(false);b.setText(s);b.setTextSize(16);
        b.setTextColor(primary?Color.WHITE:GREEN);b.setBackground(background(primary?GREEN:0xffe5f5ee,13));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(48)); lp.topMargin=dp(9);
        b.setOnClickListener(l);card.addView(b,lp);return b;
    }
    void setUpPanel(){
        ScrollView scroll=new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(0,in.getSystemWindowInsetTop(),0,in.getSystemWindowInsetBottom());return in;
        });
        list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18),dp(20),dp(18),dp(32));scroll.addView(list);setContentView(scroll);
        card=list;
    }
}
