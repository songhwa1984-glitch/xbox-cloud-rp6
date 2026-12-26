package com.han.xboxcloud;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;
import android.app.ProgressDialog;
import android.content.pm.PackageInfo;
import android.provider.Settings;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import androidx.webkit.ScriptHandler;
import java.io.ByteArrayOutputStream;
import java.util.Collections;

public class MainActivity extends Activity {
    private static final String CLOUD_URL = "https://www.xbox.com/play";
    private static final String REMOTE_URL = "https://www.xbox.com/remoteplay";
    // playMode: 0 = 클라우드, 1 = 리모트 플레이
    private String urlForPlayMode(int mode) { return mode == 1 ? REMOTE_URL : CLOUD_URL; }
    private static final String UPDATE_API =
        "https://api.github.com/repos/songhwa1984-glitch/xbox-cloud-rp6/releases/latest";
    // Modern desktop Chrome UA: Xbox Cloud serves full experience + Gamepad API
    private static final String UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0";

    private WebView webView;
    private Button modeButton;
    private ValueCallback<Uri[]> fileCallback;
    private SharedPreferences prefs;
    private TextView statsView;
    private ScriptHandler bxScriptHandler;
    private String bxScript;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private static final String UA_MOBILE =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private String uaForMode(int mode) { return mode == 1 ? UA_MOBILE : UA; }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);

        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        w.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        w.setStatusBarColor(Color.BLACK);
        w.setNavigationBarColor(Color.BLACK);
        if (prefs.getBoolean("lowLatency", true)) requestHighestRefreshRate(w);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        // Low-latency rendering: hardware layer, no scrollbars/overscroll/animations
        webView.setLayerType(prefs.getBoolean("lowLatency", true)
                ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE, null);
        webView.setVerticalScrollBarEnabled(true);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        webView.setNestedScrollingEnabled(true);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUserAgentString(uaForMode(prefs.getInt("resMode", 0)));
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 26) {
            s.setSafeBrowsingEnabled(true);
        }
        // Render priority (deprecated but harmless hint on older WebViews)
        try { s.setRenderPriority(WebSettings.RenderPriority.HIGH); } catch (Exception ignored) {}

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                return handleUrl(req.getUrl());
            }
            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(Uri.parse(url));
            }
            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                injectBetterXcloudFallback(url);
            }
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                injectScrollFix();
            }
            private boolean handleUrl(Uri uri) {
                String scheme = uri.getScheme();
                if (scheme == null) return true;
                if (scheme.equals("http") || scheme.equals("https")) {
                    String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
                    if (host.endsWith("xbox.com") || host.endsWith("microsoft.com")
                            || host.endsWith("microsoftonline.com") || host.endsWith("live.com")
                            || host.endsWith("windows.net") || host.endsWith("msauth.net")
                            || host.endsWith("msftauth.net") || host.endsWith("bing.com")) {
                        return false; // keep inside
                    }
                    return false; // keep other https inside too (login redirects etc.)
                }
                // Non-http schemes: try external app, swallow failures
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, uri);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                } catch (Exception ignored) {}
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    @Override public void run() { request.grant(request.getResources()); }
                });
            }
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    Intent i = params.createIntent();
                    startActivityForResult(i, 1001);
                    return true;
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
            }
        });

        setupBetterXcloud();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(webView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        // Settings gear (translucent, top-right) + optional stream stats (top-left)
        Button gear = new Button(this);
        gear.setText("\u2699");
        gear.setTextSize(18);
        gear.setAlpha(0.45f);
        gear.setBackgroundColor(0x66000000);
        gear.setTextColor(Color.WHITE);
        gear.setPadding(0, 0, 0, 0);
        FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(110, 110);
        gp.gravity = Gravity.TOP | Gravity.END;
        root.addView(gear, gp);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        // Quick mode toggle (left of gear): 클라우드 <-> 리모트 플레이
        modeButton = new Button(this);
        modeButton.setTextSize(13);
        modeButton.setAlpha(0.55f);
        modeButton.setBackgroundColor(0x66000000);
        modeButton.setTextColor(Color.WHITE);
        modeButton.setPadding(24, 0, 24, 0);
        updateModeButton();
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, 110);
        mp.gravity = Gravity.TOP | Gravity.END;
        mp.rightMargin = 118;
        root.addView(modeButton, mp);
        modeButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int next = prefs.getInt("playMode", 0) == 1 ? 0 : 1;
                switchPlayMode(next);
            }
        });
        statsView = new TextView(this);
        statsView.setTextColor(Color.WHITE);
        statsView.setBackgroundColor(0x66000000);
        statsView.setTextSize(13);
        statsView.setPadding(16, 8, 16, 8);
        statsView.setClickable(false);
        statsView.setFocusable(false);
        statsView.setVisibility(prefs.getBoolean("showStats", false) ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.TOP | Gravity.START;
        root.addView(statsView, sp);
        setContentView(root);
        startStatsPolling();
        startScrollFixPolling();

        hideSystemUi();
        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState);
        } else {
            webView.loadUrl(urlForPlayMode(prefs.getInt("playMode", 0)));
        }
        webView.requestFocus();
        if (prefs.getBoolean("autoUpdate", true)) {
            handler.postDelayed(new Runnable() {
                @Override public void run() { checkForUpdate(false); }
            }, 4000);
        }
    }

    /** Pick the display mode with the highest refresh rate (low latency). */
    private void requestHighestRefreshRate(Window w) {
        try {
            Display display = getWindowManager().getDefaultDisplay();
            Display.Mode[] modes = display.getSupportedModes();
            Display.Mode best = display.getMode();
            for (Display.Mode m : modes) {
                if (m.getRefreshRate() > best.getRefreshRate()) best = m;
            }
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.preferredDisplayModeId = best.getModeId();
            if (Build.VERSION.SDK_INT >= 30) {
                lp.preferredRefreshRate = best.getRefreshRate();
            }
            w.setAttributes(lp);
        } catch (Exception ignored) {}
    }

    private void hideSystemUi() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Only intercept Android Back. Gamepad buttons pass through to WebView.
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1002 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importDll(data.getData());
            return;
        }
        if (requestCode == 1001 && fileCallback != null) {
            Uri[] result = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }


    private TextView label(String t) {
        TextView v = new TextView(this); v.setText(t); v.setTextSize(16);
        v.setPadding(0, 24, 0, 8); return v;
    }
    private TextView note(String t) {
        TextView v = new TextView(this); v.setText(t); v.setTextSize(13);
        v.setTextColor(0xFF666666); return v;
    }
    private void updateModeButton() {
        if (modeButton != null) {
            modeButton.setText(prefs.getInt("playMode", 0) == 1 ? "리모트" : "클라우드");
        }
    }
    private void switchPlayMode(int mode) {
        prefs.edit().putInt("playMode", mode).apply();
        updateModeButton();
        webView.loadUrl(urlForPlayMode(mode));
        Toast.makeText(this, mode == 1 ? "리모트 플레이로 전환" : "클라우드로 전환",
                Toast.LENGTH_SHORT).show();
        hideSystemUi();
    }
    private void showSettings() {
        final int oldMode = prefs.getInt("resMode", 0);
        final int oldPlayMode = prefs.getInt("playMode", 0);
        final boolean oldBxc = prefs.getBoolean("betterXcloud", true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48, 16, 48, 16);

        box.addView(label("플레이 모드"));
        final RadioGroup playGroup = new RadioGroup(this);
        String[] playModes = {"클라우드 (Game Pass 게임 스트리밍)",
                "리모트 플레이 (내 Xbox 본체 게임 실행)"};
        for (int i = 0; i < playModes.length; i++) {
            RadioButton r = new RadioButton(this); r.setText(playModes[i]); r.setId(i);
            if (i == oldPlayMode) r.setChecked(true);
            playGroup.addView(r);
        }
        box.addView(playGroup);
        box.addView(note("리모트 플레이: 본인 Xbox 본체에 설치된 게임을 실행합니다 (FC 27도 본체에 설치돼 있어야 합니다). "
            + "본체에서 설정 > 기기 및 연결 > 원격 기능 켜기, 전원 모드는 절전(Sleep)으로 두고, "
            + "같은 Microsoft 계정으로 로그인하세요. 화면 오른쪽 위 '클라우드/리모트' 버튼으로도 바로 전환할 수 있고, "
            + "마지막 모드가 저장돼 다음 실행 때 그대로 열립니다."));

        box.addView(label("해상도 / 화질 모드"));
        final RadioGroup resGroup = new RadioGroup(this);
        String[] modes = {"자동 (데스크톱 UA)", "720p 우선 · 저지연 (모바일 UA)",
                "1080p 우선 · 고화질 (데스크톱 UA)", "1080p HQ 우선 (데스크톱 UA + 전체화면 스케일)"};
        for (int i = 0; i < modes.length; i++) {
            RadioButton r = new RadioButton(this); r.setText(modes[i]); r.setId(i);
            if (i == oldMode) r.setChecked(true);
            resGroup.addView(r);
        }
        box.addView(resGroup);
        box.addView(note("UA 전환으로 서버에 힌트만 줍니다. 최종 해상도/비트레이트는 Xbox 서버와 네트워크가 결정합니다. 변경 시 페이지가 새로고침됩니다."));

        final CheckBox lowLat = new CheckBox(this);
        lowLat.setText("저지연 모드 (FC27용: 최대 주사율 + 하드웨어 가속)");
        lowLat.setChecked(prefs.getBoolean("lowLatency", true));
        box.addView(lowLat);

        final CheckBox stats = new CheckBox(this);
        stats.setText("스트림 상태 표시 (해상도/FPS 오버레이)");
        stats.setChecked(prefs.getBoolean("showStats", false));
        box.addView(stats);

        box.addView(label("Better xCloud"));
        final CheckBox bxc = new CheckBox(this);
        bxc.setText("Better xCloud 사용 (1080p HQ·코덱·비트레이트 설정, 기본 켜짐)");
        bxc.setChecked(prefs.getBoolean("betterXcloud", true));
        box.addView(bxc);
        box.addView(note("오픈소스 Better xCloud 스크립트(redphx, MIT)를 페이지 시작 시점에 주입합니다. "
            + "켜면 게임 화면 왼쪽 위 메뉴에서 해상도(클라우드/리모트 각각), 코덱 프로필, 최대 비트레이트 등을 조절할 수 있습니다. "
            + "변경 시 페이지가 새로고침됩니다. 문제가 생기면 끄고 다시 시도하세요."));

        box.addView(label("Lossless Scaling 프레임 생성 (턴제 게임용)"));
        box.addView(note("이 앱(WebView) 안에서는 프레임 생성을 직접 적용할 수 없습니다. "
            + "Android가 다른 앱의 Vulkan 스왑체인 후킹을 막아서, 실제 적용은 화면 캡처+오버레이 방식의 "
            + "외부 LSFG-Android 앱이 필요합니다 (약 50~80ms 지연 추가, FC27에는 비추천). "
            + "아래 토글/배율은 설정을 저장만 하며, 이 앱만으로는 화면이 바뀌지 않습니다."));
        final CheckBox lsfg = new CheckBox(this);
        lsfg.setText("프레임 생성 사용 (설정 저장 · 외부 앱에서 적용)");
        lsfg.setChecked(prefs.getBoolean("lsfgOn", false));
        box.addView(lsfg);
        final RadioGroup mult = new RadioGroup(this);
        mult.setOrientation(RadioGroup.HORIZONTAL);
        int curMult = prefs.getInt("lsfgMult", 2);
        for (int m = 2; m <= 4; m++) {
            RadioButton r = new RadioButton(this); r.setText(m + "x"); r.setId(m);
            if (m == curMult) r.setChecked(true);
            mult.addView(r);
        }
        box.addView(mult);
        final TextView dllInfo = new TextView(this);
        dllInfo.setText(dllStatus());
        box.addView(dllInfo);
        Button pick = new Button(this);
        pick.setText("Lossless.dll 가져오기 (본인 구매 파일)");
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(i, 1002); } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "파일 선택기를 열 수 없습니다", Toast.LENGTH_SHORT).show();
                }
            }
        });
        box.addView(pick);
        Button del = new Button(this);
        del.setText("가져온 dll 삭제");
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new File(getFilesDir(), "Lossless.dll").delete();
                prefs.edit().remove("dllName").apply();
                dllInfo.setText(dllStatus());
            }
        });
        box.addView(del);
        Button ext = new Button(this);
        ext.setText("LSFG-Android 받기 (GitHub 릴리스 열기)");
        ext.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/FrankBarretta/LSFG-Android/releases/tag/0.1.0"))); }
                catch (Exception ignored) {}
            }
        });
        box.addView(ext);
        box.addView(note("사용법: LSFG-Android 설치 → 그 앱에서 본인 Lossless.dll 선택 → 오버레이/캡처 권한 허용 → 배율 설정 후 이 앱으로 돌아와 게임 실행. dll은 이 앱에 포함되지 않으며 재배포하지 않습니다."));

        box.addView(label("자동 업데이트 (GitHub Releases)"));
        box.addView(note("현재 버전: " + currentVersionName()
            + " · 앱 실행 시 새 버전이 있으면 알려줍니다. 설치는 한 번 탭해야 합니다 (자동 설치는 Android가 막습니다)."));
        final CheckBox autoUpd = new CheckBox(this);
        autoUpd.setText("실행 시 업데이트 자동 확인");
        autoUpd.setChecked(prefs.getBoolean("autoUpdate", true));
        box.addView(autoUpd);
        Button updBtn = new Button(this);
        updBtn.setText("지금 업데이트 확인");
        updBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkForUpdate(true); }
        });
        box.addView(updBtn);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        new AlertDialog.Builder(this)
            .setTitle("설정")
            .setView(scroll)
            .setPositiveButton("적용", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    int mode = resGroup.getCheckedRadioButtonId();
                    if (mode < 0) mode = 0;
                    int playMode = playGroup.getCheckedRadioButtonId();
                    if (playMode < 0) playMode = 0;
                    prefs.edit()
                        .putInt("playMode", playMode)
                        .putInt("resMode", mode)
                        .putBoolean("lowLatency", lowLat.isChecked())
                        .putBoolean("showStats", stats.isChecked())
                        .putBoolean("lsfgOn", lsfg.isChecked())
                        .putInt("lsfgMult", Math.max(2, mult.getCheckedRadioButtonId()))
                        .putBoolean("autoUpdate", autoUpd.isChecked())
                        .putBoolean("betterXcloud", bxc.isChecked())
                        .apply();
                    updateModeButton();
                    if (bxc.isChecked() != oldBxc) setupBetterXcloud();
                    if (playMode != oldPlayMode) {
                        applySettings(false);
                        webView.loadUrl(urlForPlayMode(playMode));
                    } else {
                        applySettings(mode != oldMode || bxc.isChecked() != oldBxc);
                    }
                }
            })
            .setNegativeButton("취소", null)
            .show();
    }
    /**
     * Better xCloud (redphx, MIT) userscript injection.
     * Uses AndroidX WebKit addDocumentStartJavaScript so the script runs at
     * document-start (its required timing) on xbox.com origins. The script
     * itself only activates on /{locale}/play pages (remote play runs under
     * /play/consoles). Falls back to onPageStarted evaluation if the
     * WebView is too old for document-start scripts.
     */
    private void setupBetterXcloud() {
        if (bxScriptHandler != null) {
            try { bxScriptHandler.remove(); } catch (Exception ignored) {}
            bxScriptHandler = null;
        }
        if (!prefs.getBoolean("betterXcloud", true)) return;
        if (bxScript == null) bxScript = loadAssetText("better-xcloud.user.js");
        if (bxScript == null) return;
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                bxScriptHandler = WebViewCompat.addDocumentStartJavaScript(
                        webView, bxScript,
                        Collections.singleton("https://www.xbox.com"));
            }
        } catch (Exception ignored) {}
    }
    private String loadAssetText(String name) {
        try {
            InputStream in = getAssets().open(name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toString("UTF-8");
        } catch (Exception e) { return null; }
    }
    private void injectBetterXcloudFallback(String url) {
        // Only when document-start injection is unavailable.
        if (bxScriptHandler != null || bxScript == null) return;
        if (!prefs.getBoolean("betterXcloud", true)) return;
        if (url == null || !url.contains("xbox.com")) return;
        if (!url.contains("/play") && !url.contains("/remoteplay")) return;
        webView.evaluateJavascript(bxScript, null);
    }
    private String dllStatus() {
        File f = new File(getFilesDir(), "Lossless.dll");
        if (f.exists()) return "가져온 파일: " + prefs.getString("dllName", "Lossless.dll")
                + " (" + (f.length() / 1024) + " KB) — 앱 내부 저장소에만 보관";
        return "가져온 Lossless.dll 없음";
    }
    private void importDll(Uri uri) {
        try {
            String name = "Lossless.dll";
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                if (c.moveToFirst()) {
                    int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (idx >= 0 && c.getString(idx) != null) name = c.getString(idx);
                }
                c.close();
            }
            InputStream in = getContentResolver().openInputStream(uri);
            FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "Lossless.dll"));
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close(); out.close();
            prefs.edit().putString("dllName", name).apply();
            Toast.makeText(this, "가져오기 완료: " + name, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "가져오기 실패", Toast.LENGTH_SHORT).show();
        }
    }
    private void applySettings(boolean reload) {
        boolean low = prefs.getBoolean("lowLatency", true);
        if (low) requestHighestRefreshRate(getWindow());
        webView.setLayerType(low ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE, null);
        webView.getSettings().setUserAgentString(uaForMode(prefs.getInt("resMode", 0)));
        statsView.setVisibility(prefs.getBoolean("showStats", false) ? View.VISIBLE : View.GONE);
        if (reload) webView.reload();
        Toast.makeText(this, "설정 적용됨", Toast.LENGTH_SHORT).show();
        hideSystemUi();
    }

    /**
     * Xbox browse page (desktop UA) fixes body overflow:hidden and expects
     * mouse-wheel scrolling, so touch drag does nothing. Restore touch
     * scrolling on browse screens; skip while a stream video fills screen.
     */
    private void injectScrollFix() {
        if (webView == null) return;
        String js = "(function(){try{"
            + "var v=document.querySelector('video');"
            + "var streaming=document.fullscreenElement||(v&&!v.paused&&v.readyState>2"
            + "&&v.getBoundingClientRect().width>=window.innerWidth*0.8"
            + "&&v.getBoundingClientRect().height>=window.innerHeight*0.8);"
            + "var old=document.getElementById('han-scroll-fix');"
            + "if(streaming){if(old)old.remove();return 'stream';}"
            + "if(old)return 'ok';"
            + "var st=document.createElement('style');st.id='han-scroll-fix';"
            + "st.textContent='html,body{overflow-y:auto!important;overflow-x:hidden!important;"
            + "height:auto!important;max-height:none!important;position:static!important;"
            + "touch-action:pan-x pan-y pinch-zoom!important;-webkit-overflow-scrolling:touch!important;}'"
            + "+'body>*{max-height:none!important;}'"
            + "+'main,[role=main],#root,#app{overflow-y:auto!important;max-height:none!important;"
            + "touch-action:pan-x pan-y pinch-zoom!important;-webkit-overflow-scrolling:touch!important;}';"
            + "(document.head||document.documentElement).appendChild(st);"
            + "return 'injected';}catch(e){return 'err';}})()";
        webView.evaluateJavascript(js, null);
    }
    private void startScrollFixPolling() {
        // SPA navigation does not fire onPageFinished, so re-check periodically.
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                injectScrollFix();
                handler.postDelayed(this, 3000);
            }
        }, 3000);
    }
    private void startStatsPolling() {
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (webView != null && prefs.getBoolean("showStats", false)) {
                    webView.evaluateJavascript(
                        "(function(){var v=document.querySelector('video');"
                        + "if(!v)return 'no video';"
                        + "return v.videoWidth+'x'+v.videoHeight;})()",
                        new ValueCallback<String>() {
                            @Override public void onReceiveValue(String val) {
                                if (statsView != null && val != null)
                                    statsView.setText("스트림 " + val.replace("\"", ""));
                            }
                        });
                }
                handler.postDelayed(this, 2000);
            }
        }, 2000);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override
    protected void onPause() {
        // Keep playing/streaming: do not pause WebView timers on transient pause.
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    // ---- Auto-update via GitHub Releases ----
    private String currentVersionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "0" : pi.versionName;
        } catch (Exception e) { return "0"; }
    }
    private static int compareVersions(String a, String b) {
        String[] pa = a.replaceAll("[^0-9.]", "").split("\\.");
        String[] pb = b.replaceAll("[^0-9.]", "").split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length && pa[i].length() > 0 ? Integer.parseInt(pa[i]) : 0;
            int vb = i < pb.length && pb[i].length() > 0 ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) return va - vb;
        }
        return 0;
    }
    private void checkForUpdate(final boolean manual) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(UPDATE_API).openConnection();
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    c.setRequestProperty("User-Agent", "XboxCloudRP6");
                    c.setConnectTimeout(10000); c.setReadTimeout(10000);
                    if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder(); String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    br.close();
                    JSONObject rel = new JSONObject(sb.toString());
                    final String tag = rel.optString("tag_name", "");
                    final String notes = rel.optString("body", "");
                    String apkUrl = null;
                    JSONArray assets = rel.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            if (a.optString("name", "").endsWith(".apk")) {
                                apkUrl = a.optString("browser_download_url", null);
                                break;
                            }
                        }
                    }
                    final String url = apkUrl;
                    final String latest = tag.startsWith("v") ? tag.substring(1) : tag;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (url != null && compareVersions(latest, currentVersionName()) > 0) {
                                showUpdateDialog(latest, notes, url);
                            } else if (manual) {
                                Toast.makeText(MainActivity.this,
                                    "최신 버전입니다 (" + currentVersionName() + ")",
                                    Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                } catch (final Exception e) {
                    if (manual) runOnUiThread(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(MainActivity.this,
                                "업데이트 확인 실패: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }
    private void showUpdateDialog(final String latest, String notes, final String apkUrl) {
        String msg = "새 버전 " + latest + " (현재 " + currentVersionName() + ")\n\n"
            + (notes == null || notes.length() == 0 ? "" : notes);
        new AlertDialog.Builder(this)
            .setTitle("업데이트 있음")
            .setMessage(msg)
            .setPositiveButton("다운로드 후 설치", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { downloadAndInstall(apkUrl); }
            })
            .setNegativeButton("나중에", null)
            .show();
    }
    private void downloadAndInstall(final String apkUrl) {
        final ProgressDialog pd = new ProgressDialog(this);
        pd.setMessage("업데이트 다운로드 중...");
        pd.setCancelable(false);
        pd.show();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    File dir = new File(getCacheDir(), "updates");
                    if (!dir.exists()) dir.mkdirs();
                    final File apk = new File(dir, "xbox-cloud-rp6.apk");
                    HttpURLConnection c = (HttpURLConnection) new URL(apkUrl).openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "XboxCloudRP6");
                    c.setConnectTimeout(15000); c.setReadTimeout(30000);
                    InputStream in = c.getInputStream();
                    FileOutputStream out = new FileOutputStream(apk);
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    in.close(); out.close();
                    runOnUiThread(new Runnable() {
                        @Override public void run() { pd.dismiss(); installApk(apk); }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            pd.dismiss();
                            Toast.makeText(MainActivity.this,
                                "다운로드 실패: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }
    private void installApk(File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                .setTitle("설치 권한 필요")
                .setMessage("업데이트를 설치하려면 이 앱의 '알 수 없는 앱 설치' 허용이 필요합니다. 설정에서 허용한 뒤 다시 업데이트 확인을 눌러주세요.")
                .setPositiveButton("설정 열기", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        } catch (Exception ignored) {}
                    }
                })
                .setNegativeButton("취소", null)
                .show();
            return;
        }
        Uri uri = Uri.parse("content://com.han.xboxcloud.fileprovider/updates/" + apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(i); } catch (Exception e) {
            Toast.makeText(this, "설치 화면을 열 수 없습니다: " + e.getMessage(),
                Toast.LENGTH_LONG).show();
        }
    }
}
