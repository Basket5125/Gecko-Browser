package com.example.geckobrowser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoWebExecutor;
import org.mozilla.geckoview.WebRequest;
import org.mozilla.geckoview.WebResponse;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/**
 * Fetches Firefox extension packages (.xpi). Gecko itself checks that Mozilla has signed them;
 * packages from addons.mozilla.org are also compared with the SHA-256 the site publishes.
 *
 * All methods block: not for the main thread.
 */
final class ExtensionPackage {

    private static final String API = "https://addons.mozilla.org/api/v5/addons/addon/";
    private static final int GECKO_VERSION = 162;
    private static final int MAX_PAGES = 8;
    private static final long MAX_BYTES = 60L * 1024 * 1024;
    private static final Pattern PAGE = Pattern.compile(
            "^https://addons\\.mozilla\\.org/(?:[^/?#]+/)?(?:android|firefox)/addon/([^/?#]+)");
    private static final Pattern DOWNLOAD = Pattern.compile(
            "^https://addons\\.mozilla\\.org/(?:[^?#]*/)?downloads/(?:file|latest)/.*",
            Pattern.CASE_INSENSITIVE);

    /** Something the user can understand: the message is a string resource. */
    static final class Problem extends IOException {
        final int text;

        Problem(int text) {
            this.text = text;
        }
    }

    private ExtensionPackage() {
    }

    /** The add-on whose page this is on addons.mozilla.org, or null. */
    static String slugOf(String url) {
        Matcher m = url == null ? null : PAGE.matcher(url);
        return m != null && m.find() ? m.group(1) : null;
    }

    static boolean isAddonDownload(String url) {
        return url != null && DOWNLOAD.matcher(url).matches();
    }

    /**
     * Downloads the newest version of an add-on that works with this Gecko.
     *
     * @param addon its name in addresses on addons.mozilla.org, or its id
     */
    static File download(GeckoRuntime runtime, String addon, File target) throws IOException {
        String next = API + android.net.Uri.encode(addon) + "/versions/?page_size=50";
        try {
            for (int page = 0; page < MAX_PAGES && next.startsWith(API); page++) {
                JSONObject list = new JSONObject(readText(open(runtime, next)));
                JSONArray versions = list.getJSONArray("results");
                for (int i = 0; i < versions.length(); i++) {
                    JSONObject version = versions.getJSONObject(i);
                    if (works(version.optJSONObject("compatibility"))) {
                        JSONObject file = version.getJSONObject("file");
                        save(open(runtime, file.getString("url")), target);
                        if (!file.getString("hash").equals("sha256:" + sha256(target))) {
                            throw new Problem(R.string.ext_error_damaged);
                        }
                        return target;
                    }
                }
                next = list.optString("next", "");
            }
        } catch (JSONException e) {
            throw new IOException("unexpected answer: " + e.getMessage());
        }
        throw new Problem(R.string.ext_error_version);
    }

    private static boolean works(JSONObject compatibility) {
        if (compatibility == null) {
            return false;
        }
        // Add-ons without an Android entry usually still run; their pages say "desktop".
        JSONObject app = compatibility.optJSONObject("android");
        if (app == null) {
            app = compatibility.optJSONObject("firefox");
        }
        return app != null && major(app.optString("min", "0")) <= GECKO_VERSION;
    }

    private static int major(String version) {
        Matcher m = Pattern.compile("^\\d{1,6}").matcher(version);
        return m.find() ? Integer.parseInt(m.group()) : 0;
    }

    private static InputStream open(GeckoRuntime runtime, String url) throws IOException {
        try {
            WebResponse response = new GeckoWebExecutor(runtime)
                    .fetch(new WebRequest(url)).poll(60 * 1000L);
            if (response != null && response.statusCode == 404) {
                throw new Problem(R.string.ext_error_not_found);
            }
            if (response == null || response.statusCode != 200 || response.body == null) {
                throw new IOException("HTTP " + (response == null ? "-" : response.statusCode));
            }
            response.setReadTimeoutMillis(60 * 1000L);
            return response.body;
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw new IOException(String.valueOf(e));
        }
    }

    private static String readText(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out);
            return out.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    /** Stores a stream (and closes it). */
    static void save(InputStream in, File target) throws IOException {
        try (OutputStream out = new FileOutputStream(target)) {
            copy(in, out);
        } finally {
            in.close();
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buffer)) > 0) {
            total += n;
            if (total > MAX_BYTES) {
                throw new Problem(R.string.ext_error_not_extension);
            }
            out.write(buffer, 0, n);
        }
    }

    private static String sha256(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) {
                hex.append(String.format(java.util.Locale.ROOT, "%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e.toString());
        }
    }

    /** Refuses files that are no extension, or that Gecko would refuse for their signature. */
    static void check(File file) throws IOException {
        ZipFile zip; // not try-with-resources: ZipFile is no Closeable before Android 4.4
        try {
            zip = new ZipFile(file);
        } catch (IOException e) {
            throw new Problem(R.string.ext_error_not_extension);
        }
        try {
            if (zip.getEntry("manifest.json") == null) {
                throw new Problem(R.string.ext_error_not_extension);
            }
            if (zip.getEntry("META-INF/mozilla.rsa") == null
                    && zip.getEntry("META-INF/cose.sig") == null) {
                throw new Problem(R.string.ext_error_unsigned);
            }
        } finally {
            zip.close();
        }
    }
}
