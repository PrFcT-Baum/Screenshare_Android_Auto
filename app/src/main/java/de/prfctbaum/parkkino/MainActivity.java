package de.prfctbaum.parkkino;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Startseite mit Streaming-Kacheln plus Vollbild-Browser. Läuft auf dem Handy und als
 * Parked App in Android Auto. Die Sperre während der Fahrt übernimmt Android Auto.
 */
public class MainActivity extends Activity {

    private record Service(String name, String url, int color, boolean desktop) {}

    // desktop: Dienste, deren Mobilseite statt des Players nur auf die App verweist.
    private static final Service[] SERVICES = {
        new Service("YouTube", "https://m.youtube.com/", 0xFFC4161C, false),
        new Service("Netflix", "https://www.netflix.com/browse", 0xFF8C0A10, true),
        new Service("Prime Video", "https://www.primevideo.com/", 0xFF0B6E99, true),
        new Service("Disney+", "https://www.disneyplus.com/", 0xFF14307A, true),
        new Service("Twitch", "https://m.twitch.tv/", 0xFF6B3FC0, false),
        new Service("ARD", "https://www.ardmediathek.de/", 0xFF0A3A6B, false),
        new Service("ZDF", "https://www.zdf.de/", 0xFFB3470F, false),
        new Service("Joyn", "https://www.joyn.de/", 0xFF3A3F4A, true),
    };
    private static final int COLUMNS = 4;

    private static final String STATE_BROWSING = "browsing";
    private static final String STATE_DESKTOP = "desktop";
    private static final String PAUSE_MEDIA =
        "document.querySelectorAll('video,audio').forEach(function(m){"
            + "if(!m.paused){m.parkkinoResume=true;m.pause()}})";
    /** Setzt nur fort, was PAUSE_MEDIA angehalten hat, nicht vom Nutzer Pausiertes. */
    private static final String RESUME_MEDIA =
        "document.querySelectorAll('video,audio').forEach(function(m){"
            + "if(m.parkkinoResume){m.parkkinoResume=false;m.play().catch(function(){})}})";

