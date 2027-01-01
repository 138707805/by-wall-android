package com.bywall.app;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/** HQ 화면을 그대로 띄워 로그인한다. 쿠키는 앱 전체가 공유하므로 배경화면에도 바로 적용된다. */
public final class LoginActivity extends Activity {
    private static final long POLL_MS = 2000;

    // evaluateJavascript는 Promise를 기다리지 않으므로, 결과를 window에 두고 다음 확인 때 읽는다.
    private static final String CHECK_SESSION = "(function(){"
            + "fetch('/api/auth/session',{cache:'no-store'}).then(function(r){return r.json();})"
            + ".then(function(s){window.__byWallLoggedIn=s.authenticated===true;}).catch(function(){});"
            + "return window.__byWallLoggedIn===true;})()";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            String url = web.getUrl();
            if (url != null && Web.isHq(Uri.parse(url))) {
                web.evaluateJavascript(CHECK_SESSION, result -> {
                    if ("true".equals(result)) onLoggedIn();
                });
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
        setContentView(web);
        web.loadUrl(Web.HQ_URL);
    }

    private void onLoggedIn() {
        if (isFinishing()) return;
        CookieManager.getInstance().flush();
        Toast.makeText(this, R.string.status_in, Toast.LENGTH_SHORT).show();
        finish();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        handler.postDelayed(poll, POLL_MS);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(poll);
        web.onPause();
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            if (web.getParent() != null) ((ViewGroup) web.getParent()).removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
