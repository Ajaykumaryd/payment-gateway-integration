package com.example.moviepay.service;

import com.example.moviepay.config.PaymentProperties;
import com.example.moviepay.dto.BookingView;
import com.example.moviepay.dto.CheckoutResponse;
import com.example.moviepay.dto.CreateBookingRequest;
import com.example.moviepay.entity.Booking;
import com.example.moviepay.entity.BookingStatus;
import com.example.moviepay.entity.Payment;
import com.example.moviepay.entity.PaymentStatus;
import com.example.moviepay.entity.RefundReason;
import com.example.moviepay.entity.ShowSeat;
import com.example.moviepay.exception.BusinessException;
import com.example.moviepay.gateway.PaymentGatewayClient;
import com.example.moviepay.repository.BookingRepository;
import com.example.moviepay.repository.PaymentRepository;
import com.example.moviepay.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingService {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final SeatService seatService;
    private final RefundService refundService;
    private final PaymentGatewayClient gateway;
    private final PaymentProperties props;

    @Value("${booking.seat-lock-seconds}")
    private long seatLockSeconds;

    /**
     * STEP 1 of the payment flow: lock seats + create Razorpay order.
     * One transaction: if Razorpay is down, everything rolls back and seats stay AVAILABLE.
     */
    @Transactional
    public CheckoutResponse createBooking(CreateBookingRequest request, String idempotencyKey) {
        // Scenario: double click / client retry -> same Idempotency-Key -> return the same order, no second booking.
        var existing = bookingRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            log.info("Idempotent replay for key {}, returning booking {}", idempotencyKey, existing.get().getId());
            return toCheckout(existing.get(), paymentRepository.findByBookingId(existing.get().getId()).orElseThrow());
        }

        List<Long> seatIds = request.seatIds().stream().distinct().toList();
        // Scenario: two users pick the same seat -> row lock serializes them, the second gets 409.
        List<ShowSeat> seats = seatService.lockAvailableSeats(request.showId(), seatIds);

        // Amount is computed on the server from DB prices - never trust an amount sent by the client.
        long amount = seats.stream().mapToLong(ShowSeat::getPricePaise).sum();

        Booking booking = new Booking();
        booking.setUserId(request.userId());
        booking.setShow(seats.get(0).getShow());
        booking.setSeats(seats);
        booking.setAmountPaise(amount);
        booking.setStatus(BookingStatus.PENDING_PAYMENT);
        booking.setExpiresAt(Instant.now().plusSeconds(seatLockSeconds));
        booking.setIdempotencyKey(idempotencyKey);
        bookingRepository.save(booking);

        seatService.hold(seats, booking.getId());

        String orderId = gateway.createOrder("booking_" + booking.getId(), amount, props.currency());

        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setRazorpayOrderId(orderId);
        payment.setAmountPaise(amount);
        payment.setCurrency(props.currency());
        payment.setStatus(PaymentStatus.CREATED);
        paymentRepository.save(payment);

        log.info("Booking {} created, seats held until {}, order {}", booking.getId(), booking.getExpiresAt(), orderId);
        return toCheckout(booking, payment);
    }

    /**
     * Scenario: user cancels.
     *  - Not paid yet  -> just release seats. If money arrives later it is auto-refunded as LATE_PAYMENT.
     *  - Already paid  -> release seats and refund.
     */
    @Transactional
    public BookingView cancel(Long bookingId) {
        Payment payment = paymentRepository.lockByBookingId(bookingId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Booking not found"));
        Booking booking = payment.getBooking();

        switch (booking.getStatus()) {
            case PENDING_PAYMENT -> {
                booking.setStatus(BookingStatus.CANCELLED);
                seatService.release(bookingId);
                payment.setStatus(PaymentStatus.EXPIRED);
            }
            case CONFIRMED -> {
                booking.setStatus(BookingStatus.CANCELLED);
                seatService.release(bookingId);
                refundService.initiate(payment, payment.getRazorpayPaymentId(), payment.getAmountPaise(),
                        RefundReason.USER_CANCELLED);
            }
            default -> throw new BusinessException(HttpStatus.CONFLICT,
                    "Booking cannot be cancelled in status " + booking.getStatus());
        }
        log.info("Booking {} cancelled", bookingId);
        return view(booking, payment);
    }

    @Transactional(readOnly = true)
    public BookingView get(Long bookingId) {
        Payment payment = paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Booking not found"));
        return view(payment.getBooking(), payment);
    }

    private CheckoutResponse toCheckout(Booking booking, Payment payment) {
        return new CheckoutResponse(booking.getId(), payment.getRazorpayOrderId(), props.razorpay().keyId(),
                booking.getAmountPaise(), payment.getCurrency(), booking.getExpiresAt());
    }

    private BookingView view(Booking booking, Payment payment) {
        var refunds = refundRepository.findByPaymentId(payment.getId()).stream()
                .map(r -> new BookingView.RefundView(r.getRazorpayRefundId(), r.getRazorpayPaymentId(),
                        r.getAmountPaise(), r.getStatus().name(), r.getReason().name()))
                .toList();
        return new BookingView(booking.getId(), booking.getStatus(),
                booking.getSeats().stream().map(ShowSeat::getSeatNumber).toList(),
                booking.getAmountPaise(), booking.getExpiresAt(),
                payment.getRazorpayOrderId(), payment.getRazorpayPaymentId(), payment.getStatus(),
                payment.getFailedAttempts(), payment.getLastFailureReason(), refunds);
    }
}