    private FrameLayout root;
    private LinearLayout browser;
    private View home;
    private WebView web;
    private String mobileUserAgent;
    private boolean desktop;
    private boolean clearHistory;
    private View fullscreenView;
    private WebChromeClient.CustomViewCallback fullscreenCallback;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.background));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            applyInsets(insets);
            return insets;
        });
        browser = buildBrowser();
        home = buildHome();
        root.addView(browser);
        root.addView(home);
        setContentView(root);

        boolean browsing = state != null && state.getBoolean(STATE_BROWSING);
        if (browsing) {
            setDesktop(state.getBoolean(STATE_DESKTOP));
            browsing = web.restoreState(state) != null;
        }
        showBrowser(browsing);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(STATE_BROWSING, browser.getVisibility() == View.VISIBLE);
        out.putBoolean(STATE_DESKTOP, desktop);
        web.saveState(out);
    }

    /** Sobald Android Auto die App verdeckt (z. B. beim Losfahren), stoppt die Wiedergabe. */
    @Override
    protected void onPause() {
        web.evaluateJavascript(PAUSE_MEDIA, null);
        CookieManager.getInstance().flush();
        super.onPause();
    }

    /** Erst wenn Android Auto die App wieder freigibt, läuft das Video weiter. */
    @Override
    protected void onResume() {
        super.onResume();
        web.evaluateJavascript(RESUME_MEDIA, null);
    }

    @Override
    protected void onStop() {
        web.onPause();
        super.onStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        exitFullscreen();
        browser.removeView(web);
        web.destroy();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (fullscreenView != null) {
            exitFullscreen();
        } else if (browser.getVisibility() != View.VISIBLE) {
            super.onBackPressed();
        } else if (web.canGoBack()) {
            web.goBack();
        } else {
            goHome();
        }
    }

    // --- Oberfläche ---------------------------------------------------------------

    private View buildHome() {
        LinearLayout page = column();
        page.setPadding(dp(20), dp(12), dp(20), dp(12));

        TextView title = text(getString(R.string.app_name), 26, Color.WHITE);
        page.addView(title);
        page.addView(text(getString(R.string.subtitle), 15, 0xFFB8BDC7));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            page.addView(text(getString(R.string.needs_android_15), 15, 0xFFFFB300));
        }

        EditText address = new EditText(this);
        address.setHint(R.string.address_hint);
        address.setSingleLine();
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setOnEditorActionListener((v, action, event) -> {
            openAddress(address);
            return true;
        });
        LinearLayout addressRow = new LinearLayout(this);
        addressRow.addView(address, new LinearLayout.LayoutParams(0, dp(56), 1));
        addressRow.addView(button(R.string.open, v -> openAddress(address)),
            new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(56)));
        page.addView(addressRow);

        LinearLayout row = null;
        for (int i = 0; i < SERVICES.length; i++) {
            if (i % COLUMNS == 0) {
                row = new LinearLayout(this);
                page.addView(row);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(96), 1);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            row.addView(tile(SERVICES[i]), lp);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        // Verhindert, dass das Adressfeld beim Start sofort die Tastatur öffnet.
        page.setFocusableInTouchMode(true);
        return scroll;
    }

    private View tile(Service service) {
        Button tile = new Button(this);
        tile.setText(service.name());
        tile.setAllCaps(false);
        tile.setTextSize(18);
        tile.setTextColor(Color.WHITE);
        tile.setPadding(dp(4), 0, dp(4), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(service.color());
        shape.setCornerRadius(dp(12));
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), shape, null));
        tile.setOnClickListener(v -> open(service.url(), service.desktop()));
        return tile;
    }

    private LinearLayout buildBrowser() {
        LinearLayout bar = new LinearLayout(this);
        bar.addView(button(R.string.home, v -> goHome()));
        bar.addView(button(R.string.back, v -> onBackPressed()));
        bar.addView(button(R.string.reload, v -> web.reload()));

        LinearLayout layout = column();
        layout.addView(bar);
        web = buildWebView();
        layout.addView(web, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return layout;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView buildWebView() {
        WebView view = new WebView(this);
        view.setBackgroundColor(getColor(R.color.background));
        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        mobileUserAgent = settings.getUserAgentString();
        view.setWebViewClient(new Client());
        view.setWebChromeClient(new Chrome());
        return view;
    }

    private void applyInsets(WindowInsets insets) {
        if (fullscreenView != null) {
            root.setPadding(0, 0, 0, 0);
            return;
        }
        int left, top, right, bottom;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom;
        } else {
            left = insets.getSystemWindowInsetLeft();
            top = insets.getSystemWindowInsetTop();
            right = insets.getSystemWindowInsetRight();
            bottom = insets.getSystemWindowInsetBottom();
        }
        root.setPadding(left, top, right, bottom);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String value, int sp, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setGravity(Gravity.START);
        return view;
    }

    private Button button(int label, View.OnClickListener action) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setOnClickListener(action);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // --- Navigation -----------------------------------------------------------------

    private void openAddress(EditText address) {
        if (address.getText().toString().trim().isEmpty()) return;
        InputMethodManager ime = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        ime.hideSoftInputFromWindow(address.getWindowToken(), 0);
        open(Address.toUrl(address.getText().toString()), false);
    }

    private void open(String url, boolean asDesktop) {
        setDesktop(asDesktop);
        clearHistory = true;
        web.loadUrl(url);
        showBrowser(true);
    }

    private void goHome() {
        web.stopLoading();
        web.loadUrl("about:blank");
        showBrowser(false);
    }

    private void showBrowser(boolean visible) {
        browser.setVisibility(visible ? View.VISIBLE : View.GONE);
        home.setVisibility(visible ? View.GONE : View.VISIBLE);
    }

    private void setDesktop(boolean value) {
        desktop = value;
        String chrome = mobileUserAgent.replaceAll(".*Chrome/(\\d+).*", "$1");
        web.getSettings().setUserAgentString(value
            ? "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + chrome + ".0.0.0 Safari/537.36"
            : mobileUserAgent);
    }

    // --- Vollbild ---------------------------------------------------------------------

    private void enterFullscreen(View view, WebChromeClient.CustomViewCallback callback) {
        if (fullscreenView != null) {
            callback.onCustomViewHidden();
            return;
        }
        fullscreenView = view;
        fullscreenCallback = callback;
        view.setBackgroundColor(Color.BLACK);
        root.addView(view, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setSystemBars(false);
        root.requestApplyInsets();
    }

    private void exitFullscreen() {
        if (fullscreenView == null) return;
        root.removeView(fullscreenView);
        fullscreenView = null;
        WebChromeClient.CustomViewCallback callback = fullscreenCallback;
        fullscreenCallback = null;
        callback.onCustomViewHidden();
        setSystemBars(true);
        root.requestApplyInsets();
    }

    @SuppressWarnings("deprecation")
    private void setSystemBars(boolean visible) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            root.setSystemUiVisibility(visible ? 0 : View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            return;
        }
        WindowInsetsController controller = getWindow().getInsetsController();
        if (controller == null) return;
        if (visible) {
            controller.show(WindowInsets.Type.systemBars());
        } else {
            controller.setSystemBarsBehavior(
                WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsets.Type.systemBars());
        }
    }

    private class Chrome extends WebChromeClient {
        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            enterFullscreen(view, callback);
        }

        @Override
        public void onHideCustomView() {
            exitFullscreen();
        }

        /** Nur DRM (Widevine) freigeben, niemals Kamera oder Mikrofon. */
        @Override
        public void onPermissionRequest(PermissionRequest request) {
            for (String resource : request.getResources()) {
                if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(resource)) {
                    request.grant(new String[] {resource});
                    return;
                }
            }
            request.deny();
        }
    }

    private class Client extends WebViewClient {
        /** Webseiten bleiben in der App; Sprünge in andere Apps (intent:, market:) entfallen. */
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return !Address.isWeb(request.getUrl());
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (clearHistory && !"about:blank".equals(url)) {
                clearHistory = false;
                view.clearHistory();
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) {
                Toast.makeText(MainActivity.this,
                    getString(R.string.load_error, error.getDescription()), Toast.LENGTH_LONG).show();
            }
        }

        /** Stürzt der Renderer ab, wird die Seite neu aufgebaut statt die App zu beenden. */
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            exitFullscreen();
            browser.removeView(web);
            web.destroy();
            web = buildWebView();
            browser.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            showBrowser(false);
            return true;
        }
    }
}
