package kr.hanwoo.insight.sgs7640;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;

public class MainActivity extends Activity {
    static final String HOME = "https://sgs7640.github.io/hanwoo-ai-insight/";
    private static final int REQ_FILE_CHOOSER = 1001;

    WebView web;
    LinearLayout root;
    TextView error;

    private ValueCallback<Uri[]> fileCallback;
    private boolean backPending = false;

    boolean internal(Uri u) {
        return "https".equals(u.getScheme()) && "sgs7640.github.io".equals(u.getHost()) && u.getPort() == -1
                && u.getPath() != null && u.getPath().startsWith("/hanwoo-ai-insight/");
    }

    boolean route(Uri u) {
        if (internal(u)) return false;
        if ("https".equals(u.getScheme()) || "http".equals(u.getScheme())) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, u));
            } catch (Exception e) {
                Toast.makeText(this, "브라우저를 열 수 없습니다", Toast.LENGTH_SHORT).show();
            }
        }
        return true;
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(8, 127, 101));
        getWindow().setStatusBarColor(Color.rgb(8, 127, 101));
        getWindow().getDecorView().setSystemUiVisibility(0);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        error = new TextView(this);
        error.setText("연결 실패 · 여기를 눌러 다시 시도");
        error.setPadding(24, 24, 24, 24);
        error.setVisibility(View.GONE);
        root.addView(error);
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        error.setOnClickListener(v -> {
            error.setVisibility(View.GONE);
            web.loadUrl(HOME);
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setSupportMultipleWindows(false);
        // 두 손가락 확대(핀치 줌) 허용, +/- 버튼은 숨김
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                // 이전 요청이 남아 있으면 정리
                if (fileCallback != null) {
                    fileCallback.onReceiveValue(null);
                    fileCallback = null;
                }
                fileCallback = callback;

                Intent intent = null;
                try {
                    intent = params.createIntent();
                } catch (Exception e) {
                    intent = null;
                }
                if (intent == null) {
                    intent = new Intent(Intent.ACTION_GET_CONTENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                }
                // 엑셀·CSV·사진 등 여러 형식을 한 번에 고를 수 있게 MIME 필터 보강
                String[] mimes = toMimeTypes(params.getAcceptTypes());
                if (mimes != null && mimes.length > 1) {
                    LinkedHashSet<String> merged = new LinkedHashSet<>();
                    String[] existing = intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
                    if (existing != null) {
                        for (String e : existing) {
                            if (e != null && !e.trim().isEmpty()) merged.add(e.trim());
                        }
                    }
                    for (String m : mimes) merged.add(m);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_MIME_TYPES, merged.toArray(new String[0]));
                }
                if (params.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    startActivityForResult(intent, REQ_FILE_CHOOSER);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    callback.onReceiveValue(null);
                    Toast.makeText(MainActivity.this, "파일을 선택할 앱을 찾을 수 없습니다", Toast.LENGTH_SHORT).show();
                }
                return true;
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return r.isForMainFrame() && route(r.getUrl());
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) error.setVisibility(View.VISIBLE);
            }
        });

        if (b == null || web.restoreState(b) == null) web.loadUrl(HOME);

        // Android 13+ 예측 뒤로가기도 같은 동작을 하도록 콜백 등록
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
    }

    private static String[] toMimeTypes(String[] acceptTypes) {
        if (acceptTypes == null || acceptTypes.length == 0) return null;
        ArrayList<String> out = new ArrayList<>();
        for (String raw : acceptTypes) {
            if (raw == null) continue;
            for (String part : raw.split(",")) {
                String a = part.trim().toLowerCase(Locale.ROOT);
                if (a.isEmpty()) continue;
                if (a.contains("/")) {
                    if (!out.contains(a)) out.add(a);
                } else {
                    String ext = a.startsWith(".") ? a.substring(1) : a;
                    String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                    if (mime == null) return null;
                    if (!out.contains(mime)) out.add(mime);
                }
            }
        }
        return out.isEmpty() ? null : out.toArray(new String[0]);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE_CHOOSER) {
            if (fileCallback == null) {
                super.onActivityResult(requestCode, resultCode, data);
                return;
            }
            Uri[] results = null;
            if (resultCode == Activity.RESULT_OK && data != null) {
                ClipData clip = data.getClipData();
                if (clip != null && clip.getItemCount() > 0) {
                    results = new Uri[clip.getItemCount()];
                    for (int i = 0; i < clip.getItemCount(); i++) {
                        results[i] = clip.getItemAt(i).getUri();
                    }
                } else if (data.getData() != null) {
                    results = new Uri[] { data.getData() };
                }
            }
            fileCallback.onReceiveValue(results);
            fileCallback = null;
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        web.saveState(b);
        super.onSaveInstanceState(b);
    }

    @Override
    public void onBackPressed() {
        handleBack();
    }

    void handleBack() {
        if (backPending || isFinishing()) return;
        backPending = true;
        web.evaluateJavascript(
                "(function(){if(typeof window.hanwooBack==='function')return window.hanwooBack();var d=document.querySelector('dialog[open]');if(d){d.close();return true;}return false;})()",
                result -> {
                    if (isFinishing()) {
                        backPending = false;
                        return;
                    }
                    if ("true".equals(result)) {
                        backPending = false;
                        return;
                    }
                    if (web.canGoBack()) {
                        web.goBack();
                        backPending = false;
                        return;
                    }
                    backPending = false;
                    finish();
                });
    }

    @Override
    protected void onDestroy() {
        if (fileCallback != null) {
            fileCallback.onReceiveValue(null);
            fileCallback = null;
        }
        super.onDestroy();
    }
}
