package com.bharat.payflow.payment.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, String> {

    Optional<Refund> findByIdAndMerchantId(String id, String merchantId);

    List<Refund> findByPaymentIdOrderByCreatedAtAsc(String paymentId);

    List<Refund> findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(RefundStatus status, Instant before);
}
