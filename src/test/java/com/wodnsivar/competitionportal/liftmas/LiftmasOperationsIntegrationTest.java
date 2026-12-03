package com.wodnsivar.competitionportal.liftmas;

import static org.assertj.core.api.Assertions.*;

import com.wodnsivar.competitionportal.athlete.entity.CompetitionAthlete;
import com.wodnsivar.competitionportal.athlete.repository.CompetitionAthleteRepository;
import com.wodnsivar.competitionportal.auth.security.UserPrincipal;
import com.wodnsivar.competitionportal.category.entity.CompetitionCategory;
import com.wodnsivar.competitionportal.category.repository.CompetitionCategoryRepository;
import com.wodnsivar.competitionportal.common.exception.*;
import com.wodnsivar.competitionportal.competition.entity.Competition;
import com.wodnsivar.competitionportal.competition.repository.CompetitionRepository;
import com.wodnsivar.competitionportal.enums.*;
import com.wodnsivar.competitionportal.event.entity.CompetitionEvent;
import com.wodnsivar.competitionportal.event.repository.CompetitionEventRepository;
import com.wodnsivar.competitionportal.heat.dto.*;
import com.wodnsivar.competitionportal.heat.service.*;
import com.wodnsivar.competitionportal.judge.dto.JudgeAssignmentRequest;
import com.wodnsivar.competitionportal.judge.dto.JudgeCreateRequest;
import com.wodnsivar.competitionportal.judge.service.JudgeAssignmentService;
import com.wodnsivar.competitionportal.judge.service.JudgeService;
import com.wodnsivar.competitionportal.leaderboard.dto.EventLeaderboardRow;
import com.wodnsivar.competitionportal.leaderboard.service.*;
import com.wodnsivar.competitionportal.score.dto.*;
import com.wodnsivar.competitionportal.score.service.*;
import com.wodnsivar.competitionportal.score.service.HeatScoreService.*;
import com.wodnsivar.competitionportal.user.entity.UserAccount;
import com.wodnsivar.competitionportal.user.repository.UserAccountRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
    properties = "spring.datasource.url=jdbc:h2:mem:liftmas_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
