package de.prfctbaum.parkkino;

import android.net.Uri;
import android.util.Patterns;

/** Macht aus einer Eingabe im Adressfeld eine ladbare URL. */
final class Address {
    private Address() {}

    static String toUrl(String input) {
        String text = input.trim();
        if (isWeb(Uri.parse(text))) return text;
        if (Patterns.WEB_URL.matcher(text).matches()) return "https://" + text;
        return "https://duckduckgo.com/?q=" + Uri.encode(text);
    }

    static boolean isWeb(Uri uri) {
        String scheme = uri.getScheme();
        return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
    }
}
