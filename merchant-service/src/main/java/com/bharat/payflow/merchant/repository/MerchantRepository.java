package com.bharat.payflow.merchant.repository;

import com.bharat.payflow.merchant.entity.Merchant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MerchantRepository extends JpaRepository<Merchant, String> {
    boolean existsByEmail(String email);
}
