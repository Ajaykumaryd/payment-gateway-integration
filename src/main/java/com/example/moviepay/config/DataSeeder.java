package com.example.moviepay.config;

import com.example.moviepay.entity.Show;
import com.example.moviepay.entity.ShowSeat;
import com.example.moviepay.repository.ShowRepository;
import com.example.moviepay.repository.ShowSeatRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final ShowRepository showRepository;
    private final ShowSeatRepository seatRepository;

    @Override
    public void run(String... args) {
        Show show = new Show();
        show.setMovieName("Inception");
        show.setScreen("Screen 1");
        show.setStartTime(LocalDateTime.now().plusDays(1));
        showRepository.save(show);

        for (String row : new String[]{"A", "B"}) {
            for (int i = 1; i <= 5; i++) {
                ShowSeat seat = new ShowSeat();
                seat.setShow(show);
                seat.setSeatNumber(row + i);
                seat.setPricePaise(25_000); // Rs 250.00
                seatRepository.save(seat);
            }
        }
        log.info("Seeded show id={} '{}' with 10 seats at Rs 250", show.getId(), show.getMovieName());
    }
}
