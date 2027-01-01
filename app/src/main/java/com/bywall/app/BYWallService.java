package com.bywall.app;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.View;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/** wall.html을 창에 붙이지 않은 WebView로 띄우고, 그 화면을 배경화면 서피스에 직접 그린다. */
public final class BYWallService extends WallpaperService {
    private static final String TAG = "BYWall";

    private static final long FRAME_MS = 30; // 다음 vsync에 맞춰지면 약 30fps(33ms)가 된다
    private static final long IDLE_MS = 1500;
    private static final long BUSY_MS = 3000;
    private static final long RETRY_MS = 5000;
    private static final long REFRESH_MS = 60_000;

    private static final String NOTIFY_PAGE = "document.dispatchEvent(new Event('visibilitychange'));";

    // 창에 붙지 않은 WebView는 document.hidden이 true일 수 있어 wall.html의 30초 갱신이 멈춘다.
    // 그래서 배경화면이 실제로 보이는지를 대신 알려 준다.
    private static final String OVERRIDE_VISIBILITY =
            "Object.defineProperty(document,'hidden',{configurable:true,"
                    + "get:function(){return window.__byWallHidden;}});"
                    + "Object.defineProperty(document,'visibilityState',{configurable:true,"
                    + "get:function(){return window.__byWallHidden?'hidden':'visible';}});";

    @Override
    public Engine onCreateEngine() {
        return new WallEngine();
    }

    private final class WallEngine extends Engine implements Choreographer.FrameCallback {
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Choreographer choreographer = Choreographer.getInstance();
        private final Runnable load = this::load;
        private final Runnable refresh = this::refresh;

        private WebView web;
        private int width;
        private int height;
        private boolean shown;
        private boolean hasSurface;
        private boolean ready;  // 페이지를 그려도 되는 상태
        private boolean failed; // 마지막 로드가 실패해 다시 불러와야 하는 상태

        private boolean dirty;
        private long lastFrame;
        private long busyUntil;

        // ---- 생명주기 ----

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            setTouchEventsEnabled(true);
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            hasSurface = true;
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int newWidth, int newHeight) {
            super.onSurfaceChanged(holder, format, newWidth, newHeight);
            width = newWidth;
            height = newHeight;
            if (web == null) load();
            else layoutWeb();
            drawBusy();
        }

        @Override
        public void onSurfaceRedrawNeeded(SurfaceHolder holder) {
            super.onSurfaceRedrawNeeded(holder);
            draw();
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            hasSurface = false;
            choreographer.removeFrameCallback(this);
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            super.onVisibilityChanged(visible);
            shown = visible;
            if (visible) {
                if (web != null) web.onResume();
                // 로그인 전 벽이 로그인 화면으로 넘어가 있었다면 벽으로 되돌린다.
                if (failed || (ready && !Web.isWall(web.getUrl()))) load();
                else if (ready) tellPageVisibility();
                handler.postDelayed(refresh, REFRESH_MS);
                drawBusy();
            } else {
                handler.removeCallbacksAndMessages(null);
                choreographer.removeFrameCallback(this);
                if (web != null) {
                    tellPageVisibility();
                    // pauseTimers()는 앱의 모든 WebView를 멈춰 로그인 화면까지 얼리므로 쓰지 않는다.
                    web.onPause();
                }
            }
        }

        @Override
        public void onTouchEvent(MotionEvent event) {
            super.onTouchEvent(event);
            if (!ready) return;
            try {
                web.dispatchTouchEvent(event);
            } catch (RuntimeException e) {
                Log.w(TAG, "터치 전달 실패", e);
            }
            drawBusy();
        }

        @Override
        public void onDestroy() {
            shown = false;
            handler.removeCallbacksAndMessages(null);
            choreographer.removeFrameCallback(this);
            destroyWeb();
            super.onDestroy();
        }

        // ---- 페이지 ----

