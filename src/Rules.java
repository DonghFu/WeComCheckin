package io.github.donghfu.checkin;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure matching rules. A short label on a random screen must never be a target. */
public final class Rules {
    public static final String PKG = "com.tencent.wework";
    static final String PREFIX = PKG + ":id/";
    private Rules() {}

    private static final Pattern AFTER = Pattern.compile("请?("+Punch.TIME+")后打卡[。！!]?");

    // WeCom keeps the absolute time hint visible even after the button becomes available.
    static boolean waiting(String text, Calendar now) {
        if (!text.contains("后")) return false;
        String hint = text.replace('：', ':').replaceAll("[\\s\\u3000\\u00a0]+", "");
        if (!hint.contains("后打卡")) return false;
        Matcher match = AFTER.matcher(hint);
        if (!match.matches()) return true; // Relative or ambiguous time, keep blocking.
        String[] clock = match.group(1).split(":");
        int earliest = Integer.parseInt(clock[0])*3600 + Integer.parseInt(clock[1])*60
            + (clock.length==3 ? Integer.parseInt(clock[2]) : 0);
        int current = now.get(Calendar.HOUR_OF_DAY)*3600 + now.get(Calendar.MINUTE)*60
            + now.get(Calendar.SECOND);
        return current < earliest;
    }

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
