package io.github.donghfu.checkin;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.Calendar;

/** A snapshot of a single active WeCom window. No text is persisted. */
public final class WeComPage {
    public boolean messages, workbench, attendance, range, completed, ambiguous, waiting;
    public boolean disabled, needsAttention, failed,verification;
    private int successes;
    final DailyStats stats=new DailyStats();
    AccessibilityNodeInfo statsTab,attendanceTab;
    private final Calendar day;
    private WeComPage(Calendar day) { this.day=day; }
    private void observeResult(String text) {
        if(text.contains("人脸识别") || text.contains("刷脸") || text.contains("请拍照") ||
                text.contains("拍照打卡") || text.contains("请确认") || text.equals("确认打卡"))
            verification=true;
        if (text.contains("打卡失败")) failed=true;
        if (text.contains("失败") || text.contains("请确认") || text.contains("请拍照") ||
            text.contains("人脸识别") || text.equals("确定") || text.equals("确认打卡")) needsAttention=true;
        String label=text.replace(" ","").replace("·","");
        if (label.equals("打卡成功") || label.startsWith("今日打卡已完成")) successes|=4;
        if (label.equals("上班打卡成功") || label.equals("上班正常") ||
            label.equals("上班自动打卡正常") || label.equals("上班打卡正常")) successes|=1;
        if (label.equals("下班打卡成功") || label.equals("下班正常") ||
            label.equals("下班自动打卡正常") || label.equals("下班打卡正常")) successes|=2;
    }
    public int resultBits() { return successes; }
    public boolean confirmedSince(int previous,int expected) {
        return (expected==1 || expected==2) && attendance && !needsAttention && !ambiguous &&
            !messages && !workbench && (successes & ~previous & (4 | expected))!=0;
    }
    public AccessibilityNodeInfo workTab, entry, button, scroller;
    public int direction;
    private boolean duplicateTab, duplicateEntry, mainTab, workLabel;
    // The launcher sometimes restores Mail, Documents or Contacts. Require a second
    // known navigation label and a single clickable work tab on those pages.
    boolean canSwitchToWork(){
        return !attendance && !stats.daily && !workbench && workTab!=null &&
            (messages || (mainTab && workLabel));
    }
    boolean home(){
        return !attendance && !stats.daily && (workbench || canSwitchToWork());
    }
    private final Rect window = new Rect();

    private static boolean own(AccessibilityNodeInfo n) {
        return n != null && Rules.PKG.contentEquals(String.valueOf(n.getPackageName()));
    }

    static String id(AccessibilityNodeInfo n) {
        if(n==null)return "";
        String s = n.getViewIdResourceName();
        return s != null && s.startsWith(Rules.PREFIX) ? s.substring(Rules.PREFIX.length()) : "";
    }

    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    static boolean visible(AccessibilityNodeInfo n) {
        return own(n) && n.isVisibleToUser() && !bounds(n).isEmpty();
    }

    private AccessibilityNodeInfo clickable(AccessibilityNodeInfo n, boolean includeDisabled) {
        for (int i=0; i<6 && own(n); i++, n=n.getParent()) {
            if (n.isClickable()) {
                Rect r = bounds(n);
                return visible(n) && (includeDisabled || n.isEnabled()) && Rect.intersects(window, r)
                    && r.height() < window.height()/2 ? n : null;
            }
        }
        return null;
    }

    public static WeComPage read(AccessibilityNodeInfo root) {
        return read(root, Calendar.getInstance());
    }

