package com.bharat.payflow.merchant.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyGeneratorTest {

    @Test
    void apiKey_hasTestPrefix_andEnoughRandomness() {
        String key = ApiKeyGenerator.newApiKey();
        assertThat(key).startsWith("sk_test_");
        assertThat(key.length()).isGreaterThan(40);
    }

    @Test
    void apiKeys_areUnique() {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            keys.add(ApiKeyGenerator.newApiKey());
        }
        assertThat(keys).hasSize(10_000);
    }

    @Test
    void hash_isStableHex_andNeverTheRawKey() {
        String key = ApiKeyGenerator.newApiKey();
        String hash = ApiKeyGenerator.sha256Hex(key);
        assertThat(hash).hasSize(64).matches("[0-9a-f]+");
        assertThat(ApiKeyGenerator.sha256Hex(key)).isEqualTo(hash);
        assertThat(hash).doesNotContain(key);
    }

    @Test
    void displayPrefix_showsOnlyTheStart() {
        String key = "sk_test_ABCDEFGHIJKLMNOP";
        assertThat(ApiKeyGenerator.displayPrefix(key)).isEqualTo("sk_test_ABCD");
    }
}
