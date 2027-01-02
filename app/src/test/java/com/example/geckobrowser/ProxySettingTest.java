package com.example.geckobrowser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;

public class ProxySettingTest {
    private static Map<String, String> prefs(String text) {
        Map<String, String> prefs = new LinkedHashMap<>();
        ProxySetting.parse(text).putPrefs(prefs);
        return prefs;
    }

    @Test
    public void httpProxyIsUsedForBothKindsOfPages() {
        for (String text : new String[] {"10.0.0.1:8080", " http://10.0.0.1:8080/ "}) {
            Map<String, String> prefs = prefs(text);
            assertEquals("1", prefs.get("network.proxy.type"));
            assertEquals("\"10.0.0.1\"", prefs.get("network.proxy.http"));
            assertEquals("8080", prefs.get("network.proxy.ssl_port"));
            assertFalse(prefs.containsKey("network.proxy.socks"));
        }
    }

    @Test
    public void socksProxyLooksUpTheNames() {
        Map<String, String> prefs = prefs("SOCKS5://proxy.example.com:1080");
        assertEquals("\"proxy.example.com\"", prefs.get("network.proxy.socks"));
        assertEquals("5", prefs.get("network.proxy.socks_version"));
        assertEquals("true", prefs.get("network.proxy.socks5_remote_dns"));
        assertEquals("4", prefs("socks4://a:1").get("network.proxy.socks_version"));
    }

    @Test
    public void onlyAnAddressWithAPortIsAccepted() {
        assertNotNull(ProxySetting.parse("[2001:db8::1]:3128"));
        for (String text : new String[] {"", "proxy", "proxy:", ":80", "a:0", "a:65536", "a:b",
                "https://a:443", "a\");x(\":80", "user:pass@a:80"}) {
            assertNull(text, ProxySetting.parse(text));
        }
    }
}
