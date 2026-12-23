package com.bharat.payflow.webhook.web;

import com.bharat.payflow.webhook.delivery.DeliveryStatus;
import com.bharat.payflow.webhook.delivery.MerchantDirectory;
import com.bharat.payflow.webhook.delivery.WebhookDelivery;
import com.bharat.payflow.webhook.delivery.WebhookDeliveryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class WebhookController {

    public record DeliveryView(Long id, String eventId, String eventType, String status, int attempts,
                               Integer lastStatusCode, String lastError, Instant nextAttemptAt, Instant createdAt,
                               Instant deliveredAt) {
        static DeliveryView from(WebhookDelivery d) {
            return new DeliveryView(d.getId(), d.getEventId(), d.getEventType(), d.getStatus().name(), d.getAttempts(),
                    d.getLastStatusCode(), d.getLastError(), d.getNextAttemptAt(), d.getCreatedAt(), d.getDeliveredAt());
        }
    }

    private final WebhookDeliveryRepository deliveries;
    private final MerchantDirectory merchants;

    @GetMapping("/v1/webhook-deliveries")
    public List<DeliveryView> list(@RequestHeader(value = "Authorization", required = false) String auth,
                                   @RequestParam(required = false) DeliveryStatus status) {
        String merchantId = authenticate(auth);
        PageRequest page = PageRequest.of(0, 50);
        List<WebhookDelivery> result = status == null
                ? deliveries.findByMerchantIdOrderByCreatedAtDesc(merchantId, page)
                : deliveries.findByMerchantIdAndStatusOrderByCreatedAtDesc(merchantId, status, page);
        return result.stream().map(DeliveryView::from).toList();
    }

    /** Manually re-send a DEAD (or any) delivery, e.g. after the merchant fixed their server. */
    @PostMapping("/v1/webhook-deliveries/{id}/replay")
    @Transactional
    public ResponseEntity<DeliveryView> replay(@RequestHeader(value = "Authorization", required = false) String auth,
                                               @PathVariable Long id) {
        String merchantId = authenticate(auth);
        WebhookDelivery d = deliveries.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such delivery"));
        d.replay();
        return ResponseEntity.accepted().body(DeliveryView.from(deliveries.save(d)));
    }

    /** Internal dashboard numbers (used by the demo script and load tests). */
    @GetMapping("/internal/webhook-stats")
    public Map<String, Long> stats() {
        return Map.of(
                "pending", deliveries.countByStatus(DeliveryStatus.PENDING),
                "delivered", deliveries.countByStatus(DeliveryStatus.DELIVERED),
                "dead", deliveries.countByStatus(DeliveryStatus.DEAD),
                "skipped", deliveries.countByStatus(DeliveryStatus.SKIPPED));
    }

    private String authenticate(String header) {
        String key = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        return merchants.verifyApiKey(key)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing or invalid API key"));
    }
}