@ActiveProfiles({"test", "liftmas-setup"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class LiftmasOperationsIntegrationTest {
  // Optional MySQL verification always uses the dedicated, disposable local schema.
  @DynamicPropertySource
  static void isolatedMySql(DynamicPropertyRegistry properties) {
    String password = System.getenv("LIFTMAS_TEST_MYSQL_PASSWORD");
    if (password == null || password.isBlank()) return;
    properties.add(
        "spring.datasource.url",
        () ->
            "jdbc:mysql://127.0.0.1:33316/liftmas_disposable_test?allowPublicKeyRetrieval=true&sslMode=DISABLED");
    properties.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    properties.add("spring.datasource.username", () -> "liftmas_test_runner");
    properties.add("spring.datasource.password", () -> password);
  }

  @Autowired LiftmasSetup setup;
  @Autowired CompetitionRepository competitions;
  @Autowired CompetitionCategoryRepository categories;
  @Autowired CompetitionAthleteRepository athletes;
  @Autowired CompetitionEventRepository events;
  @Autowired UserAccountRepository accounts;
  @Autowired HeatGenerationService generation;
  @Autowired HeatService heats;
  @Autowired HeatScoreService batch;
  @Autowired JudgeService judges;
  @Autowired JudgeAssignmentService judgeAssignments;
  @Autowired ScoreService scores;
  @Autowired EventRankingService board;
  @Autowired OverallLeaderboardService overall;
  Competition competition;
  List<CompetitionCategory> divisions;
  long id, lift, amrap;
  final LocalDateTime start = LocalDateTime.of(2026, 12, 5, 11, 0);

  @BeforeEach
  void start() {
    competition = competitions.findBySlug(LiftmasRules.SLUG).orElseThrow();
    id = competition.getId();
    divisions = categories.findByCompetitionIdOrderByDisplayOrderAscNameAsc(id);
    lift = events.findByCompetitionIdAndEventCodeIgnoreCase(id, "1").orElseThrow().getId();
    amrap = events.findByCompetitionIdAndEventCodeIgnoreCase(id, "2").orElseThrow().getId();
    var admin =
        accounts.save(
            UserAccount.builder()
                .email("operations@example.test")
                .role(UserRole.ADMIN)
                .passwordHash("fixture")
                .enabled(true)
                .build());
    var principal = new UserPrincipal(admin);
    SecurityContextHolder.getContext()
        .setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
  }

  @AfterEach
  void leave() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void allFourDivisionsUseCompletePrivateSourceIncludingTiesAndUnevenHeats() {
    int[] counts = {13, 5, 2, 7}, capacity = {4, 3, 2, 4}, offsets = {0, 45, 150, 165};
    var schedules = new ArrayList<HeatCategoryScheduleRequest>();
    var expected = new ArrayList<List<Long>>();
    for (int g = 0; g < counts.length; g++) {
      var category = divisions.get(g);
      schedules.add(
          new HeatCategoryScheduleRequest(
              category.getId(), start.plusMinutes(offsets[g]), capacity[g]));
      var ids = new ArrayList<Long>();
      for (int n = 1; n <= counts[g]; n++) {
        long athlete = athlete(category, String.format("Ficha %02d", n));
        var score = scores.adminUpsert(lift, athlete, weight(n == counts[g] ? n - 1 : n));
        if (n == 1) {
          scores.validate(score.id());
          scores.publish(score.id());
        }
        ids.add(athlete);
      }
      expected.add(ids);
    }
    var source = board.getAdminPreview(id, lift);
    assertThat(source.categories().getFirst().rows().subList(0, 2))
        .allSatisfy(
            r -> {
              assertThat(r.rank()).isOne();
              assertThat(r.tied()).isTrue();
            });
    var before = scores.listEvent(lift);
    var generated = generation.generate(amrap, request(schedules, lift));
    var all = new HashSet<Long>();
    for (int g = 0; g < counts.length; g++) {
      long category = divisions.get(g).getId();
      var group =
          generated.stream()
              .filter(h -> h.assignments().getFirst().categoryId() == category)
              .toList();
      var order = new ArrayList<Long>();
      for (int h = 0; h < group.size(); h++) {
        var heat = group.get(h);
        assertThat(heat.capacity()).isEqualTo(capacity[g]);
        assertThat(heat.assignedCount()).isBetween(1, capacity[g]);
        assertThat(heat.scheduledTime()).isEqualTo(start.plusMinutes(offsets[g] + 15L * h));
        for (var member : heat.assignments()) {
          assertThat(member.categoryId()).isEqualTo(category);
          assertThat(all.add(member.athleteId())).isTrue();
          order.add(member.athleteId());
        }
      }
      assertThat(order).containsExactlyElementsOf(expected.get(g));
    }
    assertThat(all).hasSize(27);
    assertThat(scores.listEvent(lift)).isEqualTo(before);
    assertThat(board.getPublicLeaderboard(LiftmasRules.SLUG, lift).categories().getFirst().rows())
        .filteredOn(r -> r.rank() != null)
        .hasSize(1);
    assertThatThrownBy(() -> generation.generate(amrap, request(schedules, lift)))
        .isInstanceOf(ConflictException.class);
    assertThat(heats.getEventHeats(amrap)).hasSize(generated.size());
  }

  @Test
  void absentWrongOrForeignSourceCannotGenerateOrChangeHistoricalCompetition() {
    var category = divisions.getFirst();
    var schedules = List.of(new HeatCategoryScheduleRequest(category.getId(), start, 2));
    athlete(category, "Sin marca");
    var historical =
        competitions.save(
            Competition.builder()
                .slug("historical-fixture")
                .name("SivarFest de prueba")
                .registrationStatus(RegistrationStatus.CLOSED)
                .visibilityStatus(VisibilityStatus.PUBLIC)
                .status(CompetitionStatus.FINISHED)
                .checkInOpenMinutesBeforeHeat(30)
                .build());
    var oldEvent =
        events.save(
            CompetitionEvent.builder()
                .competition(historical)
                .eventCode("1")
                .name("Histórico")
                .scoreType(ScoreType.MAX_WEIGHT)
                .tiebreakType(TiebreakType.NONE)
                .rankingDirection(RankingDirection.HIGHER_IS_BETTER)
                .displayOrder(1)
                .status(EventStatus.COMPLETED)
                .publicVisible(true)
                .scoreVisible(true)
                .cappedScoringEnabled(false)
                .tiebreakRequired(false)
                .build());
    var oldCategory =
        categories.save(
            CompetitionCategory.builder()
                .competition(historical)
                .name("RX")
                .genderClassification(GenderClassification.MALE)
                .active(true)
                .displayOrder(1)
                .build());
    var user =
        accounts.save(
            UserAccount.builder()
                .email("historical@example.test")
                .role(UserRole.ATHLETE)
                .enabled(true)
                .passwordHash("historical-checksum")
                .build());
    var oldAthlete =
        athletes.save(
            CompetitionAthlete.builder()
                .category(oldCategory)
                .userAccount(user)
                .competition(historical)
                .fullName("Histórico")
                .status(AthleteStatus.CONFIRMED)
                .checkedIn(false)
                .build());
    var oldHeat =
        heats.createHeat(
            oldEvent.getId(),
            new HeatCreateRequest(
                "Heat histórico", 1, start.minusMonths(3), HeatStatus.COMPLETED, 4, null, 1, true));
    var assigned =
        heats.assignAthlete(oldHeat.id(), new HeatAssignmentRequest(oldAthlete.getId(), 1, false));
    var oldJudge =
        judges.create(
            historical.getId(),
            new JudgeCreateRequest(
                "Juez histórico", "historical.judge@example.test", "historical-test-only", true));
    judgeAssignments.assign(
        assigned.assignments().getFirst().id(), new JudgeAssignmentRequest(oldJudge.id()));
    var previousAssignments = judgeAssignments.listHeat(oldHeat.id());
    var old = scores.adminUpsert(oldEvent.getId(), oldAthlete.getId(), weight(88));
    scores.validate(old.id());
    scores.publish(old.id());
    var published = scores.get(old.id());
    var previousResults = board.getPublicLeaderboard(historical.getSlug(), oldEvent.getId());
    var oldAudit = scores.audit(old.id());
    setup.run();
    for (long source : List.of(amrap, oldEvent.getId()))
      assertThatThrownBy(() -> generation.generate(amrap, request(schedules, source)))
          .isInstanceOf(BadRequestException.class);
    assertThatThrownBy(() -> generation.generate(amrap, request(schedules, lift)))
        .hasMessageContaining("Sin marca");
    for (var mode : List.of(HeatSeedingMode.RANDOM, HeatSeedingMode.OVERALL_STANDINGS))
      assertThatThrownBy(
              () ->
                  generation.generate(
                      amrap,
                      new GenerateHeatsRequest(mode, schedules, 4, null, 15, true, null, null)))
          .isInstanceOf(BadRequestException.class);
    assertThat(heats.getEventHeats(amrap)).isEmpty();
    assertThat(events.findByCompetitionIdOrderByDisplayOrderAscEventCodeAsc(id)).hasSize(2);
    assertThat(scores.get(old.id())).isEqualTo(published);
    assertThat(scores.audit(old.id())).isEqualTo(oldAudit);
    assertThat(board.getPublicLeaderboard(historical.getSlug(), oldEvent.getId()))
        .isEqualTo(previousResults);
    assertThat(judgeAssignments.listHeat(oldHeat.id())).isEqualTo(previousAssignments);
    assertThat(heats.getHeat(oldHeat.id()).assignments()).isEqualTo(assigned.assignments());
    assertThat(accounts.findById(user.getId()).orElseThrow().getPasswordHash())
        .isEqualTo("historical-checksum");
    assertThat(athletes.findByUserAccountId(user.getId()).orElseThrow().getStatus())
        .isEqualTo(AthleteStatus.CONFIRMED);
  }

  @Test
  void reseededBatchIsAtomicPrivateVersionCheckedAndIdempotent() {
    var category = divisions.getFirst();
    long cat = category.getId();
    var roster = IntStream.range(0, 5).mapToObj(i -> athlete(category, "Prueba " + i)).toList();
    for (int i = 0; i < 5; i++) scores.adminUpsert(lift, roster.get(i), weight(100 - i));
    var cfg = List.of(new HeatCategoryScheduleRequest(cat, start, 3));
    var generated = generation.generate(amrap, request(cfg, lift));
    var first = generated.getFirst();
    var last = generated.getLast();
    long a = first.assignments().getFirst().athleteId(),
        b = first.assignments().getLast().athleteId();
    long outside = last.assignments().getFirst().athleteId();
    assertThat(List.of(a, b)).containsExactly(roster.get(4), roster.get(3));
    for (var invalid :
        List.of(
            new SaveRequest(
                List.of(new Edit(a, null, reps(0, null)), new Edit(outside, null, reps(1, null)))),
            new SaveRequest(
                List.of(new Edit(a, null, reps(0, null)), new Edit(a, null, reps(0, null)))))) {
      assertThatThrownBy(() -> batch.save(id, amrap, cat, first.id(), invalid))
          .isInstanceOf(BadRequestException.class);
      assertThat(scores.listEvent(amrap)).isEmpty();
    }
    var one = new SaveRequest(List.of(new Edit(a, null, reps(0, null))));
    assertThatThrownBy(() -> batch.save(id, lift, cat, first.id(), one))
        .isInstanceOf(BadRequestException.class);
    assertThatThrownBy(() -> batch.save(id + 100, amrap, cat, first.id(), one))
        .isInstanceOf(BadRequestException.class);
    assertThatThrownBy(() -> batch.save(id, amrap, divisions.get(1).getId(), first.id(), one))
        .isInstanceOf(BadRequestException.class);
    var changes =
        batch.save(
            id,
            amrap,
            cat,
            first.id(),
            new SaveRequest(
                List.of(new Edit(a, null, reps(52, 195)), new Edit(b, null, reps(52, null)))));
    var pending = scores.adminUpsert(amrap, outside, reps(51, null));
    assertThat(publicRows()).noneMatch(r -> r.scoreId() != null);
    var old = review(changes);
    assertThatThrownBy(() -> batch.publish(id, amrap, cat, first.id(), old))
        .hasMessageContaining("segunda ronda");
    assertThat(scores.get(changes.getFirst().id()).status()).isEqualTo(ScoreStatus.DRAFT);
    var fixed = scores.adminUpsert(amrap, b, reps(52, 185));
    assertThatThrownBy(() -> batch.publish(id, amrap, cat, first.id(), old))
        .isInstanceOf(ConflictException.class);
    var reviewed = review(List.of(changes.getFirst(), fixed));
    assertThat(batch.publish(id, amrap, cat, first.id(), reviewed).published()).isEqualTo(2);
    assertThat(batch.publish(id, amrap, cat, first.id(), reviewed).published()).isZero();
    assertThat(scores.audit(fixed.id()))
        .extracting(ScoreAuditResponse::action)
        .containsExactly(
            ScoreAuditAction.CREATED,
            ScoreAuditAction.UPDATED,
            ScoreAuditAction.VALIDATED,
            ScoreAuditAction.PUBLISHED);
    assertThat(publicRows().subList(0, 2))
        .extracting(EventLeaderboardRow::athleteId)
        .containsExactly(b, a);
    assertThat(scores.get(pending.id()).status()).isEqualTo(ScoreStatus.DRAFT);
    assertThatThrownBy(() -> generation.generate(amrap, request(cfg, lift)))
        .isInstanceOf(ConflictException.class);
    assertThat(heats.getHeat(first.id()).assignments()).isEqualTo(first.assignments());
    assertThatThrownBy(() -> scores.adminUpsert(amrap, b, reps(10, null)))
        .isInstanceOf(ConflictException.class);
    assertThatThrownBy(() -> scores.adminUpsert(amrap, outside, reps(51, 100)))
        .isInstanceOf(BadRequestException.class);
  }

  @Test
  void placementCountsSharedOverallRankAndPartialStandingsArePreserved() {
    long a = athlete(divisions.getFirst(), "A"),
        b = athlete(divisions.getFirst(), "B"),
        c = athlete(divisions.getFirst(), "C");
    for (var item :
        List.of(
            scores.adminUpsert(lift, a, weight(100)),
            scores.adminUpsert(lift, b, weight(90)),
            scores.adminUpsert(lift, c, weight(80)),
            scores.adminUpsert(amrap, a, reps(51, null)),
            scores.adminUpsert(amrap, b, reps(52, 179)),
            scores.adminUpsert(amrap, c, reps(52, 178)))) {
      scores.validate(item.id());
      scores.publish(item.id());
    }
    var rows = overall.getPublicLeaderboard(LiftmasRules.SLUG).categories().getFirst().rows();
    assertThat(rows).extracting(r -> r.totalPoints()).containsExactly(4, 4, 4);
    assertThat(rows).extracting(r -> r.rank()).containsExactly(1, 1, 3);
    assertThat(rows).extracting(r -> r.tied()).containsExactly(true, true, false);
    var score =
        scores.listEvent(amrap).stream().filter(s -> s.athleteId() == b).findFirst().orElseThrow();
    scores.reopen(score.id(), "Verificar tarjeta");
    var partial =
        overall.getPublicLeaderboard(LiftmasRules.SLUG).categories().getFirst().rows().getLast();
    assertThat(partial.athleteId()).isEqualTo(b);
    assertThat(partial.scoredEvents()).isOne();
    assertThat(partial.eventResults().getLast().scoreId()).isNull();
  }

  @Test
  void equalRoundTwoTimesAndResultsBelowTwoRoundsKeepTheirCompetitiveMeaning() {
    var division = divisions.getFirst();
    var roster =
        List.of(
            athlete(division, "Uno"),
            athlete(division, "Dos"),
            athlete(division, "Tres"),
            athlete(division, "Cuatro"));
    for (long athlete : roster) scores.adminUpsert(lift, athlete, weight(75));
    var schedule = List.of(new HeatCategoryScheduleRequest(division.getId(), start, 4));
    var heat = generation.generate(amrap, request(schedule, lift)).getFirst();
    var saved =
        batch.save(
            id,
            amrap,
            division.getId(),
            heat.id(),
            new SaveRequest(
                List.of(
                    new Edit(roster.get(0), null, reps(62, 193)),
                    new Edit(roster.get(1), null, reps(62, 193)),
                    new Edit(roster.get(2), null, reps(0, null)))));
    var reviewed = new ArrayList<>(review(saved).rows());
    reviewed.add(new Reviewed(roster.get(3), null));
    var result =
        batch.publish(id, amrap, division.getId(), heat.id(), new PublishRequest(reviewed));
    assertThat(result).isEqualTo(new Publication(3, 1));
    assertThat(publicRows()).extracting(EventLeaderboardRow::rank).containsExactly(1, 1, 3, null);
    assertThat(publicRows().get(2).reps()).isZero();
    assertThat(publicRows().get(3).reps()).isNull();
    heats.cancelHeat(heat.id());
    assertThatThrownBy(() -> generation.generate(amrap, request(schedule, lift)))
        .isInstanceOf(ConflictException.class);
    assertThat(scores.listEvent(amrap)).hasSize(3);
  }

  @Test
  void simultaneousPublicationTransitionsEachScoreOnlyOnce() throws Exception {
    var division = divisions.getFirst();
    long one = athlete(division, "Uno"), two = athlete(division, "Dos");
    for (long competitor : List.of(one, two)) scores.adminUpsert(lift, competitor, weight(75));
    var schedule = List.of(new HeatCategoryScheduleRequest(division.getId(), start, 2));
    var heat = generation.generate(amrap, request(schedule, lift)).getFirst();
    var marks =
        batch.save(
            id,
            amrap,
            division.getId(),
            heat.id(),
            new SaveRequest(
                List.of(new Edit(one, null, reps(25, null)), new Edit(two, null, reps(26, null)))));
    var reviewed = review(marks);
    var actor = SecurityContextHolder.getContext().getAuthentication();
    var gate = new java.util.concurrent.CyclicBarrier(2);
    java.util.concurrent.Callable<Integer> publish =
        () -> {
          SecurityContextHolder.getContext().setAuthentication(actor);
          try {
            gate.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return batch.publish(id, amrap, division.getId(), heat.id(), reviewed).published();
          } finally {
            SecurityContextHolder.clearContext();
          }
        };
    try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var first = workers.submit(publish);
      var second = workers.submit(publish);
      assertThat(
              List.of(
                  first.get(10, java.util.concurrent.TimeUnit.SECONDS),
                  second.get(10, java.util.concurrent.TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(0, 2);
    }
    for (var mark : marks)
      assertThat(scores.audit(mark.id()))
          .extracting(ScoreAuditResponse::action)
          .containsExactly(
              ScoreAuditAction.CREATED, ScoreAuditAction.VALIDATED, ScoreAuditAction.PUBLISHED);
  }

  private GenerateHeatsRequest request(List<HeatCategoryScheduleRequest> schedules, long source) {
    return new GenerateHeatsRequest(
        HeatSeedingMode.EVENT_STANDINGS, schedules, 4, null, 15, true, null, source);
  }

  private PublishRequest review(List<ScoreResponse> scores) {
    return new PublishRequest(
        scores.stream().map(s -> new Reviewed(s.athleteId(), s.revision())).toList());
  }

  private List<EventLeaderboardRow> publicRows() {
    return board.getPublicLeaderboard(LiftmasRules.SLUG, amrap).categories().getFirst().rows();
  }

  private long athlete(CompetitionCategory category, String name) {
    return athletes
        .save(
            CompetitionAthlete.builder()
                .competition(competition)
                .category(category)
                .fullName(name)
                .status(AthleteStatus.CONFIRMED)
                .checkedIn(false)
                .build())
        .getId();
  }

  private ScoreEntryRequest weight(int kg) {
    return new ScoreEntryRequest(null, null, null, BigDecimal.valueOf(kg), null, null, null, null);
  }

  private ScoreEntryRequest reps(int count, Integer time) {
    return new ScoreEntryRequest(
        null, null, count, null, null, null, time == null ? null : BigDecimal.valueOf(time), null);
  }
}
