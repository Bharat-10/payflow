package com.bharat.payflow.webhook.delivery;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, Long> {

    boolean existsByEventId(String eventId);

    /** Grab due deliveries. SKIP LOCKED lets several webhook-service instances share the work safely. */
    @Query(value = """
            SELECT * FROM webhook_deliveries
            WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY next_attempt_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<WebhookDelivery> lockDue(@Param("now") Instant now, @Param("limit") int limit);

    List<WebhookDelivery> findByMerchantIdOrderByCreatedAtDesc(String merchantId, Pageable pageable);

    List<WebhookDelivery> findByMerchantIdAndStatusOrderByCreatedAtDesc(String merchantId, DeliveryStatus status,
                                                                          Pageable pageable);

    Optional<WebhookDelivery> findByIdAndMerchantId(Long id, String merchantId);

    long countByStatus(DeliveryStatus status);
}
