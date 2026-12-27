package de.prfctbaum.parkkino;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.MutableContextWrapper;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Display;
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

import androidx.webkit.UserAgentMetadata;
import androidx.webkit.WebSettingsCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.List;
import java.util.Set;

/**
 * Startseite mit Streaming-Kacheln, Vollbild-Browser und Handyspiegelung. Läuft auf dem Handy und
 * als Parked App in Android Auto. Die Sperre während der Fahrt übernimmt Android Auto.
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
    private static final String STATE_VIEW_KEY = "viewKey";

    /** Standardkennung des eingebetteten Browsers, gemerkt vor der ersten Änderung. */
    private static UserAgentMetadata defaultHints;

    private FrameLayout root;
    private LinearLayout browser;
    private View home;
    private LinearLayout mirrorPage;
    private MirrorView mirror;
    private Runnable mirrorListener;
    private WebView web;
    private Button viewButton;
    private SharedPreferences views;
    /** Dienst, für den die gewählte Ansicht (Desktop oder mobil) gemerkt wird. */
    private String viewKey = "";
    private boolean desktop;
    private boolean onCar;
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
        onCar = display().getDisplayId() != Display.DEFAULT_DISPLAY;
        views = getSharedPreferences("views", MODE_PRIVATE);
        ParkedPage kept = onCar ? ParkedPage.take(densityDpi()) : null;
        browser = buildBrowser(kept == null ? newWebView() : kept.web);
        home = buildHome();
        mirrorPage = buildMirrorPage();
        root.addView(browser);
        root.addView(home);
        root.addView(mirrorPage);
        setContentView(root);

        if (kept != null) {
            viewKey = kept.viewKey;
            markDesktop(kept.desktop);
            show(browser);
        } else if (state != null && state.getBoolean(STATE_BROWSING)) {
            viewKey = state.getString(STATE_VIEW_KEY, "");
            setDesktop(state.getBoolean(STATE_DESKTOP));
            show(web.restoreState(state) != null ? browser : home);
        } else {
            show(onCar && MirrorService.isActive() ? mirrorPage : home);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(STATE_BROWSING, isShown(browser));
        out.putBoolean(STATE_DESKTOP, desktop);
        out.putString(STATE_VIEW_KEY, viewKey);
        web.saveState(out);
    }

    /** Sobald Android Auto die App verdeckt (z. B. beim Losfahren), stoppen Bild und Ton. */
    @Override
    protected void onPause() {
        web.evaluateJavascript(Scripts.PAUSE_MEDIA, null);
        setMuted(true);
        mirror.setRunning(false);
        saveLogins();
        super.onPause();
    }

    /** Erst wenn Android Auto die App wieder freigibt, läuft das Video weiter. */
    @Override
    protected void onResume() {
        super.onResume();
        setMuted(false);
        web.evaluateJavascript(Scripts.RESUME_MEDIA, null);
        mirror.setRunning(isShown(mirrorPage));
    }

    @Override
    protected void onStop() {
        web.onPause();
        saveLogins();
        super.onStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (onCar) MirrorService.removeListener(mirrorListener);
        exitFullscreen();
        browser.removeView(web);
        if (onCar && isShown(browser)) {
            ParkedPage.keep(web, desktop, viewKey, densityDpi());
        } else {
            web.destroy();
        }
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (fullscreenView != null) {
            exitFullscreen();
        } else if (isShown(mirrorPage)) {
            closeMirror();
        } else if (isShown(home)) {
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
            Service service = SERVICES[i];
            row.addView(tile(service.name(), service.color(),
                v -> open(service.url(), service.desktop())), lp);
        }
        LinearLayout.LayoutParams mirrorSize = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(72));
        mirrorSize.setMargins(dp(5), dp(5), dp(5), dp(5));
        page.addView(tile(getString(R.string.mirror), 0xFF1F6B4A, v -> openMirror()), mirrorSize);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        // Verhindert, dass das Adressfeld beim Start sofort die Tastatur öffnet.
        page.setFocusableInTouchMode(true);
        page.setDefaultFocusHighlightEnabled(false);
        return scroll;
    }

    private View tile(String label, int color, View.OnClickListener action) {
        Button tile = new Button(this);
        tile.setText(label);
        tile.setAllCaps(false);
        tile.setTextSize(18);
        tile.setTextColor(Color.WHITE);
        tile.setPadding(dp(4), 0, dp(4), 0);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(12));
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF), shape, null));
        tile.setOnClickListener(action);
        return tile;
    }

    private LinearLayout buildBrowser(WebView view) {
        LinearLayout bar = new LinearLayout(this);
        bar.addView(button(R.string.home, v -> goHome()));
        bar.addView(button(R.string.back, v -> onBackPressed()));
        bar.addView(button(R.string.reload, v -> web.reload()));
        viewButton = button(R.string.view_desktop, v -> toggleView());
        bar.addView(viewButton);

        LinearLayout layout = column();
        layout.addView(bar);
        attach(layout, view);
        return layout;
    }

    private LinearLayout buildMirrorPage() {
        LinearLayout bar = new LinearLayout(this);
        bar.addView(button(R.string.mirror_stop, v -> closeMirror()));
        mirror = new MirrorView(this);
        // Tippen blendet die Leiste aus und ein, damit das Bild das ganze Display nutzt.
        mirror.setOnClickListener(v ->
            bar.setVisibility(isShown(bar) ? View.GONE : View.VISIBLE));
        if (onCar) {
            mirrorListener = mirror::refresh;
            MirrorService.setListener(mirrorListener);
        }

        LinearLayout layout = column();
        layout.addView(bar);
        layout.addView(mirror, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return layout;
    }

    // --- Browser ----------------------------------------------------------------------

    /** Der austauschbare Kontext erlaubt es, die Seite in eine neue Activity mitzunehmen. */
    @SuppressLint("SetJavaScriptEnabled")
    private WebView newWebView() {
        WebView view = new WebView(new MutableContextWrapper(this));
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
        // Viele Dienste erneuern die Anmeldung über eine zweite Domain, wie in normalen Browsern.
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true);
        if (defaultHints == null
            && WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            defaultHints = WebSettingsCompat.getUserAgentMetadata(settings);
        }
        if (!isProtected(display())
            && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(view, Scripts.SOFTWARE_DRM, Set.of("*"));
        }
        return view;
    }

    private void attach(LinearLayout layout, WebView view) {
        web = view;
        ((MutableContextWrapper) view.getContext()).setBaseContext(this);
        view.setWebViewClient(new Client());
        view.setWebChromeClient(new Chrome());
        layout.addView(view, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    private void setMuted(boolean muted) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) {
            WebViewCompat.setAudioMuted(web, muted);
        }
    }

    /** Schreibt Anmeldungen sofort auf den Speicher, falls das System die App gleich beendet. */
    private static void saveLogins() {
        CookieManager.getInstance().flush();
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

    private int densityDpi() {
        return getResources().getDisplayMetrics().densityDpi;
    }

    @SuppressWarnings("deprecation")
    private Display display() {
        return getWindowManager().getDefaultDisplay();
    }

    /** Nur solche Displays zeigen Videos mit Hardware-Kopierschutz (meist nötig für HD). */
    private static boolean isProtected(Display display) {
        int needed = Display.FLAG_SECURE | Display.FLAG_SUPPORTS_PROTECTED_BUFFERS;
        return (display.getFlags() & needed) == needed;
    }

    private static boolean isShown(View view) {
        return view.getVisibility() == View.VISIBLE;
    }

    // --- Navigation -----------------------------------------------------------------

    private void openAddress(EditText address) {
        if (address.getText().toString().trim().isEmpty()) return;
        InputMethodManager ime = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        ime.hideSoftInputFromWindow(address.getWindowToken(), 0);
        open(Address.toUrl(address.getText().toString()), false);
    }

    private void open(String url, boolean desktopByDefault) {
        viewKey = String.valueOf(Uri.parse(url).getHost());
        setDesktop(views.getBoolean(viewKey, desktopByDefault));
        clearHistory = true;
        web.loadUrl(url);
        show(browser);
    }

    private void goHome() {
        web.stopLoading();
        web.loadUrl("about:blank");
        show(home);
    }

    private void openMirror() {
        if (!MirrorService.isActive()) {
            MirrorConsentActivity.open(this);
        } else if (!onCar) {
            Toast.makeText(this, R.string.mirror_started, Toast.LENGTH_LONG).show();
        }
        if (!onCar) return;
        show(mirrorPage);
        mirror.setRunning(true);
    }

    private void closeMirror() {
        mirror.setRunning(false);
        MirrorService.stop(this);
        show(home);
    }

    private void show(View page) {
        for (View each : List.of(browser, home, mirrorPage)) {
            each.setVisibility(each == page ? View.VISIBLE : View.GONE);
        }
    }

    /** Manche Dienste spielen nur in einer der beiden Ansichten. Die Wahl gilt dauerhaft. */
    private void toggleView() {
        setDesktop(!desktop);
        views.edit().putBoolean(viewKey, desktop).apply();
        web.reload();
    }

    private void markDesktop(boolean value) {
        desktop = value;
        viewButton.setText(value ? R.string.view_mobile : R.string.view_desktop);
    }

    private void setDesktop(boolean value) {
        markDesktop(value);
        String version = WebSettings.getDefaultUserAgent(this).replaceAll(".*Chrome/(\\d+).*", "$1");
        web.getSettings().setUserAgentString(value
            ? "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + version + ".0.0.0 Safari/537.36"
            : null);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            WebSettingsCompat.setUserAgentMetadata(web.getSettings(),
                value ? desktopHints(version) : defaultHints);
        }
    }

    /** Passend zur Desktop-Kennung, sonst widersprechen sich die Angaben des Browsers. */
    private static UserAgentMetadata desktopHints(String version) {
        return new UserAgentMetadata.Builder()
            .setBrandVersionList(List.of(
                brand("Chromium", version), brand("Not A(Brand", "24")))
            .setFullVersion(version + ".0.0.0")
            .setPlatform("Linux")
            .setPlatformVersion("")
            .setArchitecture("x86")
            .setBitness(64)
            .setModel("")
            .setMobile(false)
            .build();
    }

    private static UserAgentMetadata.BrandVersion brand(String name, String version) {
        return new UserAgentMetadata.BrandVersion.Builder()
            .setBrand(name).setMajorVersion(version).setFullVersion(version + ".0.0.0").build();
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

        /** Greift auch, wenn die Seite nach der Anmeldung ohne Neuladen weiterspringt. */
        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
            saveLogins();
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
            attach(browser, newWebView());
            show(home);
            return true;
        }
    }
}
