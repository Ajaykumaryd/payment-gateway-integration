package com.example.moviepay.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateBookingRequest(
        @NotBlank String userId,
        @NotNull Long showId,
        @NotEmpty List<Long> seatIds) {
}
