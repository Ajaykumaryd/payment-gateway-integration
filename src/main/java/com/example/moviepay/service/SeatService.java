package com.example.moviepay.service;

import com.example.moviepay.entity.SeatStatus;
import com.example.moviepay.entity.ShowSeat;
import com.example.moviepay.exception.BusinessException;
import com.example.moviepay.repository.ShowSeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SeatService {

    private final ShowSeatRepository seatRepository;

    /** Row-locks the seats and fails if any of them is already LOCKED/BOOKED by someone else. */
    public List<ShowSeat> lockAvailableSeats(Long showId, List<Long> seatIds) {
        List<ShowSeat> seats = seatRepository.lockSeats(showId, seatIds);
        if (seats.size() != seatIds.size()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Some seats do not exist for this show");
        }
        List<String> taken = seats.stream()
                .filter(s -> s.getStatus() != SeatStatus.AVAILABLE)
                .map(ShowSeat::getSeatNumber)
                .toList();
        if (!taken.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "Seats already taken: " + taken);
        }
        return seats;
    }

    public void hold(List<ShowSeat> seats, Long bookingId) {
        seats.forEach(s -> {
            s.setStatus(SeatStatus.LOCKED);
            s.setBookingId(bookingId);
        });
    }

    public void markBooked(Long bookingId) {
        seatRepository.findByBookingId(bookingId).forEach(s -> s.setStatus(SeatStatus.BOOKED));
    }

    public void release(Long bookingId) {
        seatRepository.findByBookingId(bookingId).forEach(s -> {
            s.setStatus(SeatStatus.AVAILABLE);
            s.setBookingId(null);
        });
    }
}
