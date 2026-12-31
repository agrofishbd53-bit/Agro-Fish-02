package com.agrofishbd.agrofish02;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.JavascriptInterface;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.content.ClipData;
import android.util.Base64;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private static final int FILE_CHOOSER_REQUEST_CODE = 1001;
    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;

    private void sharePngFile(File imageFile) throws Exception {
        Uri imageUri = FileProvider.getUriForFile(
                MainActivity.this,
                getPackageName() + ".fileprovider",
                imageFile
        );
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("image/png");
        sendIntent.putExtra(Intent.EXTRA_STREAM, imageUri);
        sendIntent.putExtra(Intent.EXTRA_TITLE, "বিক্রয় রসিদ");
        sendIntent.setClipData(ClipData.newUri(getContentResolver(), "বিক্রয় রসিদ", imageUri));
        sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(sendIntent, "রসিদ শেয়ার করুন"));
    }

    private File receiptFile(String fileName) throws Exception {
        File shareDir = new File(getCacheDir(), "receipt-share");
        if (!shareDir.exists() && !shareDir.mkdirs()) {
            throw new IllegalStateException("রসিদের অস্থায়ী ফোল্ডার তৈরি হয়নি");
        }
        String safeName = (fileName == null ? "Agro-Fish-Receipt.png" : fileName)
                .replaceAll("[^A-Za-z0-9._-]", "_");
        if (!safeName.toLowerCase().endsWith(".png")) safeName += ".png";
        return new File(shareDir, safeName);
    }

    private class AndroidShareBridge {
        @JavascriptInterface
        public void shareImage(String dataUrl, String fileName) {
            runOnUiThread(() -> {
                try {
                    if (dataUrl == null || !dataUrl.startsWith("data:image/png;base64,")) {
                        throw new IllegalArgumentException("রসিদের ছবির ডেটা সঠিক নয়");
                    }
                    String base64 = dataUrl.substring(dataUrl.indexOf(',') + 1);
                    byte[] imageBytes = Base64.decode(base64, Base64.DEFAULT);
                    File imageFile = receiptFile(fileName);
                    try (FileOutputStream output = new FileOutputStream(imageFile)) {
                        output.write(imageBytes);
                        output.flush();
                    }
                    sharePngFile(imageFile);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this,
                            "রসিদ শেয়ার করা যায়নি: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                }
            });
        }

        @JavascriptInterface
        public void shareReceiptHtml(String html, String fileName) {
            runOnUiThread(() -> {
                if (html == null || html.length() < 100) {
                    Toast.makeText(MainActivity.this, "রসিদের তথ্য পাওয়া যায়নি", Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    final WebView renderer = new WebView(MainActivity.this);
                    renderer.setBackgroundColor(Color.WHITE);
                    renderer.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                    WebSettings renderSettings = renderer.getSettings();
                    renderSettings.setJavaScriptEnabled(true);
                    renderSettings.setDomStorageEnabled(true);
                    renderSettings.setDefaultTextEncodingName("UTF-8");
                    renderSettings.setLoadsImagesAutomatically(true);
                    final int density = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
                    final int renderWidthPx = 800 * density;
                    FrameLayout.LayoutParams renderParams = new FrameLayout.LayoutParams(renderWidthPx, 1200 * density);
                    renderer.setTranslationX(-renderWidthPx - 20);
                    addContentView(renderer, renderParams);
                    renderer.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            view.evaluateJavascript(
                                    "(function(){return Math.max(document.documentElement.scrollHeight,document.body.scrollHeight,document.querySelector('.receipt')?document.querySelector('.receipt').scrollHeight:0,1000);})()",
                                    result -> {
                                        try {
                                            int cssHeight = 1200;
                                            try { cssHeight = Integer.parseInt(result.replaceAll("[^0-9]", "")); } catch (Exception ignored) {}
                                            cssHeight = Math.max(1000, Math.min(cssHeight + 24, 5000));
                                            int renderHeightPx = cssHeight * density;
                                            view.measure(
                                                    View.MeasureSpec.makeMeasureSpec(renderWidthPx, View.MeasureSpec.EXACTLY),
                                                    View.MeasureSpec.makeMeasureSpec(renderHeightPx, View.MeasureSpec.EXACTLY)
                                            );
                                            view.layout(0, 0, renderWidthPx, renderHeightPx);
                                            view.setVerticalScrollBarEnabled(false);
                                            view.setHorizontalScrollBarEnabled(false);
                                            Bitmap bitmap = Bitmap.createBitmap(renderWidthPx, renderHeightPx, Bitmap.Config.ARGB_8888);
                                            Canvas canvas = new Canvas(bitmap);
                                            canvas.drawColor(Color.WHITE);
                                            view.draw(canvas);
                                            File imageFile = receiptFile(fileName);
                                            try (FileOutputStream output = new FileOutputStream(imageFile)) {
                                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
                                                output.flush();
                                            }
                                            bitmap.recycle();
                                            ((ViewGroup) renderer.getParent()).removeView(renderer);
                                            renderer.destroy();
                                            sharePngFile(imageFile);
                                        } catch (Exception renderError) {
                                            try {
                                                if (renderer.getParent() instanceof ViewGroup) {
                                                    ((ViewGroup) renderer.getParent()).removeView(renderer);
                                                }
                                                renderer.destroy();
                                            } catch (Exception ignored) {}
                                            Toast.makeText(MainActivity.this,
                                                    "রসিদের পরিষ্কার ছবি তৈরি করা যায়নি: " + renderError.getMessage(),
                                                    Toast.LENGTH_LONG).show();
                                        }
                                    }
                            );
                        }
                    });
                    renderer.loadDataWithBaseURL(
                            "https://agrofishbd53-bit.github.io/Agro-Fish-02/",
                            html,
                            "text/html",
                            "UTF-8",
                            null
                    );
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "রসিদ প্রস্তুত করা যায়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);
        webView = new WebView(this);
        webView.setBackgroundColor(Color.WHITE);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        webView.clearCache(true);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        webView.addJavascriptInterface(new AndroidShareBridge(), "AndroidShare");

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams fileChooserParams) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, fileChooserParams != null
                        && fileChooserParams.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);

                try {
                    startActivityForResult(
                            Intent.createChooser(intent, "ফাইল নির্বাচন করুন"),
                            FILE_CHOOSER_REQUEST_CODE
                    );
                    return true;
                } catch (Exception e) {
                    filePathCallback = null;
                    callback.onReceiveValue(null);
                    return false;
                }
            }
        });
        webView.loadUrl("https://agrofishbd53-bit.github.io/Agro-Fish-02/");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != FILE_CHOOSER_REQUEST_CODE) return;
        if (filePathCallback == null) return;

        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                ClipData clipData = data.getClipData();
                results = new Uri[clipData.getItemCount()];
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    results[i] = clipData.getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[] { data.getData() };
            }
        }

        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
}
