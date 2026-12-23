package com.bharat.payflow.merchant.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Generates random secrets and hashes API keys. Pure functions, easy to unit test. */
public final class ApiKeyGenerator {

    public static final String KEY_PREFIX = "sk_test_";
    public static final String WEBHOOK_SECRET_PREFIX = "whsec_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private ApiKeyGenerator() {
    }

    public static String newApiKey() {
        return KEY_PREFIX + randomToken(32);
    }

    public static String newWebhookSecret() {
        return WEBHOOK_SECRET_PREFIX + randomToken(32);
    }

    public static String newId(String prefix) {
        return prefix + randomToken(12);
    }

    public static String displayPrefix(String apiKey) {
        return apiKey.substring(0, Math.min(apiKey.length(), KEY_PREFIX.length() + 4));
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private static String randomToken(int bytes) {
        byte[] buffer = new byte[bytes];
        RANDOM.nextBytes(buffer);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer);
    }
}
