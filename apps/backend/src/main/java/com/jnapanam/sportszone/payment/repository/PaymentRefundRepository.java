package com.jnapanam.sportszone.payment.repository;

import com.jnapanam.sportszone.payment.model.PaymentRefund;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, UUID> {
    List<PaymentRefund> findByPaymentOrderId(UUID id);
    Optional<PaymentRefund> findByProviderRefundId(String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PaymentRefund r where r.providerRefundId = :id")
    Optional<PaymentRefund> findLockedByProviderRefundId(@Param("id") String id);
}
