package com.bharat.payflow.payment.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, String> {

    Optional<Payment> findByIdAndMerchantId(String id, String merchantId);

    List<Payment> findTop50ByMerchantIdOrderByCreatedAtDesc(String merchantId);

    List<Payment> findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(PaymentStatus status, Instant before);
}
