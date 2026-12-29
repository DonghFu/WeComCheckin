package io.github.donghfu.checkin;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Calendar;
import static io.github.donghfu.checkin.RulesTest.check;

/** Synthetic WeCom 5.0.16 UI shapes only. No device exports or chat data. */
public class PageTest {
    static AccessibilityNodeInfo node(String id,String text,int y,int height,boolean clickable){
        return new AccessibilityNodeInfo(id,text,y,height,clickable);
    }
    static AccessibilityNodeInfo screen(){return node("root","",0,2400,false);}
    static void timeHint() {
        AccessibilityNodeInfo button=node("ce0","",1331,368,true)
            .add(node("ce7","下班打卡",1416,64,false))
            .add(node("ce8","请17:30后打卡",1572,42,false));
        AccessibilityNodeInfo root=screen().add(node("o7i","打卡",111,60,true)).add(button);
        Calendar now=Calendar.getInstance();
        now.set(2026,11,29,17,35,0);
        check(WeComPage.read(root,now).button==null); // no range confirmation
        root.add(node("oe","你已在打卡范围内",462,64,false));
        for(int minute:new int[]{18,29,30,35,40}){
            now.set(2026,11,29,17,minute,minute==29?59:0);
            WeComPage page=WeComPage.read(root,now);
            check(page.waiting==(minute<30));
            check(page.direction==2 && page.button==(minute<30?null:button));
        }
        button.enabled=false;
        check(WeComPage.read(root,now).button==null);
        button.enabled=true;
        root.add(node("other","请18:00后打卡",1650,42,false));
        check(WeComPage.read(root,now).button==null && button.clicks==0);
    }
    public static void main(String[] args) {
        timeHint();
        AccessibilityNodeInfo tab=node("","",2129,69,true).add(node("","",2129,69,false)
            .add(node("icd","工作台",0,0,false)));
        WeComPage m=WeComPage.read(screen().add(node("o7y","消息",111,60,true)).add(tab));
        check(m.messages && !m.workbench && m.workTab==tab);
        check(m.home() && m.canSwitchToWork());
        check(!WeComPage.read(screen().add(node("o7y","消息",111,60,true))).home());
        check(!WeComPage.read(screen().add(node("icd","工作台",2129,69,true))).home());
        for(String other:new String[]{"邮件","文档","通讯录"}){
            AccessibilityNodeInfo home=screen().add(node("o7y",other,111,60,false))
                .add(node("icd",other,2129,69,true)).add(node("icd","工作台",2129,69,true));
            check(WeComPage.read(home).canSwitchToWork() && WeComPage.read(home).home());
            home.add(node("icd","工作台",2129,69,true));
            check(!WeComPage.read(home).home());
        }
        for(String header:new String[]{"打卡","统计"}){
            AccessibilityNodeInfo stale=screen().add(node("o7i",header,111,60,false))
                .add(node("icd","文档",2129,69,true)).add(node("icd","工作台",2129,69,true));
            check(!WeComPage.read(stale).home());
        }
        check(!WeComPage.read(screen().add(node("icd","文档",111,69,true))
            .add(node("icd","工作台",2129,69,true))).home());
        AccessibilityNodeInfo entry=node("","",1199,283,true).add(node("mid1Txt","打卡",1378,49,false));
        WeComPage w=WeComPage.read(screen().add(node("o7y","工作台",111,60,true)).add(entry));
        check(w.home() && !w.canSwitchToWork());
        check(w.workbench && w.entry==entry && !w.attendance);
        AccessibilityNodeInfo parent=node("ce0","",1331,368,true).add(node("ce7","上班",1447,64,false));
        AccessibilityNodeInfo s=screen().add(node("o7i","打卡",111,60,true)).add(parent);
        check(WeComPage.read(s).button==null);
        s.add(node("oe","你已在打卡范围内",462,64,false));
        WeComPage page=WeComPage.read(s);
        check(page.attendance && page.range && page.direction==1 && page.button==parent);
        check(parent.clicks==0 && tab.clicks==0 && entry.clicks==0);
        check(WeComPage.click(page.button) && parent.clicks==1);
        parent.enabled=false;
        check(WeComPage.read(s).button==null);
        WeComPage blocked=WeComPage.read(s);
        check(blocked.disabled && blocked.direction==1 && blocked.description().contains("企微当前禁用"));
        check(!WeComPage.click(blocked.button) && parent.clicks==1);
        parent.enabled=true;
        check(WeComPage.read(s).description().equals("上班按钮已识别，未点击"));
        s.add(node("ce7","下班",1700,100,true));
        check(WeComPage.read(s).ambiguous && WeComPage.read(s).button==null);
        s.pkg="other.app";
        check(WeComPage.read(s).button==null);
        AccessibilityNodeInfo old=screen().add(node("header","打卡",100,50,false))
            .add(node("","你已在打卡范围内",300,60,false)).add(node("","下班打卡",1300,320,true));
        check(WeComPage.read(old).direction==2 && WeComPage.read(old).button!=null);
        old.add(node("bov","10 分钟后打卡",1500,60,false));
        check(WeComPage.read(old).button==null);
        AccessibilityNodeInfo results=screen().add(node("o7i","打卡",110,60,true))
            .add(node("","上班·正常",680,50,false));
        WeComPage first=WeComPage.read(results);
        check(first.confirmedSince(0,1));
        check(!first.confirmedSince(first.resultBits(),1));
        check(!first.confirmedSince(0,2));
        check(!first.confirmedSince(0,0));
        results.add(node("","下班打卡成功",1050,55,false));
        check(WeComPage.read(results).confirmedSince(first.resultBits(),2));
        results.add(node("","请确认",1000,60,true));
        check(!WeComPage.read(results).confirmedSince(first.resultBits(),2));
        check(!WeComPage.read(screen().add(node("","打卡成功",700,60,false))).confirmedSince(0,1));
        check(!WeComPage.read(old).confirmedSince(0,2));
        check(!WeComPage.read(screen().add(node("o7i","打卡",110,60,true))
            .add(node("","打卡失败",700,60,false))).confirmedSince(0,1));
        WeComPage failed=WeComPage.read(screen().add(node("o7i","打卡",110,60,true))
            .add(node("","打卡失败，请重试",700,60,false)));
        check(failed.failed && failed.needsAttention && !failed.confirmedSince(0,1));
        check(!first.failed);
        System.out.println(RulesTest.count+" page tests passed");
    }
}
