package com.wodnsivar.competitionportal.liftmas;

import com.wodnsivar.competitionportal.event.entity.CompetitionEvent;

public final class LiftmasRules {
  public static final String SLUG = "liftmas-2026";
  public static final String LIFT = "1";
  public static final String AMRAP = "2";
  public static final int SECOND_ROUND_REPS = 52;

  private LiftmasRules() {}

  public static boolean isAmrap(CompetitionEvent event) {
    return event.getCompetition() != null
        && SLUG.equals(event.getCompetition().getSlug())
        && AMRAP.equals(event.getEventCode());
  }
}
