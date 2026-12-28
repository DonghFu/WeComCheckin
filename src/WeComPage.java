package io.github.donghfu.checkin;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;

/** A snapshot of a single active WeCom window. No text is persisted. */
public final class WeComPage {
    public boolean messages, workbench, attendance, range, completed, ambiguous, waiting;
    public boolean disabled, needsAttention, failed;
    private int successes;
    private final String[] times={"","",""};
    private void noteTime(int shift,String value){
        if(value.isEmpty())return;
        if(times[shift].isEmpty())times[shift]=value;
        else if(!times[shift].equals(value))times[shift]="?";
    }
    public String actualTime(int shift){
        if(!attendance || messages || workbench || needsAttention || ambiguous || shift<1 || shift>2)return "";
        return times[shift].equals("?")?"":times[shift];
    }
    private void observeTime(AccessibilityNodeInfo n,String text){
        if(text.length()>50 || (!text.contains("上班") && !text.contains("下班")))return;
        for(int shift=1;shift<=2;shift++)noteTime(shift,Punch.extract(text,shift));
        String label=Punch.compact(text);
        if(!label.matches("(上班|下班)(自动打卡正常|打卡正常|正常|打卡成功|打卡时间)"))return;
        // Only associate a clock with a small result row, never with the page clock or shift range.
        int shift=label.startsWith("上班")?1:2;
        AccessibilityNodeInfo row=n.getParent();
        if(!own(row) || row.isClickable() || row.getChildCount()>6 || bounds(row).height()>=window.height()/3)return;
        String found="";
        for(int j=0;j<row.getChildCount();j++){
            AccessibilityNodeInfo child=row.getChild(j);
            if(child==null || child.equals(n) || !visible(child))continue;
            String value=String.valueOf(child.getText()).trim().replace('：',':');
            if(value.contains("上班") || value.contains("下班") || value.contains("计划") ||
               value.contains("应打") || value.contains("班次"))return;
            if(Punch.CLOCK.matcher(value).matches() && !child.isClickable()){
                if(!found.isEmpty())return;
                found=value;
            }
        }
        noteTime(shift,found);
    }

    private void observeResult(String text) {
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
    private boolean duplicateTab, duplicateEntry;
    private final Rect window = new Rect();

    private static boolean own(AccessibilityNodeInfo n) {
        return n != null && Rules.PKG.contentEquals(String.valueOf(n.getPackageName()));
    }

    private static String id(AccessibilityNodeInfo n) {
        String s = n.getViewIdResourceName();
        return s != null && s.startsWith(Rules.PREFIX) ? s.substring(Rules.PREFIX.length()) : "";
    }

    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    private static boolean visible(AccessibilityNodeInfo n) {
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
        WeComPage page = new WeComPage();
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
        if (!queue.isEmpty()) return new WeComPage();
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
        if ("工作台".equals(text) && !"o7y".equals(key) && !"lkw".equals(key)) {
            AccessibilityNodeInfo tab=clickable(n,false);
            if (tab!=null && bounds(tab).centerY()>window.top+window.height()*0.72
                    && bounds(tab).width()<window.width()/2) {
                if (workTab!=null && !workTab.equals(tab)) duplicateTab=true;
                workTab=tab;
            }
        }
        if (!visible(n)) return;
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
        observeTime(n,text);
        range |= "你已在打卡范围内".equals(text);
        completed |= text.startsWith("今日打卡已完成");
        waiting |= text.contains("后打卡");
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
