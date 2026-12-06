package com.example.moviepay.controller;

import com.example.moviepay.dto.VerifyPaymentRequest;
import com.example.moviepay.dto.VerifyPaymentResponse;
import com.example.moviepay.service.PaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;

    /** Called by the browser from Razorpay Checkout's success handler. */
    @PostMapping("/verify")
    public VerifyPaymentResponse verify(@Valid @RequestBody VerifyPaymentRequest request) {
        return paymentService.verifyCheckoutCallback(request);
    }
}
