package com.pro2060.teleprompter;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.annotation.Nullable;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int CAMERA_PERMISSION_REQUEST = 41;
    private static final int FILE_PICKER_REQUEST = 42;
    private static final String APP_URL = "https://pro2060.github.io/teleprompter-pro/";
    private WebView webView;
    private PermissionRequest pendingWebPermission;
    private ValueCallback<Uri[]> fileCallback;
    private final VideoBridge videoBridge = new VideoBridge();

    @Override public void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        webView = new WebView(this);
        setContentView(webView);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        webView.addJavascriptInterface(videoBridge, "AndroidVideo");
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("https".equals(uri.getScheme()) && "pro2060.github.io".equals(uri.getHost())) return false;
                return true;
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> handleWebPermission(request));
            }

            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                pick.setType("text/plain");
                startActivityForResult(pick, FILE_PICKER_REQUEST);
                return true;
            }
        });
        webView.loadUrl(APP_URL);
    }

    private void handleWebPermission(PermissionRequest request) {
        Uri origin = request.getOrigin();
        if (!"https".equals(origin.getScheme()) || !"pro2060.github.io".equals(origin.getHost())) {
            request.deny();
            return;
        }
        boolean needsCamera = false, needsMic = false;
        for (String resource : request.getResources()) {
            needsCamera |= PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource);
            needsMic |= PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource);
        }
        List<String> missing = new ArrayList<>();
        if (needsCamera && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.CAMERA);
        if (needsMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) missing.add(Manifest.permission.RECORD_AUDIO);
        if (missing.isEmpty()) {
            request.grant(request.getResources());
        } else {
            if (pendingWebPermission != null) pendingWebPermission.deny();
            pendingWebPermission = request;
            requestPermissions(missing.toArray(new String[0]), CAMERA_PERMISSION_REQUEST);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != CAMERA_PERMISSION_REQUEST || pendingWebPermission == null) return;
        boolean allowed = true;
        for (int result : results) allowed &= result == PackageManager.PERMISSION_GRANTED;
        if (allowed) pendingWebPermission.grant(pendingWebPermission.getResources());
        else pendingWebPermission.deny();
        pendingWebPermission = null;
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_PICKER_REQUEST && fileCallback != null) {
            Uri[] result = resultCode == RESULT_OK && data != null && data.getData() != null ? new Uri[]{data.getData()} : null;
            fileCallback.onReceiveValue(result);
            fileCallback = null;
        }
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    private final class VideoBridge {
        private Uri savedUri;
        private OutputStream output;

        @JavascriptInterface public synchronized boolean beginSave(String requestedName, String mime) {
            try {
                if (output != null) output.close();
                String name = requestedName == null ? "teleprompter-video.webm" : requestedName.replaceAll("[^A-Za-z0-9._-]", "_");
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime == null ? "video/webm" : mime);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TeleprompterPro");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                savedUri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (savedUri == null) return false;
                output = getContentResolver().openOutputStream(savedUri, "w");
                return output != null;
            } catch (Exception e) { output = null; return false; }
        }

        @JavascriptInterface public synchronized boolean appendChunk(String base64) {
            try {
                if (output == null || base64 == null) return false;
                output.write(Base64.decode(base64, Base64.DEFAULT));
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface public synchronized boolean finishSave() {
            try {
                if (output == null || savedUri == null) return false;
                output.flush();
                output.close();
                output = null;
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(savedUri, values, null, null);
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "تم حفظ الفيديو في Downloads/TeleprompterPro", Toast.LENGTH_LONG).show());
                return true;
            } catch (Exception e) { output = null; return false; }
        }

        @JavascriptInterface public synchronized void abortSave() {
            try { if (output != null) output.close(); } catch (Exception ignored) { }
            output = null;
            if (savedUri != null) getContentResolver().delete(savedUri, null, null);
            savedUri = null;
        }

        @JavascriptInterface public synchronized void shareLast() {
            if (savedUri == null) {
                runOnUiThread(() -> Toast.makeText(MainActivity.this, "احفظ الفيديو أولاً لمشاركته", Toast.LENGTH_SHORT).show());
                return;
            }
            Uri uri = savedUri;
            runOnUiThread(() -> {
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType(getContentResolver().getType(uri));
                share.putExtra(Intent.EXTRA_STREAM, uri);
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(share, "مشاركة الفيديو"));
            });
        }
    }
}

