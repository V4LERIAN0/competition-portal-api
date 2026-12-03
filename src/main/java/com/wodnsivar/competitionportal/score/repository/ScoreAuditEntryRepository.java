package com.wodnsivar.competitionportal.score.repository;

import com.wodnsivar.competitionportal.score.entity.ScoreAuditEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ScoreAuditEntryRepository extends JpaRepository<ScoreAuditEntry, Long> {
    @org.springframework.data.jpa.repository.Query("select coalesce(max(a.id), 0) from ScoreAuditEntry a where a.score.id = :id")
    long revision(@org.springframework.data.repository.query.Param("id") Long id);

    List<ScoreAuditEntry> findByScoreIdOrderByOccurredAtAscIdAsc(Long scoreId);
}
