package com.wodnsivar.competitionportal.liftmas;

import com.wodnsivar.competitionportal.category.entity.CompetitionCategory;
import com.wodnsivar.competitionportal.category.repository.CompetitionCategoryRepository;
import com.wodnsivar.competitionportal.competition.entity.Competition;
import com.wodnsivar.competitionportal.competition.repository.CompetitionRepository;
import com.wodnsivar.competitionportal.enums.*;
import com.wodnsivar.competitionportal.event.entity.*;
import com.wodnsivar.competitionportal.event.repository.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Explicit, transactional event setup. A repeat run preserves all organizer edits. */
@Component
@Profile("liftmas-setup")
@RequiredArgsConstructor
public class LiftmasSetup implements CommandLineRunner {
  private final CompetitionRepository competitions;
  private final CompetitionCategoryRepository categories;
  private final CompetitionEventRepository events;
  private final CompetitionEventCategoryConfigRepository variations;

  private record Division(String name, GenderClassification gender, boolean rx, int barKg) {}

  private static final List<Division> DIVISIONS =
      List.of(
          new Division("Scaled mujeres", GenderClassification.FEMALE, false, 30),
          new Division("Scaled hombres", GenderClassification.MALE, false, 50),
          new Division("RX mujeres", GenderClassification.FEMALE, true, 45),
          new Division("RX hombres", GenderClassification.MALE, true, 60));

  @Override
  @Transactional
  public void run(String... args) {
    if (competitions.findBySlug(LiftmasRules.SLUG).isPresent()) return;
    Competition competition =
        competitions.save(
            Competition.builder()
                .name("Liftmas")
                .slug(LiftmasRules.SLUG)
                .locationName("WodNSivar")
                .shortDescription("Competencia de Cross Training de WodNSivar")
                .eventDate(LocalDate.of(2026, 12, 5))
                .startTime(LocalTime.of(8, 0))
                .visibilityStatus(VisibilityStatus.PUBLIC)
                .registrationStatus(RegistrationStatus.CLOSED)
                .status(CompetitionStatus.PUBLISHED)
                .checkInOpenMinutesBeforeHeat(30)
                .build());
    CompetitionEvent lift =
        events.save(
            event(competition, LiftmasRules.LIFT, "Levantamiento máximo", 1)
                .scoreType(ScoreType.MAX_WEIGHT)
                .weightUnit(WeightUnit.KILOGRAMS)
                .description(
                    "Ocho minutos para conseguir el mayor levantamiento válido. Los pesos iguales"
                        + " comparten puesto.")
                .tiebreakType(TiebreakType.NONE)
                .build());
    CompetitionEvent amrap =
        events.save(
            event(competition, LiftmasRules.AMRAP, "AMRAP de barra y burpees", 2)
                .scoreType(ScoreType.AMRAP_REPS)
                .repsPerRound(26)
                .workoutInstructions(
                    "Por ronda: 8 deadlifts, 6 hang power cleans, 4 shoulder to overhead y 8"
                        + " burpees over bar. Registrar las repeticiones totales.")
                .movementStandards(
                    "Burpee: el pecho toca el suelo. Se permite pasar la barra con paso o salto y"
                        + " tocarla con el pie. Deadlift: extensión completa de cadera y rodillas."
                        + " Hang clean: extensión completa del cuerpo. Shoulder to overhead: strict"
                        + " press, push press, push jerk o split jerk. Si al terminar el tiempo la"
                        + " barra sigue en los hombros y el atleta iba a iniciar el shoulder to"
                        + " overhead, no puede continuar esa repetición.")
                .tiebreakType(TiebreakType.TIME)
                .tiebreakLabel("Tiempo al completar la segunda ronda")
                .tiebreakInstructions(
                    "Registrar minutos y segundos enteros (m:ss) al alcanzar 52 repeticiones. A"
                        + " igualdad de repeticiones gana el menor tiempo. Antes de 52, dejar en"
                        + " blanco.")
                .tiebreakRankingDirection(RankingDirection.LOWER_IS_BETTER)
                .build());
    int order = 1;
    for (Division division : DIVISIONS) {
      var category =
          categories.save(
              CompetitionCategory.builder()
                  .competition(competition)
                  .name(division.name())
                  .genderClassification(division.gender())
                  .divisionLabel(division.rx() ? "RX" : "Scaled")
                  .displayOrder(order++)
                  .active(true)
                  .build());
      String standards =
          division.rx()
              ? null
              : """
Se permite Power Clean o Squat Clean. Terminar con extensión completa de cadera y rodillas.
El contacto de los codos con las rodillas al recibir el Squat Clean es válido si se completa la extensión.
La barra debe despegar del suelo al menos un segundo antes del límite. Si el atleta sigue ejecutando el levantamiento o está en squat al vencer el tiempo, puede completarlo.
Registrar kilogramos totales con la barra (15 kg mujeres, 20 kg hombres). Solo se permite el par asignado de cada disco: 1.5, 2, 2.5, 5, 10, 15 y 20 kg.\
""";
      variations.save(
          CompetitionEventCategoryConfig.builder()
              .event(lift)
              .category(category)
              .variantLabel(division.name())
              .workoutInstructions(
                  division.rx()
                      ? "Máximo Clean & Jerk en 8 minutos."
                      : "Máximo Clean en 8 minutos.")
              .movementStandards(standards)
              .build());
      variations.save(
          CompetitionEventCategoryConfig.builder()
              .event(amrap)
              .category(category)
              .variantLabel(division.name())
              .description("Peso de la barra: " + division.barKg() + " kg.")
              .build());
    }
  }

  private CompetitionEvent.CompetitionEventBuilder event(
      Competition competition, String code, String name, int order) {
    return CompetitionEvent.builder()
        .competition(competition)
        .eventCode(code)
        .name(name)
        .displayOrder(order)
        .rankingDirection(RankingDirection.HIGHER_IS_BETTER)
        .timeCapSeconds(480)
        .cappedScoringEnabled(false)
        .tiebreakRequired(false)
        .eligibilityMode(EventEligibilityMode.ALL_ACTIVE)
        .publicVisible(true)
        .scoreVisible(true)
        .status(EventStatus.PUBLISHED);
  }
}
