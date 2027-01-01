package com.bywall.app;

import android.app.Activity;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

/** 지금 해야 할 일 하나만 큰 버튼으로 보여 준다: 로그인 → 배경화면 적용 → 절전 제외. */
public final class MainActivity extends Activity {
    private TextView status;
    private Button primary;
    private Button secondary;
    private boolean startedLoggedOut;
    private int lastCheck;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);
        primary = findViewById(R.id.primary);
        secondary = findViewById(R.id.secondary);
    }

    /** 로그인·배경화면 설정·절전 설정 화면에서 돌아올 때마다 다시 확인한다. */
    @Override
    protected void onResume() {
        super.onResume();
        String cookies;
        String userAgent;
        try {
            cookies = Web.cookies();
            userAgent = Web.userAgent(this);
        } catch (RuntimeException e) { // WebView가 없거나 업데이트 중인 기기
            render(false, R.string.webview_unavailable);
            return;
        }
        // 쿠키만으로 먼저 그리고, 만료됐는지는 서버 답을 받아 고친다.
        boolean hasSession = Web.hasSession(cookies);
        render(hasSession, hasSession ? R.string.status_in : R.string.status_out);
        int check = ++lastCheck;
        if (!hasSession) return;
        new Thread(() -> {
            Boolean loggedIn = Web.isLoggedIn(cookies, userAgent);
            runOnUiThread(() -> {
                if (check != lastCheck) return; // 그사이 다시 확인을 시작했으면 옛 결과는 버린다
                if (loggedIn == null) render(true, R.string.status_unverified);
                else if (!loggedIn) render(false, R.string.status_out);
            });
        }).start();
    }

    private void render(boolean loggedIn, int loginStatus) {
        boolean applied = isApplied();
        startedLoggedOut |= !loggedIn;
        primary.setVisibility(View.VISIBLE);
        if (!loggedIn) {
            status.setText(applied
                    ? getString(R.string.status_applied) + " · " + getString(loginStatus)
                    : getString(loginStatus));
            show(primary, R.string.step_login, this::login);
            show(secondary, applied ? R.string.reapply : R.string.step_apply, this::applyWallpaper);
        } else if (!applied) {
            status.setText(loginStatus);
            show(primary, startedLoggedOut ? R.string.step_apply : R.string.apply, this::applyWallpaper);
            show(secondary, R.string.login, this::login);
        } else if (!isBatteryExempt()) {
            status.setText(getString(R.string.status_applied) + "\n" + getString(R.string.battery_hint));
            show(primary, R.string.battery_exempt, this::requestBatteryExemption);
            show(secondary, R.string.reapply, this::applyWallpaper);
        } else {
            status.setText(R.string.status_applied);
            primary.setVisibility(View.GONE);
            show(secondary, R.string.reapply, this::applyWallpaper);
        }
    }

    private void show(Button button, int text, Runnable action) {
        button.setText(text);
        button.setOnClickListener(v -> action.run());
    }

    private boolean isApplied() {
        WallpaperInfo info = WallpaperManager.getInstance(this).getWallpaperInfo();
        return info != null && info.getComponent().equals(new ComponentName(this, BYWallService.class));
    }

    private boolean isBatteryExempt() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }

    private void login() {
        startActivity(new Intent(this, LoginActivity.class));
    }

    private void applyWallpaper() {
        Intent direct = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        new ComponentName(this, BYWallService.class));
        openFirst(R.string.wallpaper_unavailable, direct,
                new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
    }

    private void requestBatteryExemption() {
        Intent request = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", getPackageName(), null));
        openFirst(R.string.battery_unavailable, request,
                new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }

    /** 기기가 지원하는 첫 화면을 연다. 모두 안 되면 안내만 띄운다. */
    private void openFirst(int failureText, Intent... screens) {
        for (Intent screen : screens) {
            try {
                startActivity(screen);
                return;
            } catch (RuntimeException e) { // ActivityNotFoundException, 제조사별 SecurityException
                // 다음 화면을 시도한다
            }
        }
        Toast.makeText(this, failureText, Toast.LENGTH_LONG).show();
    }
}
