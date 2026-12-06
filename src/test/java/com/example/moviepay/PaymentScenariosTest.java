package com.example.moviepay;

import com.example.moviepay.controller.SimulatorController;
import com.example.moviepay.dto.BookingView;
import com.example.moviepay.dto.CheckoutResponse;
import com.example.moviepay.dto.CreateBookingRequest;
import com.example.moviepay.entity.Booking;
import com.example.moviepay.entity.BookingStatus;
import com.example.moviepay.entity.PaymentStatus;
import com.example.moviepay.entity.SeatStatus;
import com.example.moviepay.entity.ShowSeat;
import com.example.moviepay.exception.BusinessException;
import com.example.moviepay.repository.BookingRepository;
import com.example.moviepay.repository.ShowRepository;
import com.example.moviepay.repository.ShowSeatRepository;
import com.example.moviepay.scheduler.BookingExpiryReconciler;
import com.example.moviepay.service.BookingService;
import com.example.moviepay.service.WebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every payment scenario from the README, executed end to end against the fake gateway. */
@SpringBootTest(properties = "booking.reconcile-interval-ms=3600000")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class PaymentScenariosTest {

    @Autowired BookingService bookingService;
    @Autowired SimulatorController razorpay;
    @Autowired WebhookService webhookService;
    @Autowired BookingExpiryReconciler reconciler;
    @Autowired BookingRepository bookingRepository;
    @Autowired ShowSeatRepository seatRepository;
    @Autowired ShowRepository showRepository;

    Long showId;
    List<Long> seatIds;

    @BeforeEach
    void loadSeats() {
        showId = showRepository.findAll().get(0).getId();
        seatIds = seatRepository.findByShowIdOrderById(showId).stream().map(ShowSeat::getId).toList();
    }

    @Test
    void happyPath_callbackAndWebhookBothArrive_confirmedOnce() {
        CheckoutResponse c = book("user-1", seatIds.get(0), seatIds.get(1));

        Map<String, Object> r = razorpay.pay(c.razorpayOrderId(), "success", true, true, false, null);

        BookingView v = bookingService.get(c.bookingId());
        assertThat(v.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(v.paymentStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(v.razorpayPaymentId()).isEqualTo(r.get("razorpayPaymentId"));
        assertThat(seatStatus(seatIds.get(0))).isEqualTo(SeatStatus.BOOKED);
        assertThat(v.refunds()).isEmpty();
    }

    @Test
    void userClosesBrowser_webhookConfirms() {
        CheckoutResponse c = book("user-1", seatIds.get(0));

        razorpay.pay(c.razorpayOrderId(), "success", false, true, false, null);

        assertThat(bookingService.get(c.bookingId()).bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void browserClosedAndWebhookLost_reconcilerConfirmsAtExpiry() {
        CheckoutResponse c = book("user-1", seatIds.get(0));
        razorpay.pay(c.razorpayOrderId(), "success", false, false, false, null);
        assertThat(bookingService.get(c.bookingId()).bookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);

        expireNow(c.bookingId());
        reconciler.run();

        assertThat(bookingService.get(c.bookingId()).bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void forgedCallbackSignature_rejected() {
        CheckoutResponse c = book("user-1", seatIds.get(0));

        Map<String, Object> r = razorpay.pay(c.razorpayOrderId(), "success", true, false, true, null);

        assertThat(r.get("browserCallback").toString()).startsWith("REJECTED (400)");
        assertThat(bookingService.get(c.bookingId()).bookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
    }

    @Test
    void forgedWebhookSignature_rejected() {
        String body = "{\"event\":\"payment.captured\"}";
        assertThatThrownBy(() -> webhookService.handle(body, "bad-signature", "evt_1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Invalid webhook signature");
    }

    @Test
    void paymentFails_userRetries_thenSucceeds() {
        CheckoutResponse c = book("user-1", seatIds.get(0));

        razorpay.pay(c.razorpayOrderId(), "failure", false, true, false, null);
        BookingView afterFailure = bookingService.get(c.bookingId());
        assertThat(afterFailure.bookingStatus()).isEqualTo(BookingStatus.PENDING_PAYMENT);
        assertThat(afterFailure.paymentStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(afterFailure.failedPaymentAttempts()).isEqualTo(1);

        razorpay.pay(c.razorpayOrderId(), "success", true, true, false, null);
        assertThat(bookingService.get(c.bookingId()).bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void neverPaid_bookingExpires_seatsReleasedForOthers() {
        CheckoutResponse c = book("user-1", seatIds.get(0));

        expireNow(c.bookingId());
        reconciler.run();

        BookingView v = bookingService.get(c.bookingId());
        assertThat(v.bookingStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(v.paymentStatus()).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(seatStatus(seatIds.get(0))).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(book("user-2", seatIds.get(0)).bookingId()).isNotNull();
    }

    @Test
    void paymentArrivesAfterExpiry_autoRefunded() {
        CheckoutResponse c = book("user-1", seatIds.get(0));
        expireNow(c.bookingId());
        reconciler.run();

        razorpay.pay(c.razorpayOrderId(), "success", true, true, false, null);

        BookingView v = bookingService.get(c.bookingId());
        assertThat(v.bookingStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(v.paymentStatus()).isEqualTo(PaymentStatus.REFUND_INITIATED);
        assertThat(v.refunds()).singleElement().satisfies(rf -> assertThat(rf.reason()).isEqualTo("LATE_PAYMENT"));

        razorpay.refund(v.refunds().get(0).razorpayRefundId(), "processed");
        assertThat(bookingService.get(c.bookingId()).paymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void sameWebhookDeliveredTwice_secondIgnored() {
        CheckoutResponse c = book("user-1", seatIds.get(0));
        Map<String, Object> r = razorpay.pay(c.razorpayOrderId(), "success", false, true, false, null);
        String eventId = (String) ((Map<?, ?>) r.get("webhook")).get("eventId");

        Map<String, Object> resend = razorpay.resend(eventId);

        assertThat(resend.get("result")).isEqualTo(WebhookService.Result.DUPLICATE_IGNORED);
        assertThat(bookingService.get(c.bookingId()).bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void userPaysTwiceForSameOrder_secondPaymentRefunded() {
        CheckoutResponse c = book("user-1", seatIds.get(0));
        Map<String, Object> first = razorpay.pay(c.razorpayOrderId(), "success", true, true, false, null);
        Map<String, Object> second = razorpay.pay(c.razorpayOrderId(), "success", false, true, false, null);

        BookingView v = bookingService.get(c.bookingId());
        assertThat(v.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(v.razorpayPaymentId()).isEqualTo(first.get("razorpayPaymentId"));
        assertThat(v.refunds()).singleElement().satisfies(rf -> {
            assertThat(rf.reason()).isEqualTo("DUPLICATE_PAYMENT");
            assertThat(rf.razorpayPaymentId()).isEqualTo(second.get("razorpayPaymentId"));
        });
    }

    @Test
    void wrongAmountCaptured_notConfirmed_refunded() {
        CheckoutResponse c = book("user-1", seatIds.get(0));

        razorpay.pay(c.razorpayOrderId(), "success", false, true, false, 100L);

        BookingView v = bookingService.get(c.bookingId());
        assertThat(v.bookingStatus()).isEqualTo(BookingStatus.FAILED);
        assertThat(v.refunds()).singleElement().satisfies(rf -> assertThat(rf.reason()).isEqualTo("AMOUNT_MISMATCH"));
        assertThat(seatStatus(seatIds.get(0))).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    void twoUsersSameSeat_secondGetsConflict() {
        book("user-1", seatIds.get(0));

        assertThatThrownBy(() -> book("user-2", seatIds.get(0)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already taken");
    }

    @Test
    void doubleClickSameIdempotencyKey_sameOrderReturned() {
        String key = UUID.randomUUID().toString();
        var request = new CreateBookingRequest("user-1", showId, List.of(seatIds.get(0)));

        CheckoutResponse first = bookingService.createBooking(request, key);
        CheckoutResponse second = bookingService.createBooking(request, key);

        assertThat(second.bookingId()).isEqualTo(first.bookingId());
        assertThat(second.razorpayOrderId()).isEqualTo(first.razorpayOrderId());
    }

    @Test
    void userCancelsConfirmedBooking_refundedAndSeatsReleased() {
        CheckoutResponse c = book("user-1", seatIds.get(0));
        razorpay.pay(c.razorpayOrderId(), "success", true, true, false, null);

        BookingView v = bookingService.cancel(c.bookingId());

        assertThat(v.bookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(v.paymentStatus()).isEqualTo(PaymentStatus.REFUND_INITIATED);
        assertThat(v.refunds()).singleElement().satisfies(rf -> assertThat(rf.reason()).isEqualTo("USER_CANCELLED"));
        assertThat(seatStatus(seatIds.get(0))).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    void refundFailsAtBank_markedForManualAction() {
        CheckoutResponse c = book("user-1", seatIds.get(0));
        razorpay.pay(c.razorpayOrderId(), "success", true, true, false, null);
        BookingView v = bookingService.cancel(c.bookingId());

        razorpay.refund(v.refunds().get(0).razorpayRefundId(), "failed");

        assertThat(bookingService.get(c.bookingId()).refunds().get(0).status()).isEqualTo("FAILED");
    }

    private CheckoutResponse book(String userId, Long... seats) {
        return bookingService.createBooking(
                new CreateBookingRequest(userId, showId, List.of(seats)), UUID.randomUUID().toString());
    }

    private void expireNow(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow();
        booking.setExpiresAt(Instant.now().minusSeconds(1));
        bookingRepository.save(booking);
    }

    private SeatStatus seatStatus(Long seatId) {
        return seatRepository.findById(seatId).orElseThrow().getStatus();
    }
}
