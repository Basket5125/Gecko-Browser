package com.example.geckobrowser;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.util.Base64;

import org.mozilla.geckoview.WebRequestError;

/** Builds the page shown instead of a blank screen when a page cannot be loaded. */
final class ErrorPages {

    private ErrorPages() {
    }

    static boolean isOnline(Context context) {
        try {
            ConnectivityManager cm =
                    (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo info = cm == null ? null : cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (SecurityException e) {
            return true; // cannot tell: assume online and show the server error
        }
    }

    /** data: URI of the error page for a failed load of {@code uri}. */
    static String build(Context context, String uri, WebRequestError error) {
        String host = uri == null ? "" : Uri.parse(uri).getHost();
        if (host == null || host.isEmpty()) {
            host = uri == null ? "" : uri;
        }
        boolean offline = error.code == WebRequestError.ERROR_OFFLINE || !isOnline(context);
        String title;
        String text;
        String icon;
        if (offline) {
            title = context.getString(R.string.error_offline_title);
            text = context.getString(R.string.error_offline_text);
            icon = ICON_OFFLINE;
        } else if (error.category == WebRequestError.ERROR_CATEGORY_SECURITY) {
            title = context.getString(R.string.error_secure_title);
            text = context.getString(R.string.error_secure_text, host);
            icon = ICON_LOCK;
        } else if (error.category == WebRequestError.ERROR_CATEGORY_NETWORK
                || error.code == WebRequestError.ERROR_UNKNOWN_HOST) {
            title = context.getString(R.string.error_server_title);
            text = context.getString(R.string.error_server_text, host);
            icon = ICON_SERVER;
        } else {
            title = context.getString(R.string.error_generic_title);
            text = context.getString(R.string.error_generic_text, host);
            icon = ICON_SERVER;
        }
        boolean canRetry = uri != null && (uri.startsWith("http://") || uri.startsWith("https://"));
        String retry = canRetry
                ? "<a class=\"btn\" href=\"" + escape(uri) + "\">"
                        + escape(context.getString(R.string.error_retry)) + "</a>"
                : "";
        String html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + escape(title) + "</title><style>" + CSS + "</style></head><body>"
                + "<div class=\"card\">" + icon
                + "<h1>" + escape(title) + "</h1>"
                + "<p>" + escape(text) + "</p>"
                + retry
                + "<div class=\"code\">" + escape(context.getString(R.string.error_code,
                        errorName(error.code))) + "</div>"
                + "</div>"
                + (offline && canRetry
                        // Reload by itself once the connection is back.
                        ? "<script>addEventListener('online',function(){location.href="
                                + jsString(uri) + "})</script>"
                        : "")
                + "</body></html>";
        try {
            return "data:text/html;charset=utf-8;base64,"
                    + Base64.encodeToString(html.getBytes("UTF-8"), Base64.NO_WRAP);
        } catch (java.io.UnsupportedEncodingException e) {
            return null;
        }
    }

    private static String errorName(int code) {
        for (java.lang.reflect.Field field : WebRequestError.class.getFields()) {
            try {
                if (field.getName().startsWith("ERROR_") && !field.getName().startsWith("ERROR_CATEGORY")
                        && field.getType() == int.class && field.getInt(null) == code) {
                    return field.getName();
                }
            } catch (IllegalAccessException ignored) {
                // public static field: cannot happen
            }
        }
        return String.valueOf(code);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String jsString(String s) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c < 0x20 || c > 0x7e || c == '"' || c == '\\' || c == '<' || c == '>') {
                out.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }

    private static final String CSS =
            "html,body{margin:0;height:100%;background:#eef3f7;color:#263238;"
            + "font-family:Roboto,'Helvetica Neue',Arial,sans-serif}"
            + "body{display:flex;align-items:center;justify-content:center;padding:16px;"
            + "box-sizing:border-box}"
            + ".card{background:#fff;border:1px solid #d5dee5;border-radius:10px;max-width:360px;"
            + "width:100%;padding:28px 22px 18px;text-align:center;box-sizing:border-box}"
            + "svg{width:72px;height:72px;margin-bottom:6px}"
            + "h1{font-size:21px;margin:8px 0 10px;line-height:1.25}"
            + "p{font-size:15px;line-height:1.45;color:#546e7a;margin:0 0 22px;word-wrap:break-word}"
            + ".btn{display:block;padding:13px;border-radius:6px;background:#1e88e5;color:#fff;"
            + "text-decoration:none;font-weight:bold;font-size:16px;border:1px solid #1565c0}"
            + ".code{margin-top:16px;font-size:11px;color:#90a4ae;word-wrap:break-word}"
            + "@media (prefers-color-scheme:dark){html,body{background:#000;color:#eceff1}"
            + ".card{background:#121212;border-color:#263238}p{color:#b0bec5}}";

    private static final String ICON_OFFLINE =
            "<svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"12\" fill=\"#ffa000\"/>"
            + "<path fill=\"#fff\" d=\"M12 7.2c2.6 0 5 1 6.8 2.7l-1.3 1.4A7.9 7.9 0 0 0 12 9.1c-2.1 0-4 .8-5.5 2.2"
            + "L5.2 9.9A9.8 9.8 0 0 1 12 7.2zm0 3.8c1.6 0 3 .6 4.1 1.6l-1.3 1.4a4 4 0 0 0-5.6 0l-1.3-1.4"
            + "A5.9 5.9 0 0 1 12 11zm0 3.8a2 2 0 1 1 0 4 2 2 0 0 1 0-4z\"/>"
            + "<path stroke=\"#fff\" stroke-width=\"1.6\" stroke-linecap=\"round\" d=\"M5.5 5.5l13 13\"/></svg>";

    private static final String ICON_SERVER =
            "<svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"12\" fill=\"#78909c\"/>"
            + "<path fill=\"#fff\" d=\"M11 6h2v8h-2zm0 10h2v2h-2z\"/></svg>";

    private static final String ICON_LOCK =
            "<svg viewBox=\"0 0 24 24\"><circle cx=\"12\" cy=\"12\" r=\"12\" fill=\"#e53935\"/>"
            + "<path fill=\"#fff\" d=\"M8 11V9a4 4 0 1 1 8 0v2h1v7H7v-7h1zm2 0h4V9a2 2 0 1 0-4 0v2z\"/></svg>";
}
