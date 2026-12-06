package com.example.moviepay.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Every processed webhook is stored. Razorpay retries webhooks (at-least-once delivery),
 * so the unique eventId lets us drop exact duplicates.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
public class WebhookEvent {

    @Id
    @GeneratedValue
    private Long id;

    /** Value of the X-Razorpay-Event-Id header. */
    @Column(unique = true, nullable = false)
    private String eventId;

    private String eventType;

    @Lob
    private String payload;

    private Instant processedAt = Instant.now();

    public WebhookEvent(String eventId, String eventType, String payload) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.payload = payload;
    }
}
