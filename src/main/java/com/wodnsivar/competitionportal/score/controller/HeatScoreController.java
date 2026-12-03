package com.wodnsivar.competitionportal.score.controller;

import com.wodnsivar.competitionportal.score.dto.ScoreResponse;
import com.wodnsivar.competitionportal.score.service.HeatScoreService;
import com.wodnsivar.competitionportal.score.service.HeatScoreService.*;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(
    "/api/admin/competitions/{competitionId}/events/{eventId}/categories/{categoryId}/heats/{heatId}/scores")
@RequiredArgsConstructor
public class HeatScoreController {
  private final HeatScoreService scores;

  @PutMapping
  public List<ScoreResponse> save(
      @PathVariable long competitionId,
      @PathVariable long eventId,
      @PathVariable long categoryId,
      @PathVariable long heatId,
      @Valid @RequestBody SaveRequest request) {
    return scores.save(competitionId, eventId, categoryId, heatId, request);
  }

  @PostMapping("/publish")
  public Publication publish(
      @PathVariable long competitionId,
      @PathVariable long eventId,
      @PathVariable long categoryId,
      @PathVariable long heatId,
      @Valid @RequestBody PublishRequest request) {
    return scores.publish(competitionId, eventId, categoryId, heatId, request);
  }
}
