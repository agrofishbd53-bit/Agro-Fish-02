package com.agrofishbd.agrofish02;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.webkit.ValueCallback;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.JavascriptInterface;
import android.graphics.Color;
import android.graphics.pdf.PdfDocument;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.FrameLayout;
import android.content.ClipData;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private static final int FILE_CHOOSER_REQUEST_CODE = 1001;
    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private boolean receiptPreviewActive = false;
    private float receiptZoom = 1f;
    private float receiptPanX = 0f;
    private float receiptPanY = 0f;
    private float lastPanX = 0f;
    private float lastPanY = 0f;
    private boolean receiptPanning = false;
    private ScaleGestureDetector receiptScaleDetector;

    private File receiptFile(String fileName, String extension) throws IOException {
        File shareDir = new File(getCacheDir(), "receipt-share");
        if (!shareDir.exists() && !shareDir.mkdirs()) {
            throw new IOException("রসিদের অস্থায়ী ফোল্ডার তৈরি হয়নি");
        }
        String safeName = (fileName == null ? "Agro-Fish-Receipt" : fileName)
                .replaceAll("[^A-Za-z0-9._-]", "_");
        if (safeName.toLowerCase().endsWith(".png") || safeName.toLowerCase().endsWith(".pdf")) {
            safeName = safeName.substring(0, safeName.lastIndexOf('.'));
        }
        return new File(shareDir, safeName + extension);
    }

    private void shareFile(File file, String mimeType, String title) throws Exception {
        Uri fileUri = FileProvider.getUriForFile(
                MainActivity.this,
                getPackageName() + ".fileprovider",
                file
        );
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType(mimeType);
        sendIntent.putExtra(Intent.EXTRA_STREAM, fileUri);
        sendIntent.putExtra(Intent.EXTRA_TITLE, title);
        sendIntent.setClipData(ClipData.newUri(getContentResolver(), title, fileUri));
        sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(sendIntent, title + " শেয়ার করুন"));
    }

    private void showShareError(String message) {
        Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
    }

    private void setReceiptTransform() {
        if (webView == null) return;
        String script = "if(window.__agroFishReceiptTransform){window.__agroFishReceiptTransform("
                + receiptZoom + "," + receiptPanX + "," + receiptPanY + ");}";
        webView.evaluateJavascript(script, null);
    }

    private void configureReceiptGestures() {
        receiptScaleDetector = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector detector) {
                        if (!receiptPreviewActive) return false;
                        receiptZoom = Math.max(1f, Math.min(4f, receiptZoom * detector.getScaleFactor()));
                        setReceiptTransform();
                        return true;
                    }
                });

        webView.setOnTouchListener((view, event) -> {
            if (!receiptPreviewActive) return false;
            receiptScaleDetector.onTouchEvent(event);

            if (event.getActionMasked() == MotionEvent.ACTION_POINTER_UP) {
                int remaining = event.getActionIndex() == 0 ? 1 : 0;
                if (remaining < event.getPointerCount()) {
                    lastPanX = event.getX(remaining);
                    lastPanY = event.getY(remaining);
                }
                receiptPanning = false;
                return true;
            }

            if (event.getPointerCount() >= 2) {
                receiptPanning = false;
                return true;
            }

            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastPanX = event.getX();
                    lastPanY = event.getY();
                    receiptPanning = false;
                    return false;

                case MotionEvent.ACTION_MOVE:
                    if (receiptZoom > 1.02f && event.getPointerCount() == 1) {
                        float dx = event.getX() - lastPanX;
                        float dy = event.getY() - lastPanY;
                        if (receiptPanning || Math.abs(dx) + Math.abs(dy) > 7f) {
                            receiptPanning = true;
                            float density = getResources().getDisplayMetrics().density;
                            receiptPanX += dx / density;
                            receiptPanY += dy / density;
                            lastPanX = event.getX();
                            lastPanY = event.getY();
                            setReceiptTransform();
                            return true;
                        }
                    }
                    return false;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    boolean consumed = receiptPanning;
                    receiptPanning = false;
                    return consumed;

                default:
                    return false;
            }
        });
    }

    private class AndroidShareBridge {
        @JavascriptInterface
        public void setReceiptPreviewActive(boolean active) {
            runOnUiThread(() -> {
                receiptPreviewActive = active;
                receiptZoom = 1f;
                receiptPanX = 0f;
                receiptPanY = 0f;
                receiptPanning = false;
            });
        }

        @JavascriptInterface
        public void shareImage(String dataUrl, String fileName) {
            runOnUiThread(() -> {
                try {
                    if (dataUrl == null || !dataUrl.startsWith("data:image/png;base64,")) {
                        throw new IllegalArgumentException("রসিদের ছবির ডেটা সঠিক নয়");
                    }
                    byte[] imageBytes = android.util.Base64.decode(
                            dataUrl.substring(dataUrl.indexOf(',') + 1),
                            android.util.Base64.DEFAULT
                    );
                    File imageFile = receiptFile(fileName, ".png");
                    try (java.io.FileOutputStream output = new java.io.FileOutputStream(imageFile)) {
                        output.write(imageBytes);
                        output.flush();
                    }
                    shareFile(imageFile, "image/png", "বিক্রয় রসিদ");
                } catch (Exception e) {
                    showShareError("রসিদ শেয়ার করা যায়নি: " + e.getMessage());
                }
            });
        }

        @JavascriptInterface
        public void shareReceiptHtml(String html, String fileName) {
            runOnUiThread(() -> {
                if (html == null || html.length() < 100) {
                    showShareError("রসিদের তথ্য পাওয়া যায়নি");
                    return;
                }
                try {
                    final WebView renderer = new WebView(MainActivity.this);
                    renderer.setBackgroundColor(Color.WHITE);
                    WebSettings renderSettings = renderer.getSettings();
                    renderSettings.setJavaScriptEnabled(true);
                    renderSettings.setDomStorageEnabled(true);
                    renderSettings.setDefaultTextEncodingName("UTF-8");
                    renderSettings.setLoadsImagesAutomatically(true);
                    renderSettings.setUseWideViewPort(true);
                    renderSettings.setLoadWithOverviewMode(false);

                    int density = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
                    int renderWidthPx = 800 * density;
                    FrameLayout.LayoutParams renderParams =
                            new FrameLayout.LayoutParams(renderWidthPx, 1200 * density);
                    renderer.setTranslationX(-renderWidthPx - 30);
                    addContentView(renderer, renderParams);

                    renderer.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            view.evaluateJavascript(
                                    "(function(){return Math.max(document.documentElement.scrollHeight,document.body.scrollHeight,1000);})()",
                                    result -> new Handler(Looper.getMainLooper()).postDelayed(() -> {
                                        try {
                                            int cssHeight = 1200;
                                            try {
                                                cssHeight = Integer.parseInt(result.replaceAll("[^0-9]", ""));
                                            } catch (Exception ignored) { }
                                            cssHeight = Math.max(1000, Math.min(cssHeight + 40, 5500));
                                            createAndShareReceiptPdf(renderer, fileName, cssHeight);
                                        } catch (Exception e) {
                                            removeRenderer(renderer);
                                            showShareError("PDF রসিদ তৈরি করা যায়নি: " + e.getMessage());
                                        }
                                    }, 650)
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
                    showShareError("রসিদ প্রস্তুত করা যায়নি: " + e.getMessage());
                }
            });
        }
    }

    private void createAndShareReceiptPdf(WebView renderer, String fileName, int cssHeight) throws IOException {
        int density = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
        int widthPx = 800 * density;
        int heightPx = cssHeight * density;
        renderer.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        renderer.setVerticalScrollBarEnabled(false);
        renderer.setHorizontalScrollBarEnabled(false);
        renderer.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
        );
        renderer.layout(0, 0, widthPx, heightPx);

        int pageWidth = 600;
        int pageHeight = Math.max(750, (int) Math.ceil(cssHeight * 0.75d));
        PdfDocument pdf = new PdfDocument();
        PdfDocument.Page page = pdf.startPage(
                new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        );
        android.graphics.Canvas canvas = page.getCanvas();
        canvas.drawColor(Color.WHITE);
        float pointsPerPixel = 0.75f / density;
        canvas.scale(pointsPerPixel, pointsPerPixel);
        renderer.draw(canvas);
        pdf.finishPage(page);

        File pdfFile = receiptFile(fileName, ".pdf");
        try (FileOutputStream output = new FileOutputStream(pdfFile)) {
            pdf.writeTo(output);
            output.flush();
        } finally {
            pdf.close();
            removeRenderer(renderer);
        }

        if (!pdfFile.exists() || pdfFile.length() < 500) {
            throw new IOException("PDF ফাইলটি সম্পূর্ণ তৈরি হয়নি");
        }
        try {
            shareFile(pdfFile, "application/pdf", "বিক্রয় রসিদ PDF");
        } catch (Exception e) {
            throw new IOException("PDF শেয়ার করা যায়নি: " + e.getMessage(), e);
        }
    }

    private void removeRenderer(WebView renderer) {
        try {
            if (renderer.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) renderer.getParent()).removeView(renderer);
            }
            renderer.stopLoading();
            renderer.destroy();
        } catch (Exception ignored) { }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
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
        configureReceiptGestures();

        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(
                    WebView view,
                    ValueCallback<Uri[]> callback,
                    FileChooserParams fileChooserParams) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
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
        if (requestCode != FILE_CHOOSER_REQUEST_CODE || filePathCallback == null) return;

        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                ClipData clipData = data.getClipData();
                results = new Uri[clipData.getItemCount()];
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    results[i] = clipData.getItemAt(i).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[]{data.getData()};
            }
        }
        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }
}
