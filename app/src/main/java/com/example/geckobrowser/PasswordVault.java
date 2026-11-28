package com.example.geckobrowser;

import android.content.Context;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypted password store ("vault"), one file in the app's private storage.
 *
 * - Master password -> PBKDF2-HMAC-SHA256 (own implementation: Android before 4.4 hashes
 *   only the low 8 bits of each character in its PBKDF2WithHmacSHA1) -> 64 bytes:
 *   32 for AES-256, 32 for HMAC-SHA256.
 * - Contents: JSON, encrypted with AES-256-CBC, then authenticated with HMAC-SHA256 over
 *   everything stored (encrypt-then-MAC). A wrong password or a modified file fails the
 *   MAC check before anything is decrypted. CBC + HMAC instead of GCM because GCM is
 *   not available on every supported Android version.
 * - Salt and IVs come straight from /dev/urandom (SecureRandom was badly seeded on
 *   Android 4.1-4.3).
 * - Decrypted logins and keys stay in memory only while unlocked; the vault locks itself
 *   after 10 minutes without use.
 * - Outside the encrypted part the file keeps salted SHA-256 hashes of the saved sites
 *   (and their parent domains), so the browser asks for the master password only on sites
 *   that have a saved login. Site names themselves are not stored in the clear.
 */
final class PasswordVault {

    static final int MIN_MASTER_LENGTH = 6;
    private static final String FILE = "passwords.vault";
    private static final int ITERATIONS = 20000;
    private static final long AUTO_LOCK_MS = 10 * 60 * 1000L;

    static final class Login {
        String guid;
        String origin;
        String formActionOrigin;
        String httpRealm;
        String username;
        String password;
        long created;
        long lastUsed;

        String host() {
            String o = origin == null ? "" : origin;
            int scheme = o.indexOf("://");
            String h = scheme >= 0 ? o.substring(scheme + 3) : o;
            int slash = h.indexOf('/');
            if (slash >= 0) {
                h = h.substring(0, slash);
            }
            int colon = h.lastIndexOf(':');
            if (colon >= 0) {
                h = h.substring(0, colon);
            }
            return h.toLowerCase(Locale.ROOT);
        }
    }

    private static byte[] encKey;
    private static byte[] macKey;
    private static byte[] salt;
    private static List<Login> logins;
    private static long lastUse;

