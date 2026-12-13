package kz.shortdrama.viewer;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;

/** The provider owns playback, authentication and episode availability. */
public final class OfficialPlayerActivity extends ViewerUi {
    private WebView web;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback exit;

    static boolean allowed(Uri uri, boolean stories) {
        return stories ? OfficialCatalog.allowedHost(uri, "stories.show")
                : OfficialCatalog.allowedHost(uri, "ivi.tv") || OfficialCatalog.allowedHost(uri, "ivi.ru");
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Uri page = getIntent().getData();
        boolean stories = OfficialCatalog.allowedHost(page, "stories.show");
        if (!allowed(page, stories)) {
            finish();
            return;
        }
        root = column();
        root.setFitsSystemWindows(true);
        setContentView(root);
        LinearLayout header = base(getIntent().getStringExtra("heading"), true);
        View refresh = iconButton(R.drawable.ic_refresh, "Открыть серию заново");
        header.addView(refresh, new LinearLayout.LayoutParams(dp(48), dp(48)));
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(4)));
        Button retry = button("Не удалось загрузить плеер · Повторить");
        retry.setVisibility(View.GONE);
        root.addView(retry, new LinearLayout.LayoutParams(-1, -2));
        if (WebView.getCurrentWebViewPackage() == null) {
            refresh.setVisibility(View.GONE);
            root.addView(text("Для просмотра включите или обновите Android System WebView.", 16, MUTED, false));
            return;
        }
        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setDomStorageEnabled(true);
        settings.setJavaScriptEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return request.isForMainFrame() && !allowed(request.getUrl(), stories);
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) retry.setVisibility(View.VISIBLE);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request) {
                String[] resources = request.getResources();
                if (allowed(request.getOrigin(), stories) && resources.length == 1
                        && PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(resources[0])) {
                    request.grant(new String[]{PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID});
                } else {
                    request.deny();
                }
            }

            @Override public void onProgressChanged(WebView view, int value) {
                progress.setProgress(value);
                progress.setVisibility(value == 100 ? View.GONE : View.VISIBLE);
            }

            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreen != null) { callback.onCustomViewHidden(); return; }
                fullscreen = view;
                exit = callback;
                root.setVisibility(View.GONE);
                addContentView(view, new android.view.ViewGroup.LayoutParams(-1, -1));
            }

            @Override public void onHideCustomView() { closeFullscreen(); }
        });
        View.OnClickListener reload = v -> {
            retry.setVisibility(View.GONE);
            web.loadUrl(page.toString());
        };
        refresh.setOnClickListener(reload);
        retry.setOnClickListener(reload);
        web.loadUrl(page.toString());
    }

    private void closeFullscreen() {
        if (fullscreen == null) return;
        ((android.view.ViewGroup) fullscreen.getParent()).removeView(fullscreen);
        fullscreen = null;
        root.setVisibility(View.VISIBLE);
        exit.onCustomViewHidden();
        exit = null;
    }

    @Override public void onBackPressed() {
        if (fullscreen != null) closeFullscreen();
        else finish();
    }

    @Override protected void onPause() {
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override protected void onDestroy() {
        closeFullscreen();
        if (web != null) {
            root.removeView(web);
            web.destroy();
        }
        posters.close();
        super.onDestroy();
    }
}
