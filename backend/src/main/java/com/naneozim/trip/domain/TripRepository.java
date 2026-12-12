package com.naneozim.trip.domain;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface TripRepository extends JpaRepository<Trip, Long> {

  /** trip 행을 잠근다(select … for update). 참여가 인원과 이름을 셀 때 쓴다(api.md 참여 동시성). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from Trip t where t.id = :id")
  Optional<Trip> findForUpdate(long id);
}
