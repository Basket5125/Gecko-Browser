package com.example.geckobrowser;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Parental control: checks the sites a child opens against Cloudflare's family filter
 * ("1.1.1.1 for Families", resolver 1.1.1.3 / 1.0.0.3), which answers 0.0.0.0 for adult
 * and malware domains. Blocked sites can be opened with the parent's PIN, once (until the
 * browser is closed), for today, or always.
 *
 * Only the host name is sent, as an ordinary DNS query (no browsing history, no account).
 * If the filter cannot be reached the site is allowed, so a network without access to
 * 1.1.1.3 does not lock the browser.
 */
final class ParentalControl {

    static final int MIN_PIN_LENGTH = 6;

    private static final String PREFS = "parentalControl";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_PIN_HASH = "pinHash";
    private static final String KEY_PIN_SALT = "pinSalt";
    private static final String ALLOW_PREFIX = "allow:";
    private static final String[] RESOLVERS = {"1.1.1.3", "1.0.0.3"};
    private static final int DNS_TIMEOUT_MS = 1500;
    private static final long CACHE_MS = 60 * 60 * 1000L;
    private static final int MAX_FAILED_PINS = 5;
    private static final long PIN_LOCKOUT_MS = 60 * 1000L;

    private static final Map<String, Long> checkedAt = new HashMap<>();
    private static final Map<String, Boolean> blockedCache = new HashMap<>();
    /** Allowed with "only now": forgotten when the process ends. */
    private static final Set<String> allowedThisRun = new HashSet<>();
    private static int failedPins;
    private static long lockedUntil;

