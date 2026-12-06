package com.example.moviepay.repository;

import com.example.moviepay.entity.ShowSeat;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    /** SELECT ... FOR UPDATE - two users grabbing the same seat at the same time are serialized here. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ShowSeat s where s.show.id = :showId and s.id in :seatIds order by s.id")
    List<ShowSeat> lockSeats(Long showId, Collection<Long> seatIds);

    List<ShowSeat> findByBookingId(Long bookingId);

    List<ShowSeat> findByShowIdOrderById(Long showId);
}
