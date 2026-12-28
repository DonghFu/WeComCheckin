package io.github.donghfu.checkin;

/** Pure matching rules. A short label on a random screen must never be a target. */
public final class Rules {
    public static final String PKG = "com.tencent.wework";
    static final String PREFIX = PKG + ":id/";
    private Rules() {}

    public static boolean title(String id, String text, String tab, boolean visible) {
        if (!visible || !("o7y".equals(id) || "lkw".equals(id))) return false;
        return tab.equals(text) || ("消息".equals(tab) && text != null &&
            text.matches("消息\\s*[（(][0-9]+[+]?[)）]"));
    }

    public static int action(String id, String text, boolean onPage, boolean inRange) {
        if (!onPage || !inRange) return 0;
        if ("上班打卡".equals(text)) return 1;
        if ("下班打卡".equals(text)) return 2;
        if (!"ce7".equals(id)) return 0;
        if ("上班".equals(text)) return 1;
        if ("下班".equals(text)) return 2;
        return 0;
    }
}
