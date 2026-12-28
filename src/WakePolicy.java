package io.github.donghfu.checkin;

/** Policy shared by the real alarm and the isolated screen-only test. */
final class WakePolicy {
    enum Action { READY, WAKE, WAIT, DISMISS_SWIPE, STOP }
    static Action decide(boolean interactive, boolean keyguard, boolean deviceLocked,
                         boolean secure, boolean started, boolean requested, boolean expired) {
        if (expired) return Action.STOP;
        if (interactive && !keyguard && !deviceLocked) return Action.READY;
        // Never ask the system to dismiss a PIN, pattern, password or biometric lock.
        if (secure || deviceLocked) return Action.STOP;
        if (!started) return Action.WAKE;
        if (interactive && keyguard && !requested) return Action.DISMISS_SWIPE;
        return Action.WAIT;
    }

    static boolean canContinue(boolean test, int direction, boolean armed) {
        return !test && armed && (direction==1 || direction==2);
    }
}
