package de.prfctbaum.parkkino;

import android.content.MutableContextWrapper;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;

/**
 * Bewahrt die offene Seite auf, wenn Android Auto die App beim Losfahren schließt. Nach dem Anhalten
 * geht es dort weiter, ohne neu zu laden, neu anzumelden oder das Profil neu zu wählen.
 */
final class ParkedPage {
    private static ParkedPage kept;

    final WebView web;
    final boolean desktop;
    final String viewKey;
    private final int densityDpi;

    private ParkedPage(WebView web, boolean desktop, String viewKey, int densityDpi) {
        this.web = web;
        this.desktop = desktop;
        this.viewKey = viewKey;
        this.densityDpi = densityDpi;
    }

    /** Die WebView muss bereits angehalten und aus ihrem Layout entfernt sein. */
    static void keep(WebView web, boolean desktop, String viewKey, int densityDpi) {
        drop();
        MutableContextWrapper context = (MutableContextWrapper) web.getContext();
        context.setBaseContext(context.getApplicationContext());
        web.setWebChromeClient(null);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                drop();
                return true;
            }
        });
        kept = new ParkedPage(web, desktop, viewKey, densityDpi);
    }

    /** Liefert die Seite höchstens einmal und nur für ein Display mit gleicher Pixeldichte. */
    static ParkedPage take(int densityDpi) {
        ParkedPage page = kept;
        if (page == null) return null;
        if (page.densityDpi != densityDpi) {
            drop();
            return null;
        }
        kept = null;
        return page;
    }

    private static void drop() {
        if (kept == null) return;
        kept.web.destroy();
        kept = null;
    }
}
