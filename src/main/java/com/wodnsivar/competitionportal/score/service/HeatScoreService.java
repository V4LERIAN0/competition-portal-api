package com.wodnsivar.competitionportal.score.service;

import com.wodnsivar.competitionportal.athlete.entity.CompetitionAthlete;
import com.wodnsivar.competitionportal.common.exception.*;
import com.wodnsivar.competitionportal.enums.*;
import com.wodnsivar.competitionportal.event.repository.CompetitionEventRepository;
import com.wodnsivar.competitionportal.heat.repository.CompetitionHeatRepository;
import com.wodnsivar.competitionportal.score.dto.*;
import com.wodnsivar.competitionportal.score.entity.CompetitionScore;
import com.wodnsivar.competitionportal.score.repository.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class HeatScoreService {
  public record Edit(
      @NotNull Long athleteId, Long revision, @NotNull @Valid ScoreEntryRequest score) {}

  public record SaveRequest(@NotEmpty List<@NotNull @Valid Edit> rows) {}

  public record Reviewed(@NotNull Long athleteId, Long revision) {}

  public record PublishRequest(@NotEmpty List<@NotNull @Valid Reviewed> rows) {}

  public record Publication(int published, int unentered) {}

  private final CompetitionEventRepository events;
  private final CompetitionHeatRepository heats;
  private final CompetitionScoreRepository scores;
  private final ScoreAuditEntryRepository audits;
  private final ScoreService lifecycle;

  public List<ScoreResponse> save(
      long competition, long event, long category, long heat, SaveRequest request) {
    var members = members(competition, event, category, heat);
    var saved = new ArrayList<ScoreResponse>();
    var seen = new HashSet<Long>();
    for (Edit edit : request.rows()) {
      CompetitionAthlete athlete = member(members, seen, edit.athleteId());
      var existing = scores.findByEventIdAndAthleteId(event, athlete.getId()).orElse(null);
      requireRevision(athlete, existing, edit.revision());
      try {
        saved.add(lifecycle.adminUpsert(event, athlete.getId(), edit.score()));
      } catch (BadRequestException e) {
        throw new BadRequestException(athlete.getFullName() + " — " + e.getMessage());
      }
    }
    return saved;
  }

  public Publication publish(
      long competition, long event, long category, long heat, PublishRequest request) {
    var members = members(competition, event, category, heat);
    var seen = new HashSet<Long>();
    var prepared = new ArrayList<CompetitionScore>();
    int unentered = 0;
    for (Reviewed row : request.rows()) {
      var athlete = member(members, seen, row.athleteId());
      var score = scores.findByEventIdAndAthleteId(event, row.athleteId()).orElse(null);
      // A completed retry has no transitions or audit writes. A previously blank row
      // acquiring a score is always a new batch and requires a fresh review.
      if (score != null
          && row.revision() != null
          && (score.getStatus() == ScoreStatus.PUBLISHED
              || score.getStatus() == ScoreStatus.LOCKED)) continue;
      requireRevision(athlete, score, row.revision());
      if (score == null) {
        unentered++;
        continue;
      }
      if (score.getStatus() == ScoreStatus.REJECTED)
        throw new ConflictException(athlete.getFullName() + " — corrige el resultado rechazado.");
      try {
        lifecycle.ensurePublishable(score);
      } catch (BadRequestException e) {
        throw new BadRequestException(athlete.getFullName() + " — " + e.getMessage());
      }
      prepared.add(score);
    }
    if (!seen.equals(members.keySet()))
      throw new ConflictException("La composición del heat cambió. Actualiza y revisa.");
    for (var score : prepared) {
      if (score.getStatus() != ScoreStatus.VALIDATED) lifecycle.validate(score.getId());
      lifecycle.publish(score.getId());
    }
    return new Publication(prepared.size(), unentered);
  }

  private void requireRevision(CompetitionAthlete athlete, CompetitionScore score, Long expected) {
    Long actual = score == null ? null : audits.revision(score.getId());
    if (!Objects.equals(actual, expected))
      throw new ConflictException(
          athlete.getFullName() + " — cambió el resultado guardado. Actualiza y revisa.");
  }

  private CompetitionAthlete member(
      Map<Long, CompetitionAthlete> members, Set<Long> seen, Long athlete) {
    if (!seen.add(athlete) || !members.containsKey(athlete))
      throw new BadRequestException("Atleta repetido o ajeno al heat seleccionado: " + athlete);
    return members.get(athlete);
  }

  private Map<Long, CompetitionAthlete> members(
      long competition, long event, long category, long heatId) {
    var wod =
        events
            .lockEvent(event)
            .orElseThrow(() -> new ResourceNotFoundException("WOD inexistente."));
    var heat =
        heats
            .findById(heatId)
            .orElseThrow(() -> new ResourceNotFoundException("Heat inexistente."));
    if (wod.getCompetition().getId() != competition
        || heat.getEvent().getId() != event
        || heat.getCompetition().getId() != competition
        || heat.getStatus() == HeatStatus.CANCELLED)
      throw new BadRequestException("El heat no pertenece al WOD y competencia seleccionados.");
    Map<Long, CompetitionAthlete> members = new LinkedHashMap<>();
    for (var assignment : heat.getAssignments()) {
      var athlete = assignment.getAthlete();
      if (athlete.getCategory().getId() != category
          || athlete.getCompetition().getId() != competition)
        throw new BadRequestException("El heat no corresponde a esta división.");
      members.put(athlete.getId(), athlete);
    }
    return members;
  }
}
