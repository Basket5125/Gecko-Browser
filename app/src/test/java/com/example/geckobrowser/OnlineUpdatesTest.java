package com.example.geckobrowser;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class OnlineUpdatesTest {
    private static final String BETA = "1.0-beta-gecko162.0.2";

    @Test
    public void betaIsNewerThanTheOldEngine() {
        assertTrue(OnlineUpdates.isNewer("v1.0-beta", "0.8.0-gecko118.0.20231009140911"));
        assertFalse(OnlineUpdates.isNewer("v0.8.0", BETA));
        assertFalse(OnlineUpdates.isNewer("v0.10.0", BETA));
    }

    @Test
    public void releaseIsNewerThanItsBetas() {
        assertTrue(OnlineUpdates.isNewer("v1.0", BETA));
        assertTrue(OnlineUpdates.isNewer("v1.0.0", BETA));
        assertTrue(OnlineUpdates.isNewer("v1.0-beta2", BETA));
        assertTrue(OnlineUpdates.isNewer("v1.0", "1.0-beta2-gecko163.0"));
        assertFalse(OnlineUpdates.isNewer("v1.0-beta", BETA));
        assertFalse(OnlineUpdates.isNewer("v1.0-beta2", "1.0-gecko163.0"));
        assertFalse(OnlineUpdates.isNewer("v1.0", "1.0-gecko163.0"));
    }

    @Test
    public void otherTagsAreNotReleases() {
        assertFalse(OnlineUpdates.isNewer("nightly", BETA));
    }
}
