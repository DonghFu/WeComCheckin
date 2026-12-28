package android.graphics;

// Minimal test double. This source is never packaged into the APK.
public final class Rect {
    public int left, top, right, bottom;
    public int width(){return right-left;}
    public int height(){return bottom-top;}
    public int centerY(){return (top+bottom)/2;}
    public boolean isEmpty(){return bottom<=top || right<=left;}
    public static boolean intersects(Rect a,Rect b) {
        return a.top<b.bottom && a.bottom>b.top && a.left<b.right && a.right>b.left;
    }
}
