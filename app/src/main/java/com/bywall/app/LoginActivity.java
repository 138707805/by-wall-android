package com.bywall.app;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * HQ 화면을 가운데에 띄워 로그인한다. 쿠키는 앱 전체가 공유하므로 배경화면에도 바로 적용된다.
 * 위: 안내 한 줄, 가운데: HQ WebView, 아래 고정 바: [닫기] [배경화면 적용].
 * 로그인 전에도 언제든 아래 [배경화면 적용]을 누를 수 있고, 배경화면 설정 화면에서 돌아오면 MainActivity로 복귀한다.
 */
public final class LoginActivity extends Activity {
    private static final long POLL_MS = 2000;
    private static final int GUIDE_BG = 0xFF14161C;

    // evaluateJavascript는 Promise를 기다리지 않으므로, 결과를 window에 두고 다음 확인 때 읽는다.
    private static final String CHECK_SESSION = "(function(){"
            + "fetch('/api/auth/session',{cache:'no-store'}).then(function(r){return r.json();})"
            + ".then(function(s){window.__byWallLoggedIn=s.authenticated===true;}).catch(function(){});"
            + "return window.__byWallLoggedIn===true;})()";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextView guide;
    private boolean loggedIn;
    private boolean leftForWallpaper;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (web != null) {
                String url = web.getUrl();
                if (url != null && Web.isHq(Uri.parse(url))) {
                    web.evaluateJavascript(CHECK_SESSION, result -> {
                        if ("true".equals(result)) onLoggedIn();
                    });
                }
            }
            handler.postDelayed(this, POLL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            web = new WebView(this);
            Web.configure(web);
        } catch (RuntimeException e) { // WebView가 없거나 업데이트 중인 기기
            Toast.makeText(this, R.string.webview_unavailable, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                finish();
                return true;
            }
        });

        setContentView(buildLayout());
        web.loadUrl(Web.HQ_URL);
    }

    /** 위 안내 바 + 가운데 WebView + 아래 고정 버튼 바. */
    private View buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        root.setFitsSystemWindows(true);

        guide = new TextView(this);
        guide.setText(R.string.login_guide);
        guide.setTextColor(getColor(R.color.text));
        guide.setTextSize(15);
        guide.setGravity(Gravity.CENTER);
        guide.setPadding(dp(16), dp(12), dp(16), dp(12));
        guide.setBackgroundColor(GUIDE_BG);
        root.addView(guide, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(10), dp(12), dp(12));

        Button close = makeButton(R.string.close, R.drawable.button_outline, R.color.text, 17);
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(0, dp(60), 1f);
        closeLp.rightMargin = dp(10);
        bar.addView(close, closeLp);

        Button apply = makeButton(R.string.apply_from_login, R.drawable.button_primary, R.color.bg, 20);
        apply.setOnClickListener(v -> applyWallpaper());
        bar.addView(apply, new LinearLayout.LayoutParams(0, dp(60), 2f));

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private Button makeButton(int text, int background, int textColor, int textSizeSp) {
        Button button = new Button(this);
        button.setText(text);
        button.setBackgroundResource(background);
        button.setTextColor(getColor(textColor));
        button.setTextSize(textSizeSp);
        button.setAllCaps(false);
        button.setTypeface(null, Typeface.BOLD);
        button.setStateListAnimator(null);
        button.setMinimumHeight(dp(56));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** 로그인이 확인되면 안내 줄만 바꾸고 토스트를 띄운다. 화면은 그대로 두어 아래 [배경화면 적용]을 바로 누르게 한다. */
    private void onLoggedIn() {
        if (loggedIn || isFinishing()) return;
        loggedIn = true;
        CookieManager.getInstance().flush();
        guide.setText(R.string.login_done_guide);
        guide.setTextColor(getColor(R.color.accent));
        Toast.makeText(this, R.string.status_in, Toast.LENGTH_SHORT).show();
    }

    /** 쿠키를 저장한 뒤 시스템 라이브 배경화면 화면을 연다. 돌아오면 MainActivity로 복귀한다. */
    private void applyWallpaper() {
        CookieManager.getInstance().flush();
        leftForWallpaper = true;
        Intent direct = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                        new ComponentName(this, BYWallService.class));
        if (!openFirst(R.string.wallpaper_unavailable, direct,
                new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))) {
            leftForWallpaper = false;
        }
    }

    /** 기기가 지원하는 첫 화면을 연다. 모두 안 되면 안내만 띄운다. */
    private boolean openFirst(int failureText, Intent... screens) {
        for (Intent screen : screens) {
            try {
                startActivity(screen);
                return true;
            } catch (RuntimeException e) { // ActivityNotFoundException, 제조사별 SecurityException
                // 다음 화면을 시도한다
            }
        }
        Toast.makeText(this, failureText, Toast.LENGTH_LONG).show();
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web == null) return;
        if (leftForWallpaper) { // 배경화면 설정 화면에서 돌아오면 MainActivity로 복귀한다
            finish();
            return;
        }
        web.onResume();
        handler.postDelayed(poll, POLL_MS);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(poll);
        if (web != null) {
            web.onPause();
            CookieManager.getInstance().flush();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(poll);
        if (web != null) {
            if (web.getParent() != null) ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
