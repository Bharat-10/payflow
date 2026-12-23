package com.bharat.payflow.webhook.delivery;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignerTest {

    @Test
    void signature_isDeterministic_andVersioned() {
        String a = WebhookSigner.sign("whsec_test", 1_700_000_000L, "{\"id\":1}");
        String b = WebhookSigner.sign("whsec_test", 1_700_000_000L, "{\"id\":1}");
        assertThat(a).isEqualTo(b).startsWith("v1=").hasSize(3 + 64);
    }

    @Test
    void changingBodySecretOrTimestamp_changesSignature() {
        String base = WebhookSigner.sign("whsec_test", 1_700_000_000L, "{\"amount\":100}");
        assertThat(WebhookSigner.sign("whsec_test", 1_700_000_000L, "{\"amount\":999}")).isNotEqualTo(base);
        assertThat(WebhookSigner.sign("whsec_other", 1_700_000_000L, "{\"amount\":100}")).isNotEqualTo(base);
        assertThat(WebhookSigner.sign("whsec_test", 1_700_000_001L, "{\"amount\":100}")).isNotEqualTo(base);
    }

    @Test
    void matchesKnownHmacValue() {
        // Independently computed: HMAC-SHA256(key="secret", msg="0.hello")
        assertThat(WebhookSigner.sign("secret", 0L, "hello"))
                .isEqualTo("v1=93b5685ab7562560dac8b0759091563f8b626755aae5b3bfaf632ff66a5970fc");
    }
}