    private ParentalControl() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context context) {
        SharedPreferences p = prefs(context);
        return p.getBoolean(KEY_ENABLED, false) && p.getString(KEY_PIN_HASH, null) != null;
    }

    static boolean isValidNewPin(String pin) {
        return pin != null && pin.length() >= MIN_PIN_LENGTH && pin.matches("[0-9]+");
    }

    /** Turns parental control on with a new PIN (already validated by the caller). */
    static void enable(Context context, String pin) {
        byte[] salt = PasswordVault.random(16); // /dev/urandom: SecureRandom is weak on 4.1-4.3
        String saltHex = hex(salt);
        prefs(context).edit()
                .putString(KEY_PIN_SALT, saltHex)
                .putString(KEY_PIN_HASH, hash(saltHex, pin))
                .putBoolean(KEY_ENABLED, true)
                .commit();
    }

    /** Turns parental control off and forgets the PIN and every exception. */
    static void disable(Context context) {
        prefs(context).edit().clear().commit();
        synchronized (ParentalControl.class) {
            allowedThisRun.clear();
        }
    }

    /** Seconds the PIN prompt stays locked after too many wrong PINs, or 0. */
    static synchronized long lockoutSecondsLeft() {
        long left = lockedUntil - System.currentTimeMillis();
        return left > 0 ? (left + 999) / 1000 : 0;
    }

    static synchronized boolean checkPin(Context context, String pin) {
        if (lockoutSecondsLeft() > 0) {
            return false;
        }
        SharedPreferences p = prefs(context);
        String salt = p.getString(KEY_PIN_SALT, null);
        String expected = p.getString(KEY_PIN_HASH, null);
        boolean ok = salt != null && expected != null && pin != null
                && MessageDigest.isEqual(expected.getBytes(), hash(salt, pin).getBytes());
        if (ok) {
            failedPins = 0;
        } else if (++failedPins >= MAX_FAILED_PINS) {
            failedPins = 0;
            lockedUntil = System.currentTimeMillis() + PIN_LOCKOUT_MS;
        }
        return ok;
    }

    static final int ALLOW_NOW = 0;
    static final int ALLOW_TODAY = 1;
    static final int ALLOW_ALWAYS = 2;

    static void allow(Context context, String host, int how) {
        host = normalize(host);
        if (host == null) {
            return;
        }
        if (how == ALLOW_NOW) {
            synchronized (ParentalControl.class) {
                allowedThisRun.add(host);
            }
            return;
        }
        long until;
        if (how == ALLOW_ALWAYS) {
            until = Long.MAX_VALUE;
        } else {
            Calendar end = Calendar.getInstance();
            end.set(Calendar.HOUR_OF_DAY, 23);
            end.set(Calendar.MINUTE, 59);
            end.set(Calendar.SECOND, 59);
            end.set(Calendar.MILLISECOND, 999);
            until = end.getTimeInMillis();
        }
        prefs(context).edit().putLong(ALLOW_PREFIX + host, until).commit();
    }

    /** Host of an http(s) URL that has to be checked, or null when nothing to check. */
    static String hostToCheck(String url) {
        if (url == null) {
            return null;
        }
        Uri uri = Uri.parse(url);
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return null;
        }
        String host = normalize(uri.getHost());
        if (host == null || host.equals("localhost") || host.endsWith(".local")
                || host.matches("[0-9.]+") || host.indexOf(':') >= 0 || host.indexOf('.') < 0) {
            return null;
        }
        return host;
    }

    private static String normalize(String host) {
        if (host == null) {
            return null;
        }
        host = host.trim().toLowerCase(Locale.ROOT);
        while (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        return host.isEmpty() ? null : host;
    }

    /** True when the parent allowed this host (or a parent domain of it). */
    static boolean isAllowedByParent(Context context, String host) {
        SharedPreferences p = prefs(context);
        long now = System.currentTimeMillis();
        for (String h = host; h != null; h = parentDomain(h)) {
            synchronized (ParentalControl.class) {
                if (allowedThisRun.contains(h)) {
                    return true;
                }
            }
            long until = p.getLong(ALLOW_PREFIX + h, 0);
            if (until > now) {
                return true;
            } else if (until != 0) {
                p.edit().remove(ALLOW_PREFIX + h).apply();
            }
        }
        return false;
    }

    private static String parentDomain(String host) {
        int dot = host.indexOf('.');
        String rest = dot >= 0 ? host.substring(dot + 1) : null;
        return rest != null && rest.indexOf('.') >= 0 ? rest : null;
    }

    /**
     * Whether the family filter blocks the host. Blocking network call: run off the UI
     * thread. Results are cached for an hour; failures are not cached.
     */
    static boolean isBlocked(String host) {
        long now = System.currentTimeMillis();
        synchronized (ParentalControl.class) {
            Long at = checkedAt.get(host);
            if (at != null && now - at < CACHE_MS) {
                return blockedCache.get(host);
            }
        }
        Boolean blocked = null;
        for (String resolver : RESOLVERS) {
            blocked = queryFamilyDns(resolver, host);
            if (blocked != null) {
                break;
            }
        }
        if (blocked == null) {
            Log.w("GeckoBrowser", "Parental filter unreachable, allowing " + host);
            return false;
        }
        synchronized (ParentalControl.class) {
            checkedAt.put(host, now);
            blockedCache.put(host, blocked);
        }
        return blocked;
    }

    /** One A query; true = answered 0.0.0.0 (filtered), false = real answer, null = failed. */
    private static Boolean queryFamilyDns(String resolver, String host) {
        DatagramSocket socket = null;
        try {
            byte[] query = buildQuery(host);
            socket = new DatagramSocket();
            socket.setSoTimeout(DNS_TIMEOUT_MS);
            InetAddress server = InetAddress.getByName(resolver);
            socket.send(new DatagramPacket(query, query.length, server, 53));
            byte[] buffer = new byte[1500];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            return parseFiltered(buffer, response.getLength(), query[0], query[1]);
        } catch (Exception e) {
            return null;
        } finally {
            if (socket != null) {
                socket.close();
            }
        }
    }

    private static byte[] buildQuery(String host) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int id = new SecureRandom().nextInt(0x10000);
        out.write(id >> 8);
        out.write(id & 0xff);
        out.write(0x01); // recursion desired
        out.write(0x00);
        out.write(0); out.write(1); // 1 question
        out.write(0); out.write(0);
        out.write(0); out.write(0);
        out.write(0); out.write(0);
        for (String label : host.split("\\.")) {
            byte[] bytes = java.net.IDN.toASCII(label).getBytes("US-ASCII");
            if (bytes.length == 0 || bytes.length > 63) {
                throw new IllegalArgumentException("bad label");
            }
            out.write(bytes.length);
            out.write(bytes);
        }
        out.write(0);
        out.write(0); out.write(1); // type A
        out.write(0); out.write(1); // class IN
        return out.toByteArray();
    }

    private static Boolean parseFiltered(byte[] b, int len, byte id0, byte id1) {
        if (len < 12 || b[0] != id0 || b[1] != id1 || (b[2] & 0x80) == 0) {
            return null;
        }
        int rcode = b[3] & 0x0f;
        if (rcode == 3) {
            return false; // NXDOMAIN: the page will fail to load anyway
        }
        if (rcode != 0) {
            return null;
        }
        int qd = ((b[4] & 0xff) << 8) | (b[5] & 0xff);
        int an = ((b[6] & 0xff) << 8) | (b[7] & 0xff);
        int pos = 12;
        for (int i = 0; i < qd; i++) {
            pos = skipName(b, pos, len) + 4;
        }
        for (int i = 0; i < an && pos < len; i++) {
            pos = skipName(b, pos, len);
            if (pos + 10 > len) {
                return null;
            }
            int type = ((b[pos] & 0xff) << 8) | (b[pos + 1] & 0xff);
            int rdLength = ((b[pos + 8] & 0xff) << 8) | (b[pos + 9] & 0xff);
            pos += 10;
            if (type == 1 && rdLength == 4 && pos + 4 <= len) {
                if (b[pos] == 0 && b[pos + 1] == 0 && b[pos + 2] == 0 && b[pos + 3] == 0) {
                    return true;
                }
            }
            pos += rdLength;
        }
        return false; // real addresses, or no A record (CNAME only / empty)
    }

    private static int skipName(byte[] b, int pos, int len) {
        while (pos < len) {
            int l = b[pos] & 0xff;
            if (l == 0) {
                return pos + 1;
            }
            if ((l & 0xc0) == 0xc0) {
                return pos + 2;
            }
            pos += l + 1;
        }
        return len;
    }

    private static String hash(String salt, String pin) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] data = (salt + ":" + pin).getBytes("UTF-8");
            for (int i = 0; i < 10000; i++) {
                data = digest.digest(data);
            }
            return hex(data);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte value : bytes) {
            s.append(String.format(Locale.ROOT, "%02x", value));
        }
        return s.toString();
    }
}
