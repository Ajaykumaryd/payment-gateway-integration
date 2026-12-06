package com.example.moviepay.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One seat for one show. Its status is the "inventory" that payment protects:
 * AVAILABLE -> LOCKED (user is paying) -> BOOKED (payment captured)
 *                  \-> AVAILABLE (payment never came / user cancelled)
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
public class ShowSeat {

    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Show show;

    private String seatNumber;

    private long pricePaise;

    @Enumerated(EnumType.STRING)
    private SeatStatus status = SeatStatus.AVAILABLE;

    /** Booking currently holding (LOCKED) or owning (BOOKED) this seat. */
    private Long bookingId;
}
