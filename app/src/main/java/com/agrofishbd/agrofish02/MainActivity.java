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
import android.graphics.pdf.PdfDocument;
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

    private void sharePdfFile(File pdfFile) throws Exception {
        Uri pdfUri = FileProvider.getUriForFile(
                MainActivity.this,
                getPackageName() + ".fileprovider",
                pdfFile
        );
        Intent sendIntent = new Intent(Intent.ACTION_SEND);
        sendIntent.setType("application/pdf");
        sendIntent.putExtra(Intent.EXTRA_STREAM, pdfUri);
        sendIntent.putExtra(Intent.EXTRA_TITLE, "বিক্রয় রসিদ");
        sendIntent.setClipData(ClipData.newUri(getContentResolver(), "বিক্রয় রসিদ PDF", pdfUri));
        sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(sendIntent, "রসিদ PDF শেয়ার করুন"));
    }

    private File receiptPdfFile(String fileName) throws Exception {
        File shareDir = new File(getCacheDir(), "receipt-share");
        if (!shareDir.exists() && !shareDir.mkdirs()) {
            throw new IllegalStateException("রসিদের ফোল্ডার তৈরি হয়নি");
        }
        String safeName = (fileName == null ? "Agro-Fish-Receipt.pdf" : fileName)
                .replaceAll("[^A-Za-z0-9._-]", "_");
        if (!safeName.toLowerCase().endsWith(".pdf")) safeName += ".pdf";
        return new File(shareDir, safeName);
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
        public void shareReceiptPdf(String html, String fileName) {
            runOnUiThread(() -> {
                if (html == null || html.length() < 100) {
                    Toast.makeText(MainActivity.this, "রসিদের তথ্য পাওয়া যায়নি", Toast.LENGTH_LONG).show();
                    return;
                }
                final WebView renderer = new WebView(MainActivity.this);
                final int density = Math.max(1, Math.round(getResources().getDisplayMetrics().density));
                final int cssWidth = 800;
                final int renderWidthPx = cssWidth * density;
                final FrameLayout.LayoutParams renderParams =
                        new FrameLayout.LayoutParams(renderWidthPx, 1200 * density);
                final boolean[] finished = {false};
                try {
                    renderer.setBackgroundColor(Color.WHITE);
                    renderer.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                    WebSettings renderSettings = renderer.getSettings();
                    renderSettings.setJavaScriptEnabled(true);
                    renderSettings.setDomStorageEnabled(true);
                    renderSettings.setDefaultTextEncodingName("UTF-8");
                    renderSettings.setLoadsImagesAutomatically(true);
                    renderSettings.setUseWideViewPort(true);
                    renderer.setTranslationX(-renderWidthPx - 20);
                    addContentView(renderer, renderParams);
                    renderer.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            if (finished[0]) return;
                            finished[0] = true;
                            view.postDelayed(() -> view.evaluateJavascript(
                                    "(function(){return Math.max(document.documentElement.scrollHeight,document.body.scrollHeight,document.querySelector('.receipt')?document.querySelector('.receipt').scrollHeight:0,1000);})()",
                                    result -> {
                                        PdfDocument pdf = new PdfDocument();
                                        try {
                                            int cssHeight = 1200;
                                            try {
                                                String digits = result == null ? "" : result.replaceAll("[^0-9]", "");
                                                if (!digits.isEmpty()) cssHeight = Integer.parseInt(digits);
                                            } catch (Exception ignored) {}
                                            cssHeight = Math.max(1000, Math.min(cssHeight + 24, 20000));
                                            int renderHeightPx = cssHeight * density;
                                            view.measure(
                                                    View.MeasureSpec.makeMeasureSpec(renderWidthPx, View.MeasureSpec.EXACTLY),
                                                    View.MeasureSpec.makeMeasureSpec(renderHeightPx, View.MeasureSpec.EXACTLY)
                                            );
                                            view.layout(0, 0, renderWidthPx, renderHeightPx);

                                            final int pageWidthPt = 595;
                                            final int pageHeightPt = 842;
                                            final int pageHeightCss = Math.round(pageHeightPt * (cssWidth / (float) pageWidthPt));
                                            final int pageCount = Math.max(1, (int) Math.ceil(cssHeight / (double) pageHeightCss));
                                            final float pageScale = pageWidthPt / (float) cssWidth;

                                            for (int pageNumber = 0; pageNumber < pageCount; pageNumber++) {
                                                PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(
                                                        pageWidthPt, pageHeightPt, pageNumber + 1
                                                ).create();
                                                PdfDocument.Page page = pdf.startPage(pageInfo);
                                                Canvas canvas = page.getCanvas();
                                                canvas.drawColor(Color.WHITE);
                                                canvas.save();
                                                canvas.scale(pageScale, pageScale);
                                                canvas.translate(0, -pageNumber * pageHeightCss);
                                                view.draw(canvas);
                                                canvas.restore();
                                                pdf.finishPage(page);
                                            }

                                            File pdfFile = receiptPdfFile(fileName);
                                            try (FileOutputStream output = new FileOutputStream(pdfFile)) {
                                                pdf.writeTo(output);
                                                output.flush();
                                            }
                                            pdf.close();
                                            if (renderer.getParent() instanceof ViewGroup) {
                                                ((ViewGroup) renderer.getParent()).removeView(renderer);
                                            }
                                            renderer.destroy();
                                            sharePdfFile(pdfFile);
                                        } catch (Exception renderError) {
                                            try { pdf.close(); } catch (Exception ignored) {}
                                            try {
                                                if (renderer.getParent() instanceof ViewGroup) {
                                                    ((ViewGroup) renderer.getParent()).removeView(renderer);
                                                }
                                                renderer.destroy();
                                            } catch (Exception ignored) {}
                                            Toast.makeText(MainActivity.this,
                                                    "PDF তৈরি করা যায়নি: " + renderError.getMessage(),
                                                    Toast.LENGTH_LONG).show();
                                        }
                                    }
                            ), 900);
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
                    try {
                        if (renderer.getParent() instanceof ViewGroup) {
                            ((ViewGroup) renderer.getParent()).removeView(renderer);
                        }
                        renderer.destroy();
                    } catch (Exception ignored) {}
                    Toast.makeText(MainActivity.this,
                            "PDF প্রস্তুত করা যায়নি: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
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
