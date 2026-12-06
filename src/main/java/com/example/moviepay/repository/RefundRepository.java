package com.example.moviepay.repository;

import com.example.moviepay.entity.Refund;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, Long> {

    Optional<Refund> findByRazorpayPaymentId(String razorpayPaymentId);

    Optional<Refund> findByRazorpayRefundId(String razorpayRefundId);

    List<Refund> findByPaymentId(Long paymentId);
}
