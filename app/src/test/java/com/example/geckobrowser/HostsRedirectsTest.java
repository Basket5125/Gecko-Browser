package com.example.geckobrowser;

import static org.junit.Assert.assertEquals;

import java.io.StringReader;
import org.junit.Test;

public class HostsRedirectsTest {
    private static String names(String hosts) throws Exception {
        return HostsRedirects.names(new StringReader(hosts));
    }

    @Test
    public void takesRedirectedNamesOnce() throws Exception {
        assertEquals("www.google.com,www.youtube.com", names("127.0.0.1\t localhost\n# x\n"
                + "127.80.0.3 www.google.com\n127.80.0.3 www.google.com.\n"
                + "127.80.0.7\tWWW.youtube.com # note\n"));
    }

    @Test
    public void leavesOutBlockedAndUnsafeNames() throws Exception {
        assertEquals("", names("127.0.0.1 ads.example.com\n0.0.0.0 ads.example.com\n"
                + "127.80.0.1 *\n127.80.0.1 a\",b.com\n127.80.0.1 localhost\n192.168.0.5 nas.home\n"));
    }
}
