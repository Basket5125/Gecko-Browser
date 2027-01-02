package com.example.geckobrowser;

import java.util.Map;

/** The proxy from Settings: "host:port", "http://host:port", "socks4://…" or "socks5://…". */
final class ProxySetting {
    /** Engine prefs of the proxy. */
    static final String[] PREFS = {
            "network.proxy.type", "network.proxy.http", "network.proxy.http_port",
            "network.proxy.ssl", "network.proxy.ssl_port", "network.proxy.socks",
            "network.proxy.socks_port", "network.proxy.socks_version",
            "network.proxy.socks5_remote_dns", "network.proxy.socks_remote_dns",
            "media.peerconnection.ice.proxy_only_if_behind_proxy"
    };

    /** 0 for an HTTP proxy, otherwise the version of SOCKS. */
    final int socks;
    final String host;
    final int port;

    private ProxySetting(int socks, String host, int port) {
        this.socks = socks;
        this.host = host;
        this.port = port;
    }

    /** Returns null when the text is not the address of a proxy. */
    static ProxySetting parse(String text) {
        String address = text.trim().replaceFirst("/$", "");
        int socks = 0;
        int scheme = address.indexOf("://");
        if (scheme >= 0) {
            String name = address.substring(0, scheme).toLowerCase(java.util.Locale.ROOT);
            if (name.equals("socks5") || name.equals("socks5h") || name.equals("socks")) {
                socks = 5;
            } else if (name.equals("socks4") || name.equals("socks4a")) {
                socks = 4;
            } else if (!name.equals("http")) {
                return null;
            }
            address = address.substring(scheme + 3);
        }
        int colon = address.lastIndexOf(':');
        if (colon <= 0) {
            return null;
        }
        String host = address.substring(0, colon);
        // The host goes into a file of settings between quotes, so only these characters.
        if (!host.matches("[A-Za-z0-9._-]+") && !host.matches("\\[[0-9A-Fa-f:.]+\\]")) {
            return null;
        }
        if (!address.substring(colon + 1).matches("[0-9]{1,5}")) {
            return null;
        }
        int port = Integer.parseInt(address.substring(colon + 1));
        return port < 1 || port > 65535 ? null
                : new ProxySetting(socks, host.replace("[", "").replace("]", ""), port);
    }

    void putPrefs(Map<String, String> prefs) {
        String name = "\"" + host + "\"";
        String number = String.valueOf(port);
        prefs.put("network.proxy.type", "1");
        if (socks == 0) {
            prefs.put("network.proxy.http", name);
            prefs.put("network.proxy.http_port", number);
            prefs.put("network.proxy.ssl", name);
            prefs.put("network.proxy.ssl_port", number);
        } else {
            prefs.put("network.proxy.socks", name);
            prefs.put("network.proxy.socks_port", number);
            prefs.put("network.proxy.socks_version", String.valueOf(socks));
            // The proxy looks up names; otherwise the network still sees which sites are opened.
            prefs.put("network.proxy.socks5_remote_dns", "true");
            prefs.put("network.proxy.socks_remote_dns", "true");
        }
        // Calls in pages (WebRTC) must not go around the proxy.
        prefs.put("media.peerconnection.ice.proxy_only_if_behind_proxy", "true");
    }
}