        private void load() {
            handler.removeCallbacks(load);
            failed = false;
            try {
                if (web == null) {
                    web = new WallWebView(BYWallService.this);
                    Web.configure(web);
                    web.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                    web.setVerticalScrollBarEnabled(false);
                    web.setHorizontalScrollBarEnabled(false);
                    web.setOnLongClickListener(v -> true); // 글자 선택 팝업은 창이 없으면 띄울 수 없다
                    web.setWebViewClient(new WallClient());
                    layoutWeb();
                }
                web.loadUrl(Web.WALL_URL);
            } catch (RuntimeException e) { // WebView가 없거나 업데이트 중인 기기
                Log.w(TAG, "WebView 시작 실패", e);
                destroyWeb();
                fail();
            }
        }

        private void fail() {
            failed = true;
            ready = false;
            handler.removeCallbacks(load);
            if (shown) handler.postDelayed(load, RETRY_MS);
            drawBusy();
        }

        private void refresh() {
            runJs(NOTIFY_PAGE);
            handler.postDelayed(refresh, REFRESH_MS);
        }

        private void tellPageVisibility() {
            runJs("window.__byWallHidden=" + !shown + ";" + NOTIFY_PAGE);
        }

        private void runJs(String script) {
            if (!ready) return;
            try {
                web.evaluateJavascript(script, null);
            } catch (RuntimeException e) {
                Log.w(TAG, "스크립트 실행 실패", e);
            }
        }

        private void layoutWeb() {
            web.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            web.layout(0, 0, width, height);
        }

        private void destroyWeb() {
            ready = false;
            if (web == null) return;
            WebView old = web;
            web = null;
            try {
                old.destroy();
            } catch (RuntimeException e) {
                Log.w(TAG, "WebView 정리 실패", e);
            }
        }

        // ---- 그리기 ----

        /** 로드·터치 직후처럼 화면이 바뀔 만한 동안은 invalidate 신호가 없어도 계속 그린다. */
        private void drawBusy() {
            busyUntil = SystemClock.uptimeMillis() + BUSY_MS;
            scheduleFrame(FRAME_MS);
        }

        private void onPageInvalidated() {
            dirty = true;
            scheduleFrame(FRAME_MS);
        }

        private void scheduleFrame(long interval) {
            choreographer.removeFrameCallback(this);
            if (!shown || !hasSurface) return;
            long wait = lastFrame + interval - SystemClock.uptimeMillis();
            choreographer.postFrameCallbackDelayed(this, Math.max(0, wait));
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            lastFrame = SystemClock.uptimeMillis();
            dirty = false;
            draw();
            scheduleFrame(dirty || lastFrame < busyUntil ? FRAME_MS : IDLE_MS);
        }

        private void draw() {
            if (!hasSurface) return;
            SurfaceHolder holder = getSurfaceHolder();
            Canvas canvas = null;
            try {
                canvas = holder.lockCanvas();
                if (canvas == null) return;
                canvas.drawColor(Web.BACKGROUND);
                if (ready) {
                    // 부모 뷰가 해 주던 스크롤 처리를 직접 한다.
                    web.computeScroll();
                    canvas.translate(-web.getScrollX(), -web.getScrollY());
                    web.draw(canvas);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "그리기 실패", e);
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "서피스 반납 실패", e);
                    }
                }
            }
        }

        /** 창이 없는 뷰의 invalidate는 시스템이 버리므로 여기서 가로채 다시 그릴 때를 안다. */
        private final class WallWebView extends WebView {
            WallWebView(Context context) {
                super(context);
            }

            @Override
            public void invalidate() {
                super.invalidate();
                onPageInvalidated();
            }

            @Override
            public void postInvalidateOnAnimation() { // Chromium이 새 프레임을 알릴 때 쓰는 경로
                super.postInvalidateOnAnimation();
                onPageInvalidated();
            }
        }

        private final class WallClient extends WebViewClient {
            @Override
            public void onPageFinished(WebView view, String url) {
                if (failed) return; // 오류 페이지는 그리지 않고 배경색을 유지한다
                ready = true;
                runJs(OVERRIDE_VISIBILITY);
                tellPageVisibility();
                drawBusy();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) fail();
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse response) {
                if (request.isForMainFrame() && response.getStatusCode() >= 500) fail();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !Web.isHq(request.getUrl()); // 배경화면에는 뒤로가기가 없으므로 HQ 밖으로 나가지 않는다
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view == web) { // true를 돌려줘야 앱 프로세스가 함께 죽지 않는다
                    destroyWeb();
                    fail();
                }
                return true;
            }
        }
    }
}
