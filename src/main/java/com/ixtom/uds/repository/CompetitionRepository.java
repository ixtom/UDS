package com.ixtom.uds.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.ixtom.uds.model.Competition;

public interface CompetitionRepository extends JpaRepository<Competition, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Competition c WHERE c.id = :id")
    Optional<Competition> findForUpdate(Long id);

    public List<Competition> findByParticipantsDuelistOwnerId(Long ownerId);

    @Query("SELECT c FROM Competition c ORDER BY COALESCE(c.actualStart, c.scheduleStart) DESC NULLS LAST, c.id DESC")
    List<Competition> findAllByStartDateDescending();
}
