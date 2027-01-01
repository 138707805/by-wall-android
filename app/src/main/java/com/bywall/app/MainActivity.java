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

/**
 * 화면 아래(엄지 영역)에 버튼을 항상 같은 순서로 고정한다:
 * [절전 제외 켜기(필요할 때만)] [범용 비서실 로그인] [배경화면으로 바로 적용].
 * 로그인 여부와 상관없이 가장 큰 민트 버튼은 언제나 '배경화면으로 바로 적용'이다.
 */
public final class MainActivity extends Activity {
    private TextView status;
    private Button primary;
    private Button loginButton;
    private Button batteryButton;
    private int lastCheck;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        status = findViewById(R.id.status);
        primary = findViewById(R.id.primary);
        loginButton = findViewById(R.id.login);
        batteryButton = findViewById(R.id.battery);
        primary.setText(R.string.apply_now);
        primary.setOnClickListener(v -> applyWallpaper());
        loginButton.setText(R.string.login_btn);
        loginButton.setOnClickListener(v -> login());
        batteryButton.setText(R.string.battery_exempt);
        batteryButton.setOnClickListener(v -> requestBatteryExemption());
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
            render(R.string.webview_unavailable);
            return;
        }
        // 쿠키만으로 먼저 그리고, 만료됐는지는 서버 답을 받아 고친다.
        boolean hasSession = Web.hasSession(cookies);
        render(hasSession ? R.string.status_in : R.string.status_out);
        int check = ++lastCheck;
        if (!hasSession) return;
        new Thread(() -> {
            Boolean loggedIn = Web.isLoggedIn(cookies, userAgent);
            runOnUiThread(() -> {
                if (check != lastCheck) return; // 그사이 다시 확인을 시작했으면 옛 결과는 버린다
                if (loggedIn == null) render(R.string.status_unverified);
                else if (!loggedIn) render(R.string.status_out);
            });
        }).start();
    }

    /** 버튼은 로그인 상태로 바꾸지 않는다. 상태 글씨와 '절전 제외 켜기'만 갱신한다. */
    private void render(int loginStatus) {
        boolean applied = isApplied();
        status.setText(getString(loginStatus) + "\n"
                + getString(applied ? R.string.status_applied : R.string.status_not_applied));
        batteryButton.setVisibility(applied && !isBatteryExempt() ? View.VISIBLE : View.GONE);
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
