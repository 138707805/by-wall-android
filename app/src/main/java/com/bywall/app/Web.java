package com.bywall.app;

import android.content.Context;
import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;

/** 배경화면·로그인·메인 화면이 함께 쓰는 주소, WebView 설정, 세션 확인. */
final class Web {
    static final String HQ_URL = "https://ai-company-hq-3y8.pages.dev/";
    static final String WALL_URL = HQ_URL + "wall.html";
    static final int BACKGROUND = 0xFF060608;

    private static final String SESSION_COOKIE = "hq_session=";

    private Web() {
    }

    static void configure(WebView web) {
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setGeolocationEnabled(false);
        settings.setUserAgentString(userAgent(web.getContext()));

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(web, true);

        web.setBackgroundColor(BACKGROUND);
        web.setOverScrollMode(WebView.OVER_SCROLL_NEVER);
    }

    /** 기기의 WebView UA에서 WebView 표식만 뺀 일반 Chrome UA. 버전은 기기 엔진을 그대로 따라간다. */
    static String userAgent(Context context) {
        return WebSettings.getDefaultUserAgent(context)
                .replace("; wv)", ")")
                .replaceFirst("Version/[0-9.]+ ", "");
    }

    static boolean isHq(Uri uri) {
        return "https".equals(uri.getScheme()) && Uri.parse(HQ_URL).getHost().equals(uri.getHost());
    }

    /** Cloudflare Pages가 /wall.html을 /wall로 돌려보내므로 둘 다 벽으로 본다. */
    static boolean isWall(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return isHq(uri) && ("/wall.html".equals(uri.getPath()) || "/wall".equals(uri.getPath()));
    }

    static String cookies() {
        return CookieManager.getInstance().getCookie(HQ_URL);
    }

    static boolean hasSession(String cookies) {
        return cookies != null && cookies.contains(SESSION_COOKIE);
    }

    /** 네트워크를 쓰므로 백그라운드 스레드에서 부른다. null이면 서버에 확인하지 못한 것이다. */
    static Boolean isLoggedIn(String cookies, String userAgent) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(HQ_URL + "api/auth/session").openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("Cookie", cookies);
            connection.setRequestProperty("User-Agent", userAgent);
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED) return false;
            if (code != HttpURLConnection.HTTP_OK) return null;
            try (InputStream in = connection.getInputStream();
                 Scanner body = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
                return new JSONObject(body.hasNext() ? body.next() : "").optBoolean("authenticated");
            }
        } catch (IOException | JSONException | RuntimeException e) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
