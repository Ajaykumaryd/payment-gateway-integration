package com.example.moviepay.controller;

import com.example.moviepay.repository.ShowSeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ShowController {

    private final ShowSeatRepository seatRepository;

    public record SeatView(Long seatId, String seatNumber, long pricePaise, String status, Long bookingId) {
    }

    @GetMapping("/api/shows/{showId}/seats")
    @Transactional(readOnly = true)
    public List<SeatView> seats(@PathVariable Long showId) {
        return seatRepository.findByShowIdOrderById(showId).stream()
                .map(s -> new SeatView(s.getId(), s.getSeatNumber(), s.getPricePaise(), s.getStatus().name(), s.getBookingId()))
                .toList();
    }
}
