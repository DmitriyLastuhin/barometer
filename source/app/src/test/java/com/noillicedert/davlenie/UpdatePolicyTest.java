package com.noillicedert.davlenie;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdatePolicyTest {
    private static final String SHA =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void newerVersionCodeIsOffered() {
        assertTrue(UpdatePolicy.isNewer(44, 43));
        assertTrue(UpdatePolicy.isNewer(1, 0));
    }

    @Test
    public void sameAndOlderVersionsAreNotOffered() {
        assertFalse(UpdatePolicy.isNewer(43, 43));
        assertFalse(UpdatePolicy.isNewer(42, 43));
        assertFalse(UpdatePolicy.isNewer(0, 43));
    }

    @Test
    public void sameShaIgnoresCaseAndOuterSpaces() {
        assertTrue(UpdatePolicy.sameSha(" " + SHA.toUpperCase() + " ", SHA));
        assertTrue(UpdatePolicy.sameSha(SHA, SHA));
    }

    @Test
    public void missingShaIsNeverEqual() {
        assertFalse(UpdatePolicy.sameSha(null, null));
        assertFalse(UpdatePolicy.sameSha("", ""));
        assertFalse(UpdatePolicy.sameSha(SHA, null));
        assertFalse(UpdatePolicy.sameSha(null, SHA));
    }

    @Test
    public void differentShaIsNotEqual() {
        assertFalse(UpdatePolicy.sameSha(SHA, SHA.replace('0', '1')));
    }

    @Test
    public void onlyFullHexSha256IsValid() {
        assertTrue(UpdatePolicy.validSha256(SHA));
        assertTrue(UpdatePolicy.validSha256(SHA.toUpperCase()));
        assertFalse(UpdatePolicy.validSha256(null));
        assertFalse(UpdatePolicy.validSha256(""));
        assertFalse(UpdatePolicy.validSha256(SHA.substring(1)));
        assertFalse(UpdatePolicy.validSha256(SHA + "0"));
        assertFalse(UpdatePolicy.validSha256(SHA.substring(0, 63) + "g"));
        assertFalse(UpdatePolicy.validSha256(SHA.substring(0, 63) + " "));
        assertFalse(UpdatePolicy.validSha256(SHA.substring(0, 63) + "\uFF10"));
    }

    @Test
    public void sameDownloadedApkIsNotRepeatedWithinThreeDays() {
        assertTrue(UpdatePolicy.shouldSuppressAutomatic(SHA, SHA, NOW - 1L, NOW));
        assertTrue(UpdatePolicy.shouldSuppressAutomatic(SHA, SHA.toUpperCase(),
                NOW - UpdatePolicy.RETRY_MS + 1L, NOW));
    }

    @Test
    public void retryWindowEndsAfterThreeDays() {
        assertFalse(UpdatePolicy.shouldSuppressAutomatic(SHA, SHA,
                NOW - UpdatePolicy.RETRY_MS, NOW));
        assertFalse(UpdatePolicy.shouldSuppressAutomatic(SHA, SHA,
                NOW - UpdatePolicy.RETRY_MS - 1L, NOW));
    }

    @Test
    public void newManifestOrMissingSnapshotIsNotSuppressed() {
        assertFalse(UpdatePolicy.shouldSuppressAutomatic(SHA, SHA.replace('0', '1'),
                NOW - 1L, NOW));
        assertFalse(UpdatePolicy.shouldSuppressAutomatic(SHA, "", 0L, NOW));
        assertFalse(UpdatePolicy.shouldSuppressAutomatic(SHA, null, NOW - 1L, NOW));
    }

    @Test
    public void timestampFromTheFutureDoesNotSuppress() {
        assertFalse(UpdatePolicy.shouldSuppressAutomatic(SHA, SHA, NOW + 1L, NOW));
    }
}
