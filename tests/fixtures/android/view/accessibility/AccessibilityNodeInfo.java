package android.view.accessibility;

import android.graphics.Rect;
import java.util.ArrayList;
import java.util.List;

public final class AccessibilityNodeInfo {
    private final String id, text;
    private final boolean clickable;
    private final int y, h;
    private AccessibilityNodeInfo parent;
    private final List<AccessibilityNodeInfo> children = new ArrayList<>();
    public static final int ACTION_CLICK=16;
    public int clicks;
    public boolean enabled=true;
    public String pkg="com.tencent.wework";
    public AccessibilityNodeInfo(String id, String text, int top, int height, boolean clickable) {
        this.id=id;this.text=text;this.y=top;this.h=height;this.clickable=clickable;
    }
    public AccessibilityNodeInfo add(AccessibilityNodeInfo child) {
        children.add(child);child.parent=this;return this;
    }
    public AccessibilityNodeInfo getChild(int i){return children.get(i);}
    public int getChildCount(){return children.size();}
    public AccessibilityNodeInfo getParent(){return parent;}
    public String getViewIdResourceName(){return pkg+":id/"+id;}
    public String getClassName(){return id.equals("grid")?"android.widget.GridView":"android.view.View";}
    public String getPackageName(){return pkg;}
    public String getText(){return text;}
    public boolean isClickable(){return clickable;}
    public boolean isEnabled(){return enabled;}
    public boolean isVisibleToUser(){return h>0;}
    public boolean isScrollable(){return false;}
    public boolean refresh(){return true;}
    public void getBoundsInScreen(Rect r){r.left=0;r.top=y;r.bottom=y+h;r.right=clickable?360:1080;}
    public boolean performAction(int a){if(a!=ACTION_CLICK||!clickable)return false;clicks++;return true;}
}