    private PasswordVault() {
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE);
    }

    static boolean exists(Context context) {
        return file(context).isFile();
    }

    static synchronized boolean isUnlocked() {
        if (logins != null && System.currentTimeMillis() - lastUse > AUTO_LOCK_MS) {
            lock();
        }
        return logins != null;
    }

    static synchronized void lock() {
        if (encKey != null) {
            java.util.Arrays.fill(encKey, (byte) 0);
            java.util.Arrays.fill(macKey, (byte) 0);
        }
        encKey = null;
        macKey = null;
        salt = null;
        logins = null;
    }

    /** Creates a new, empty vault (replacing any old one) and leaves it unlocked. */
    static synchronized void create(Context context, String master) throws Exception {
        byte[] newSalt = random(16);
        byte[][] keys = deriveKeys(master, newSalt, ITERATIONS);
        salt = newSalt;
        encKey = keys[0];
        macKey = keys[1];
        logins = new ArrayList<>();
        lastUse = System.currentTimeMillis();
        save(context);
    }

    /** Opens the vault; false when the password is wrong. Slow (key derivation): not on UI thread. */
    static synchronized boolean unlock(Context context, String master) throws Exception {
        JSONObject stored = new JSONObject(readFile(file(context)));
        byte[] fileSalt = b64(stored.getString("salt"));
        int iterations = stored.getInt("iter");
        byte[] iv = b64(stored.getString("iv"));
        byte[] data = b64(stored.getString("data"));
        byte[][] keys = deriveKeys(master, fileSalt, iterations);
        byte[] mac = hmac(keys[1], macInput(iterations, fileSalt, iv, data));
        if (!MessageDigest.isEqual(mac, b64(stored.getString("mac")))) {
            return false;
        }
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keys[0], "AES"), new IvParameterSpec(iv));
        JSONArray array = new JSONArray(new String(cipher.doFinal(data), "UTF-8"));
        List<Login> list = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            Login l = new Login();
            l.guid = o.optString("guid", UUID.randomUUID().toString());
            l.origin = o.optString("origin", "");
            l.formActionOrigin = o.isNull("formActionOrigin") ? null : o.optString("formActionOrigin");
            l.httpRealm = o.isNull("httpRealm") ? null : o.optString("httpRealm");
            l.username = o.optString("username", "");
            l.password = o.optString("password", "");
            l.created = o.optLong("created");
            l.lastUsed = o.optLong("lastUsed");
            list.add(l);
        }
        salt = fileSalt;
        encKey = keys[0];
        macKey = keys[1];
        logins = list;
        lastUse = System.currentTimeMillis();
        return true;
    }

    static synchronized void delete(Context context) {
        lock();
        siteIndex = null;
        //noinspection ResultOfMethodCallIgnored
        file(context).delete();
    }

    /** Copy of all logins (unlocked vault only). */
    static synchronized List<Login> all() {
        if (!isUnlocked()) {
            return new ArrayList<>();
        }
        lastUse = System.currentTimeMillis();
        return new ArrayList<>(logins);
    }

    /** Logins whose site is {@code domain} or a subdomain of it. */
    static synchronized List<Login> forDomain(String domain) {
        List<Login> out = new ArrayList<>();
        if (domain == null) {
            return out;
        }
        domain = domain.toLowerCase(Locale.ROOT);
        for (Login l : all()) {
            String host = l.host();
            if (host.equals(domain) || host.endsWith("." + domain) || domain.endsWith("." + host)) {
                out.add(l);
            }
        }
        return out;
    }

    /** Adds a login, or replaces the one with the same guid / site + username. */
    static synchronized void put(Context context, Login login) throws Exception {
        if (!isUnlocked()) {
            throw new IllegalStateException("locked");
        }
        long now = System.currentTimeMillis();
        Login existing = null;
        for (Login l : logins) {
            if ((login.guid != null && login.guid.equals(l.guid))
                    || (l.host().equals(login.host()) && l.username.equals(login.username))) {
                existing = l;
                break;
            }
        }
        if (existing == null) {
            login.guid = login.guid == null ? UUID.randomUUID().toString() : login.guid;
            login.created = now;
            logins.add(login);
            existing = login;
        } else {
            existing.origin = login.origin;
            existing.formActionOrigin = login.formActionOrigin;
            existing.httpRealm = login.httpRealm;
            existing.username = login.username;
            existing.password = login.password;
        }
        existing.lastUsed = now;
        save(context);
    }

    static synchronized void remove(Context context, String guid) throws Exception {
        if (!isUnlocked()) {
            throw new IllegalStateException("locked");
        }
        for (int i = 0; i < logins.size(); i++) {
            if (logins.get(i).guid.equals(guid)) {
                logins.remove(i);
                break;
            }
        }
        save(context);
    }

    private static void save(Context context) throws Exception {
        JSONArray array = new JSONArray();
        for (Login l : logins) {
            JSONObject o = new JSONObject();
            o.put("guid", l.guid);
            o.put("origin", l.origin);
            o.put("formActionOrigin", l.formActionOrigin == null ? JSONObject.NULL : l.formActionOrigin);
            o.put("httpRealm", l.httpRealm == null ? JSONObject.NULL : l.httpRealm);
            o.put("username", l.username);
            o.put("password", l.password);
            o.put("created", l.created);
            o.put("lastUsed", l.lastUsed);
            array.put(o);
        }
        byte[] iv = random(16);
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(encKey, "AES"), new IvParameterSpec(iv));
        byte[] data = cipher.doFinal(array.toString().getBytes("UTF-8"));
        JSONObject stored = new JSONObject();
        stored.put("v", 1);
        stored.put("kdf", "pbkdf2-hmac-sha256");
        stored.put("iter", ITERATIONS);
        stored.put("salt", b64(salt));
        stored.put("iv", b64(iv));
        stored.put("data", b64(data));
        stored.put("mac", b64(hmac(macKey, macInput(ITERATIONS, salt, iv, data))));
        JSONArray index = new JSONArray();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Login l : logins) {
            for (String d = l.host(); d != null; d = parentDomain(d)) {
                String h = siteHash(salt, d);
                if (seen.add(h)) {
                    index.put(h);
                }
            }
        }
        stored.put("sites", index);
        siteIndex = null;
        // Write to a temporary file first so a crash cannot leave half a vault behind.
        File target = file(context);
        File tmp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(stored.toString().getBytes("UTF-8"));
            out.getFD().sync();
        }
        if (!tmp.renameTo(target)) {
            throw new java.io.IOException("Cannot replace " + target);
        }
        lastUse = System.currentTimeMillis();
    }

    private static java.util.Set<String> siteIndex;
    private static byte[] siteIndexSalt;

    private static String parentDomain(String host) {
        int dot = host.indexOf('.');
        String rest = dot >= 0 ? host.substring(dot + 1) : null;
        return rest != null && rest.indexOf('.') >= 0 ? rest : null;
    }

    private static String siteHash(byte[] s, String domain) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(s);
            digest.update(domain.toLowerCase(Locale.ROOT).getBytes("UTF-8"));
            return b64(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether a login may be saved for this site (works while locked; no false negatives). */
    static synchronized boolean mightHaveLogin(Context context, String domain) {
        if (domain == null || !exists(context)) {
            return false;
        }
        try {
            if (siteIndex == null) {
                JSONObject stored = new JSONObject(readFile(file(context)));
                JSONArray sites = stored.optJSONArray("sites");
                if (sites == null) {
                    return true; // older file without an index: cannot tell
                }
                siteIndexSalt = b64(stored.getString("salt"));
                siteIndex = new java.util.HashSet<>();
                for (int i = 0; i < sites.length(); i++) {
                    siteIndex.add(sites.getString(i));
                }
            }
            for (String d = domain.toLowerCase(Locale.ROOT); d != null; d = parentDomain(d)) {
                if (siteIndex.contains(siteHash(siteIndexSalt, d))) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    private static byte[] macInput(int iterations, byte[] s, byte[] iv, byte[] data) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(("gecko-vault-v1|" + iterations + "|").getBytes("UTF-8"));
        out.write(s);
        out.write(iv);
        out.write(data);
        return out.toByteArray();
    }

    /** PBKDF2-HMAC-SHA256 (RFC 8018) giving 64 bytes: {AES key, HMAC key}. */
    private static byte[][] deriveKeys(String master, byte[] s, int iterations) throws Exception {
        Mac prf = Mac.getInstance("HmacSHA256");
        prf.init(new SecretKeySpec(master.getBytes("UTF-8"), "HmacSHA256"));
        byte[] out = new byte[64];
        for (int block = 1; block <= 2; block++) {
            prf.update(s);
            prf.update(new byte[] {0, 0, 0, (byte) block});
            byte[] u = prf.doFinal();
            byte[] t = u.clone();
            for (int i = 1; i < iterations; i++) {
                u = prf.doFinal(u);
                for (int j = 0; j < t.length; j++) {
                    t[j] ^= u[j];
                }
            }
            System.arraycopy(t, 0, out, (block - 1) * 32, 32);
        }
        byte[] enc = java.util.Arrays.copyOfRange(out, 0, 32);
        byte[] mac = java.util.Arrays.copyOfRange(out, 32, 64);
        java.util.Arrays.fill(out, (byte) 0);
        return new byte[][] {enc, mac};
    }

    private static byte[] hmac(byte[] key, byte[] data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    static byte[] random(int length) {
        byte[] bytes = new byte[length];
        try (FileInputStream in = new FileInputStream("/dev/urandom")) {
            int read = 0;
            while (read < length) {
                int n = in.read(bytes, read, length - read);
                if (n < 0) {
                    throw new java.io.IOException("EOF");
                }
                read += n;
            }
            return bytes;
        } catch (java.io.IOException e) {
            new java.security.SecureRandom().nextBytes(bytes);
            return bytes;
        }
    }

    private static String readFile(File f) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    private static String b64(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    private static byte[] b64(String s) {
        return Base64.decode(s, Base64.NO_WRAP);
    }
}