    static WeComPage read(AccessibilityNodeInfo root, Calendar day) {
        WeComPage page = new WeComPage(day);
        if (!own(root)) return page;
        root.getBoundsInScreen(page.window);
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        int budget=1800;
        while (!queue.isEmpty() && budget-- > 0) {
            AccessibilityNodeInfo n=queue.removeFirst();
            if (!own(n)) continue;
            page.visit(n);
            for (int i=0; i<n.getChildCount() && queue.size()<1800; i++) {
                AccessibilityNodeInfo child=n.getChild(i);
                if (child!=null) queue.addLast(child);
            }
        }
        if (!queue.isEmpty()) return new WeComPage(day);
        if (!page.range || !page.attendance || page.ambiguous || page.waiting || page.disabled || page.completed) page.button=null;
        if (page.duplicateEntry) page.entry=null;
        if (page.duplicateTab) page.workTab=null;
        return page;
    }

    private void visit(AccessibilityNodeInfo n) {
        CharSequence value=n.getText();
        String text=value==null ? "" : value.toString().trim();
        String key=id(n);
        // The tab label may have zero bounds on WeCom 5.0.16. Its clickable parent must be visible.
        if("icd".equals(key) && ("消息".equals(text) || "通讯录".equals(text) ||
                "邮件".equals(text) || "文档".equals(text))){
            AccessibilityNodeInfo other=clickable(n,false);
            if(other!=null && bounds(other).centerY()>window.top+window.height()*0.72
                    && bounds(other).width()<window.width()/2)mainTab=true;
        }
        if ("工作台".equals(text) && !"o7y".equals(key) && !"lkw".equals(key)) {
            AccessibilityNodeInfo tab=clickable(n,false);
            if (tab!=null && bounds(tab).centerY()>window.top+window.height()*0.72
                    && bounds(tab).width()<window.width()/2) {
                if (workTab!=null && !workTab.equals(tab)) duplicateTab=true;
                workTab=tab;
                workLabel|="icd".equals(key);
            }
        }
        if(("统计".equals(text) && "aua".equals(key)) || ("打卡".equals(text) && "aqz".equals(key))){
            AccessibilityNodeInfo tab=clickable(n,false);
            if(tab!=null && bounds(tab).centerY()>window.top+window.height()*0.72 && bounds(tab).width()<window.width()/2){
                if("n0k".equals(id(tab)) && "统计".equals(text))statsTab=tab;
                if("ibr".equals(id(tab)) && "打卡".equals(text))attendanceTab=tab;
            }
        }
        if (!visible(n)) return;
        stats.observe(n,key,text,day);
        boolean top=bounds(n).centerY()<window.top+window.height()*0.28;
        messages |= Rules.title(key,text,"消息",top);
        workbench |= Rules.title(key,text,"工作台",top);
        if (n.isScrollable() && scroller==null) scroller=n;
        if ("打卡".equals(text)) {
            if (top && ("o7i".equals(key) || bounds(n).centerY()<window.top+window.height()*0.15))
                attendance=true;
            AccessibilityNodeInfo target=clickable(n,false);
            if (target!=null && !"o7i".equals(key)) {
                if (entry!=null && !entry.equals(target)) duplicateEntry=true;
                entry=target;
            }
        }
        observeResult(text);
        range |= "你已在打卡范围内".equals(text);
        completed |= text.startsWith("今日打卡已完成");
        waiting |= Rules.waiting(text,day);
        int kind=Rules.action(key,text,true,true);
        if (kind!=0) {
            AccessibilityNodeInfo target=clickable(n,true);
            if (target!=null) {
                if (button!=null && (!button.equals(target) || direction!=kind)) ambiguous=true;
                disabled |= !target.isEnabled() || !n.isEnabled();
                button=target;
                direction=kind;
            }
        }
    }
    public String description() {
        if (completed) return "已完成";
        if (ambiguous) return "多个候选，未操作";
        String label = direction==1 ? "上班" : "下班";
        if (disabled) return label+"已识别，企微当前禁用";
        if (waiting) return "未到可打卡时间";
        if (!range) return "未识别到范围提示";
        if (button==null) return "未确认可点击按钮";
        return label+"按钮已识别，未点击";
    }

    public static boolean click(AccessibilityNodeInfo n) {
        return n!=null && n.refresh() && visible(n) && n.isEnabled() && n.isClickable()
            && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}
