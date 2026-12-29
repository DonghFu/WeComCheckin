package io.github.donghfu.checkin;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.util.Log;
import android.os.SystemClock;

/** Start a new operation once. A retry and its verification stay in the same task. */
final class WeComLaunch {
    static final String FRESH="freshWeComTask";
    static final String WAITING="已请求重新打开企微，未识别到首页，请检查登录状态或启动弹窗";

    private final long retryAt=SystemClock.elapsedRealtime()+2000;
    private boolean reopened;

    // Some versions finish the splash activity while the old main activity is exiting.
    // Only an initial launch can reach this fallback. Never clear the task twice.
    void missing(CheckService service){
        if(reopened || SystemClock.elapsedRealtime()<retryAt)return;
        reopened=true;
        service.startActivity(launcher(service));
        Log.i("CheckinLaunch","启动页退出，补开企微一次");
    }

    private static Intent launcher(CheckService service){
        Intent launcher=service.getPackageManager().getLaunchIntentForPackage(Rules.PKG);
        ComponentName entry=launcher==null?null:launcher.getComponent();
        if(entry==null || !Rules.PKG.equals(entry.getPackageName()))throw new ActivityNotFoundException();
        return launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    // Keep a pending launch until a home tab has been recognized.
    static WeComLaunch open(CheckService service){
        return open(service,false);
    }
    static WeComLaunch open(CheckService service,boolean forceFresh){
        Intent launcher=launcher(service);
        boolean fresh=forceFresh || Schedule.prefs(service).getBoolean(FRESH,false);
        if(fresh)launcher.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        service.startActivity(launcher);
        Log.i("CheckinLaunch",fresh?"企微 · 重建任务栈":"企微 · 恢复原任务");
        return fresh?new WeComLaunch():null;
    }
}
