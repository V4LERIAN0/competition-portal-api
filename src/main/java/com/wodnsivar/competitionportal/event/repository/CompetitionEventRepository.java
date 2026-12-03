package com.wodnsivar.competitionportal.event.repository;

import com.wodnsivar.competitionportal.event.entity.CompetitionEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CompetitionEventRepository extends JpaRepository<CompetitionEvent, Long> {

    // Serialize generation, membership edits and scoring on the same WOD.
    // Subqueries obtain the parent lock before reading a potentially stale score/assignment.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CompetitionEvent e where e.id = :id")
    Optional<CompetitionEvent> lockEvent(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CompetitionEvent e where e.id = (select h.event.id from CompetitionHeat h where h.id = :id)")
    Optional<CompetitionEvent> lockByHeat(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CompetitionEvent e where e.id = (select a.heat.event.id from CompetitionHeatAthlete a where a.id = :id)")
    Optional<CompetitionEvent> lockByAssignment(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CompetitionEvent e where e.id = (select a.heat.event.id from CompetitionJudgeAssignment a where a.id = :id)")
    Optional<CompetitionEvent> lockByJudgeAssignment(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CompetitionEvent e where e.id = (select s.event.id from CompetitionScore s where s.id = :id)")
    Optional<CompetitionEvent> lockByScore(@Param("id") Long id);

    List<CompetitionEvent> findByCompetitionIdOrderByDisplayOrderAscEventCodeAsc(Long competitionId);

    List<CompetitionEvent> findByCompetitionIdAndPublicVisibleTrueOrderByDisplayOrderAscEventCodeAsc(Long competitionId);

    Optional<CompetitionEvent> findByCompetitionIdAndEventCodeIgnoreCase(Long competitionId, String eventCode);

    boolean existsByCompetitionIdAndEventCodeIgnoreCase(Long competitionId, String eventCode);
}