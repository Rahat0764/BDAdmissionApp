package com.rahat.bdadmission;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Environment;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.net.HttpURLConnection;
import java.net.URL;

public class MainActivity extends Activity {

    private static final String SITE_URL = "https://bd-admission.vercel.app/";
    private static final String LOCAL_FALLBACK_URL = "file:///android_asset/index.html";
    private static final String SITE_HOST = "bd-admission.vercel.app";
    public static final String PREFS_NAME = "bd_admission_widget";
    public static final String LOGO_FILE_NAME = "widget_logo.png";
    public static final String CAMPUS_BG_FILE_NAME = "widget_campus_bg.jpg";
    private static final long LOAD_TIMEOUT_MS = 30000;

    private WebView webView;
    private FrameLayout loadingOverlay;
    private FrameLayout errorOverlay;
    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable loadTimeoutRunnable;
    private static final String OLD_PACKAGE_NAME = "com.rahat.bdadmission";
    private long updateDownloadId = -1;
    private BroadcastReceiver updateDownloadReceiver;

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyFullscreen();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0f172a"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#0f172a"));
        root.addView(webView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        loadingOverlay = buildLoadingOverlay();
        root.addView(loadingOverlay, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        errorOverlay = buildErrorOverlay();
        errorOverlay.setVisibility(View.GONE);
        root.addView(errorOverlay, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setContentView(root);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        }

        webView.addJavascriptInterface(new WidgetBridge(), "Android");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url != null && (url.contains(SITE_HOST) || url.startsWith("file:///android_asset/"))) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                }
                return true;
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                cancelLoadTimeout();
                loadLocalFallback();
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                showLoading();
                startLoadTimeout();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                cancelLoadTimeout();
                showContent();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && request.isForMainFrame()) {
                    cancelLoadTimeout();
                    loadLocalFallback();
                }
            }

            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                super.onReceivedError(view, errorCode, description, failingUrl);
                if (failingUrl != null && failingUrl.contains(SITE_HOST)) {
                    cancelLoadTimeout();
                    loadLocalFallback();
                }
            }
        });

        webView.loadUrl(SITE_URL);
        promptToUninstallOldAppIfInstalled();
        checkForUpdate();
    }

    private void loadLocalFallback() {
        try {
            InputStream in = getAssets().open("index.html");
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            reader.close();
            webView.loadDataWithBaseURL(SITE_URL, sb.toString(), "text/html", "UTF-8", null);
        } catch (Exception e) {
            webView.loadUrl(LOCAL_FALLBACK_URL);
        }
    }

    private void promptToUninstallOldAppIfInstalled() {
        if (OLD_PACKAGE_NAME.equals(getPackageName())) return;
        try {
            getPackageManager().getPackageInfo(OLD_PACKAGE_NAME, 0);
        } catch (Exception e) {
            return;
        }
        if (!shouldShowPromptToday("last_old_uninstall_prompt_day")) return;

        showGlassDialog("Remove the old app", "",
            renderMarkdown("The new BD Admission app is installed. Please uninstall the old BD Admission app so you do not have two copies."),
            "Uninstall", new Runnable() {
                @Override
                public void run() {
                    Intent uninstallIntent = new Intent(Intent.ACTION_DELETE);
                    uninstallIntent.setData(Uri.parse("package:" + OLD_PACKAGE_NAME));
                    startActivity(uninstallIntent);
                }
            }, "Later");
    }

    private void checkForUpdate() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    URL url = new URL("https://bd-admission.vercel.app/api/apk-url");
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setConnectTimeout(8000);
                    conn.setReadTimeout(8000);
                    InputStream in = conn.getInputStream();
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[1024];
                    int n;
                    while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
                    in.close();
                    final JSONObject data = new JSONObject(bos.toString("UTF-8"));
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            handleUpdateResponse(data);
                        }
                    });
                } catch (Exception e) {
                }
            }
        }).start();
    }

    private void handleUpdateResponse(JSONObject data) {
        int latestVersionCode = data.optInt("versionCode", -1);
        String latestVersionName = data.optString("versionName", "");
        String changelog = data.optString("changelog", "");
        String apkUrl = data.optString("url", "");

        if (latestVersionCode <= 0 || apkUrl.isEmpty()) return;
        if (latestVersionCode <= getCurrentVersionCode()) return;
        if (!shouldShowPromptToday("last_update_prompt_day")) return;

        showUpdateDialog(latestVersionName, changelog, apkUrl);
    }

    private int getCurrentVersionCode() {
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            return info.versionCode;
        } catch (Exception e) {
            return 1;
        }
    }

    private boolean shouldShowPromptToday(String key) {
        String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        SharedPreferences prefs = getSharedPreferences("update_prompt", MODE_PRIVATE);
        if (today.equals(prefs.getString(key, ""))) return false;
        prefs.edit().putString(key, today).apply();
        return true;
    }

    private void showUpdateDialog(final String versionName, String changelog, final String apkUrl) {
        String message = changelog.replace("\\n", "\n");
        if (message.trim().isEmpty()) message = "A new version is available with improvements and fixes.";
        String pill = versionName.isEmpty() ? "New version" : "v" + versionName;
        showGlassDialog("Update available", pill, renderMarkdown(message), "Update", new Runnable() {
            @Override
            public void run() {
                downloadUpdate(apkUrl, versionName);
            }
        }, "Later");
    }

    private void showGlassDialog(String title, String pill, CharSequence body,
                                 String positiveText, final Runnable positiveAction, String negativeText) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[]{Color.parseColor("#F21E3A5F"), Color.parseColor("#E60F172A")});
        cardBg.setCornerRadius(dp(24));
        cardBg.setStroke(dp(1), Color.parseColor("#55FFFFFF"));
        card.setBackground(cardBg);
        card.setPadding(dp(22), dp(20), dp(22), dp(18));

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(20);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(titleView);

        if (pill != null && !pill.isEmpty()) {
            TextView pillView = new TextView(this);
            pillView.setText(pill);
            pillView.setTextColor(Color.parseColor("#BFDBFE"));
            pillView.setTextSize(12);
            pillView.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(dp(999));
            pillBg.setColor(Color.parseColor("#2EFFFFFF"));
            pillBg.setStroke(dp(1), Color.parseColor("#40FFFFFF"));
            pillView.setBackground(pillBg);
            pillView.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pillParams.topMargin = dp(8);
            card.addView(pillView, pillParams);
        }

        ScrollView scroll = new ScrollView(this);
        TextView bodyView = new TextView(this);
        bodyView.setText(body);
        bodyView.setTextColor(Color.parseColor("#E2E8F0"));
        bodyView.setTextSize(14);
        bodyView.setLineSpacing(0, 1.25f);
        bodyView.setPadding(0, dp(12), 0, dp(4));
        scroll.addView(bodyView);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scrollParams.topMargin = dp(4);
        card.addView(scroll, scrollParams);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        buttonsParams.topMargin = dp(16);

        Button laterButton = new Button(this);
        laterButton.setText(negativeText);
        laterButton.setTextColor(Color.parseColor("#BFDBFE"));
        laterButton.setBackgroundColor(Color.TRANSPARENT);
        laterButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        Button updateButton = new Button(this);
        updateButton.setText(positiveText);
        updateButton.setTextColor(Color.WHITE);
        updateButton.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable btnBg = new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{Color.parseColor("#3B82F6"), Color.parseColor("#2563EB")});
        btnBg.setCornerRadius(dp(999));
        updateButton.setBackground(btnBg);
        updateButton.setPadding(dp(18), dp(6), dp(18), dp(6));
        updateButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                if (positiveAction != null) positiveAction.run();
            }
        });

        buttons.addView(laterButton);
        buttons.addView(updateButton);
        card.addView(buttons, buttonsParams);

        dialog.setContentView(card);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(
                (int) (getResources().getDisplayMetrics().widthPixels * 0.88),
                WindowManager.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    private CharSequence renderMarkdown(String markdown) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = markdown.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty()) {
                out.append("\n");
                continue;
            }
            boolean heading = line.startsWith("#");
            boolean bullet = line.startsWith("- ") || line.startsWith("* ");
            String text = line.replaceAll("^#+\\s*", "");
            if (bullet) text = "\u2022  " + text.substring(2);
            int start = out.length();
            appendInlineMarkdown(out, text);
            int end = out.length();
            if (heading) {
                out.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(1.15f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(Color.parseColor("#93C5FD")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (i < lines.length - 1) out.append("\n");
        }
        return out;
    }

    private void appendInlineMarkdown(SpannableStringBuilder out, String text) {
        int idx = 0;
        while (idx < text.length()) {
            int boldStart = text.indexOf("**", idx);
            if (boldStart < 0) {
                out.append(text.substring(idx).replace("`", ""));
                break;
            }
            out.append(text.substring(idx, boldStart).replace("`", ""));
            int boldEnd = text.indexOf("**", boldStart + 2);
            if (boldEnd < 0) {
                out.append(text.substring(boldStart + 2).replace("`", ""));
                break;
            }
            int start = out.length();
            out.append(text.substring(boldStart + 2, boldEnd).replace("`", ""));
            out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new ForegroundColorSpan(Color.WHITE), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            idx = boldEnd + 2;
        }
    }

    private void downloadUpdate(String apkUrl, String versionName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, "Allow install permission, then tap Update again", Toast.LENGTH_LONG).show();
            Intent settingsIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
            settingsIntent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(settingsIntent);
            return;
        }

        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl));
        request.setTitle("BD Admission update");
        request.setDescription("Downloading update");
        request.setMimeType("application/vnd.android.package-archive");
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        String safeVersion = versionName == null || versionName.isEmpty() ? "update" : versionName.replaceAll("[^A-Za-z0-9._-]", "-");
        request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "BD-Admission-" + safeVersion + ".apk");

        DownloadManager downloadManager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (downloadManager == null) {
            Toast.makeText(this, "Download service unavailable", Toast.LENGTH_LONG).show();
            return;
        }
        updateDownloadId = downloadManager.enqueue(request);
        registerUpdateDownloadReceiver();
        Toast.makeText(this, "Update download started", Toast.LENGTH_LONG).show();
    }

    private void registerUpdateDownloadReceiver() {
        if (updateDownloadReceiver != null) return;
        updateDownloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                long completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (completedId != updateDownloadId) return;
                unregisterUpdateDownloadReceiver();
                installDownloadedUpdate();
            }
        };
        registerReceiver(updateDownloadReceiver, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
    }

    private void unregisterUpdateDownloadReceiver() {
        if (updateDownloadReceiver == null) return;
        try {
            unregisterReceiver(updateDownloadReceiver);
        } catch (Exception e) {
        }
        updateDownloadReceiver = null;
    }

    private void installDownloadedUpdate() {
        DownloadManager downloadManager = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
        if (downloadManager == null) return;

        DownloadManager.Query query = new DownloadManager.Query();
        query.setFilterById(updateDownloadId);
        Cursor cursor = downloadManager.query(query);
        boolean successful = false;
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                int statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
                successful = statusIndex >= 0 && cursor.getInt(statusIndex) == DownloadManager.STATUS_SUCCESSFUL;
            }
            cursor.close();
        }
        if (!successful) {
            Toast.makeText(this, "Update download failed", Toast.LENGTH_LONG).show();
            return;
        }

        Uri apkUri = downloadManager.getUriForDownloadedFile(updateDownloadId);
        if (apkUri == null) {
            Toast.makeText(this, "Downloaded update not found", Toast.LENGTH_LONG).show();
            return;
        }

        Intent installIntent = new Intent(Intent.ACTION_VIEW);
        installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        installIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(installIntent);
    }

    @Override
    protected void onDestroy() {
        unregisterUpdateDownloadReceiver();
        super.onDestroy();
    }

    private void startLoadTimeout() {
        cancelLoadTimeout();
        loadTimeoutRunnable = new Runnable() {
            @Override
            public void run() {
                loadLocalFallback();
            }
        };
        timeoutHandler.postDelayed(loadTimeoutRunnable, LOAD_TIMEOUT_MS);
    }

    private void cancelLoadTimeout() {
        if (loadTimeoutRunnable != null) {
            timeoutHandler.removeCallbacks(loadTimeoutRunnable);
            loadTimeoutRunnable = null;
        }
    }

    private void showLoading() {
        loadingOverlay.setVisibility(View.VISIBLE);
        errorOverlay.setVisibility(View.GONE);
    }

    private void showContent() {
        loadingOverlay.setVisibility(View.GONE);
        errorOverlay.setVisibility(View.GONE);
    }

    private void showError() {
        loadingOverlay.setVisibility(View.GONE);
        errorOverlay.setVisibility(View.VISIBLE);
    }

    private FrameLayout buildLoadingOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.parseColor("#0f172a"));
        ProgressBar spinner = new ProgressBar(this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.CENTER;
        overlay.addView(spinner, params);
        return overlay;
    }

    private FrameLayout buildErrorOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.parseColor("#0f172a"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(24);
        box.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("লোড করা যায়নি");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);

        TextView subtitle = new TextView(this);
        subtitle.setText("ইন্টারনেট কানেকশন চেক করো, তারপর আবার চেষ্টা করো।");
        subtitle.setTextColor(Color.parseColor("#93c5fd"));
        subtitle.setTextSize(13);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(8), 0, dp(20));

        Button retryButton = new Button(this);
        retryButton.setText("আবার চেষ্টা করো");
        retryButton.setTextColor(Color.WHITE);
        retryButton.setBackgroundColor(Color.parseColor("#3b82f6"));
        retryButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLoading();
                startLoadTimeout();
                webView.loadUrl(SITE_URL);
            }
        });

        box.addView(title);
        box.addView(subtitle);
        box.addView(retryButton);

        FrameLayout.LayoutParams boxParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        boxParams.gravity = Gravity.CENTER;
        overlay.addView(box, boxParams);
        return overlay;
    }

    private int dp(int value) {
        float density = getResources().getDisplayMetrics().density;
        return Math.round(value * density);
    }

    private void applyFullscreen() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams params = getWindow().getAttributes();
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(params);
        }
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyFullscreen();
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private class WidgetBridge {

        @JavascriptInterface
        public void saveSelection(String payloadJson) {
            try {
                JSONObject data = new JSONObject(payloadJson);

                SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
                SharedPreferences.Editor editor = prefs.edit();
                editor.putString("uni_key", data.optString("uniKey", ""));
                editor.putString("unit_id", data.optString("unitId", ""));
                editor.putString("uni_name", data.optString("uniName", ""));
                editor.putString("unit_name", data.optString("unitName", ""));
                editor.putString("unit_sub", data.optString("unitSub", ""));
                editor.putString("exam_date_iso", data.optString("examDateIso", ""));
                editor.putString("apply_from_iso", data.optString("applyFromIso", ""));
                editor.putString("apply_to_iso", data.optString("applyToIso", ""));
                editor.putString("exam_note", data.optString("examNote", ""));

                JSONObject theme = data.optJSONObject("theme");
                if (theme != null) {
                    editor.putString("theme_from", theme.optString("headerFrom", "#1e3a5f"));
                    editor.putString("theme_to", theme.optString("headerTo", "#0f172a"));
                    editor.putString("theme_accent", theme.optString("accent", "#3b82f6"));
                }
                editor.apply();

                String logoUrl = resolveAssetUrl(data.optString("uniLogo", ""));
                String cachedLogoUrl = prefs.getString("logo_url_cached", "");
                File logoFile = new File(getFilesDir(), LOGO_FILE_NAME);
                if (!logoUrl.isEmpty()) {
                    editor.putString("logo_url", logoUrl);
                    editor.apply();
                    if (!logoUrl.equals(cachedLogoUrl) || !logoFile.exists()) {
                        editor.putString("logo_url_cached", logoUrl);
                        editor.apply();
                        downloadFileAndRefresh(logoUrl, LOGO_FILE_NAME, "logo_url_cached");
                    }
                }

                String campusBgUrl = resolveAssetUrl(data.optString("campusBg", ""));
                String cachedCampusUrl = prefs.getString("campus_url_cached", "");
                File campusFile = new File(getFilesDir(), CAMPUS_BG_FILE_NAME);
                if (!campusBgUrl.isEmpty()) {
                    editor.putString("campus_url", campusBgUrl);
                    editor.apply();
                    if (!campusBgUrl.equals(cachedCampusUrl) || !campusFile.exists()) {
                        editor.putString("campus_url_cached", campusBgUrl);
                        editor.apply();
                        downloadFileAndRefresh(campusBgUrl, CAMPUS_BG_FILE_NAME, "campus_url_cached");
                    }
                } else {
                    if (campusFile.exists()) campusFile.delete();
                    editor.putString("campus_url_cached", "");
                    editor.putString("campus_url", "");
                    editor.apply();
                }

                refreshWidget();
            } catch (Exception e) {
            }
        }

        private String resolveAssetUrl(String raw) {
            if (raw == null) return "";
            String url = raw.trim();
            if (url.isEmpty()) return "";
            if (url.startsWith("http://") || url.startsWith("https://")) return url;
            if (url.startsWith("file:///android_asset/")) {
                return SITE_URL + url.substring("file:///android_asset/".length());
            }
            if (url.startsWith("/")) return "https://" + SITE_HOST + url;
            return SITE_URL + url;
        }

        private void downloadFileAndRefresh(final String fileUrl, final String fileName, final String cacheKeyPref) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    boolean success = false;
                    try {
                        URL url = new URL(fileUrl);
                        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                        conn.setConnectTimeout(8000);
                        conn.setReadTimeout(8000);
                        conn.setRequestProperty("User-Agent", "BDAdmission Android");
                        InputStream in = conn.getInputStream();
                        Bitmap bitmap = BitmapFactory.decodeStream(in);
                        in.close();
                        if (bitmap != null) {
                            File outFile = new File(getFilesDir(), fileName);
                            FileOutputStream out = new FileOutputStream(outFile);
                            Bitmap.CompressFormat format = fileName.endsWith(".png")
                                ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
                            bitmap.compress(format, 90, out);
                            out.close();
                            success = true;
                        }
                    } catch (Exception e) {
                    }
                    if (!success) {
                        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
                        prefs.edit().putString(cacheKeyPref, "").apply();
                    }
                    refreshWidget();
                }
            }).start();
        }

        private void refreshWidget() {
            Intent updateIntent = new Intent(MainActivity.this, CountdownWidgetProvider.class);
            updateIntent.setAction("com.rahat.bdadmission.ACTION_REFRESH");
            sendBroadcast(updateIntent);
        }
    }
}
