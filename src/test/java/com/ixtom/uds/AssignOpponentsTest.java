package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.UserAuth.Role;
import com.ixtom.uds.repository.MatchupRepository;

/**
 * Stories 19 and 20. Since Iteration 3 (Story 30), assigning opponents is two administrator
 * actions: Generate matchups drafts the pairings and Submit matchups turns them into duel pages.
 * {@link #pair()} runs both. Competitions here use the default 28 animation days and 7 voting
 * days, so each round lasts 35 days.
 */
class AssignOpponentsTest extends IntegrationTest {

    private static final int ROUND_DAYS = 35;

    @Autowired private MatchupRepository matchupRepo;

    private UserAuth admin;
    private Competition competition;
    private final List<Duelist> duelists = new ArrayList<>();

    private void startedCompetitionWithFourDuelists() {
        admin = createUser("keith_admin", Role.ADMIN);
        competition = createCompetition("Winter Showdown", Instant.now().minus(1, ChronoUnit.HOURS), 3);
        for (String name : List.of("Ash", "Blaze", "Cinder", "Dusk")) {
            Duelist duelist = createDuelist(createUser(name.toLowerCase() + "_owner"), name);
            enter(competition, duelist);
            duelists.add(duelist);
        }
    }

    /** Moves the competition to the start of the given round, with the earlier rounds finished. */
    private void advanceTo(int round) {
        competition.setStart(Instant.now().minus((round - 1L) * ROUND_DAYS, ChronoUnit.DAYS).minus(1, ChronoUnit.HOURS));
        competition.setRoundsFinished(round - 1);
        competitionRepo.save(competition);
    }

    private ResultActions adminPosts(String action) throws Exception {
        flushAndClear();
        ResultActions result = mvc.perform(post("/admin/competitions/" + competition.getId() + "/" + action)
                .with(as(admin))
                .with(csrf()))
            .andExpect(redirectedUrl("/admin/competitions/" + competition.getId()));
        flushAndClear();
        return result;
    }

    /** Generate matchups, then Submit matchups. */
    private void pair() throws Exception {
        adminPosts("matchups");
        adminPosts("duels");
    }

    private static Set<Long> pairOf(Duel duel) {
        return Set.of(duel.getDuelist1().getId(), duel.getDuelist2().getId());
    }

    private Duel duelInRound(int round, Duelist a, Duelist b) {
        Duel duel = createDuel(a, b);
        duel.setCompetition(competition);
        duel.setRoundnum(round);
        return duelRepo.save(duel);
    }

    // Story 19, Success row: admin assigns opponents for round 1 of a started competition with 4 participants -> exactly one opponent each, pairings mutual
    @Test
    void everyParticipantGetsOneOpponent() throws Exception {
        startedCompetitionWithFourDuelists();

        pair();

        List<Duel> round1 = duelRepo.findByCompetitionIdAndRoundnum(competition.getId(), 1);
        assertThat(round1).hasSize(2);
        List<Long> paired = new ArrayList<>();
        for (Duel duel : round1) {
            assertThat(duel.getDuelist1().getId()).isNotEqualTo(duel.getDuelist2().getId());
            paired.add(duel.getDuelist1().getId());
            paired.add(duel.getDuelist2().getId());
        }
        // each duelist appears in exactly one duel, so each pairing is mutual
        assertThat(paired).containsExactlyInAnyOrderElementsOf(duelists.stream().map(Duelist::getId).toList());
    }

    // Story 19 (acceptance criteria): a participant is never paired with an opponent they have already faced
    @Test
    void secondRoundAvoidsRepeatOpponents() throws Exception {
        startedCompetitionWithFourDuelists();
        Duel previous1 = duelInRound(1, duelists.get(0), duelists.get(1)); // Ash vs Blaze
        Duel previous2 = duelInRound(1, duelists.get(2), duelists.get(3)); // Cinder vs Dusk
        Set<Set<Long>> pastPairs = Set.of(pairOf(previous1), pairOf(previous2));
        advanceTo(2);

        pair();

        List<Duel> round2 = duelRepo.findByCompetitionIdAndRoundnum(competition.getId(), 2);
        assertThat(round2).hasSize(2);
        for (Duel duel : round2) {
            assertThat(pastPairs).doesNotContain(pairOf(duel));
        }
    }

    // Story 19, Failure row: admin tries to assign opponents before the competition has started -> no pairings created
    @Test
    void noPairingBeforeCompetitionStarts() throws Exception {
        admin = createUser("keith_admin", Role.ADMIN);
        competition = createCompetition("Future Cup", Instant.now().plus(7, ChronoUnit.DAYS), 3);
        enter(competition, createDuelist(createUser("ash_owner"), "Ash"));
        enter(competition, createDuelist(createUser("blaze_owner"), "Blaze"));

        adminPosts("matchups")
            .andExpect(flash().attribute("error", "This round hasn't started yet."));
        adminPosts("duels")
            .andExpect(flash().attribute("error", "This round hasn't started yet."));

        assertThat(matchupRepo.findByCompetitionId(competition.getId())).isEmpty();
        assertThat(duelRepo.findByCompetitionIdOrderByRoundnum(competition.getId())).isEmpty();
    }

    // Story 19, Failure row: a regular (non-admin) user tries to assign opponents -> cannot reach the manage page or its matchup buttons
    @Test
    void regularUserCannotAssignOpponents() throws Exception {
        startedCompetitionWithFourDuelists();
        UserAuth user = createUser("regular");
        flushAndClear();

        mvc.perform(get("/admin/competitions/" + competition.getId()).with(as(user)))
            .andExpect(status().isForbidden());
        for (String action : List.of("matchups", "duels")) {
            mvc.perform(post("/admin/competitions/" + competition.getId() + "/" + action)
                    .with(as(user))
                    .with(csrf()))
                .andExpect(status().isForbidden());
        }

        assertThat(matchupRepo.findByCompetitionId(competition.getId())).isEmpty();
        assertThat(duelRepo.findByCompetitionIdOrderByRoundnum(competition.getId())).isEmpty();
    }

    // Story 20, Success row: admin creates duel pages for round 1 after opponents are assigned for 4 participants -> 2 duel pages, round 1, ready to edit
    @Test
    void duelPagesAreCreatedForTheRound() throws Exception {
        startedCompetitionWithFourDuelists();

        pair();

        List<Duel> round1 = duelRepo.findByCompetitionIdAndRoundnum(competition.getId(), 1);
        assertThat(round1).hasSize(2);
        for (Duel duel : round1) {
            assertThat(duel.getCompetition().getId()).isEqualTo(competition.getId());
            assertThat(duel.getUser1().getId()).isEqualTo(duel.getDuelist1().getOwner().getId());
            assertThat(duel.getUser2().getId()).isEqualTo(duel.getDuelist2().getOwner().getId());
            assertThat(duel.getVideoid1()).isEmpty();
            assertThat(duel.getVideoid2()).isEmpty();

            mvc.perform(get("/duelpage/" + duel.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Round 1: ")));

            // ready for the competitors: each owner can open the edit page during the animating phase
            UserAuth owner = userAuthRepo.findById(duel.getUser1().getId()).orElseThrow();
            mvc.perform(get("/duel/" + duel.getId() + "/edit").with(as(owner)))
                .andExpect(status().isOk());
        }
    }

    // Story 20, Failure row: admin tries to create duel pages for a round past the competition's last round -> refused, no duel pages created
    @Test
    void noDuelPagesPastLastRound() throws Exception {
        admin = createUser("keith_admin", Role.ADMIN);
        competition = createCompetition("Short Cup", Instant.now().minus(1, ChronoUnit.HOURS), 2);
        Duelist ash = createDuelist(createUser("ash_owner"), "Ash");
        Duelist blaze = createDuelist(createUser("blaze_owner"), "Blaze");
        enter(competition, ash);
        enter(competition, blaze);
        duelInRound(1, ash, blaze);
        duelInRound(2, ash, blaze);
        advanceTo(3); // both rounds finished; round 3 would be past the last round

        adminPosts("matchups")
            .andExpect(flash().attribute("error", "All rounds are already paired."));
        adminPosts("duels")
            .andExpect(flash().attribute("error", "All rounds are already paired."));

        assertThat(matchupRepo.findByCompetitionId(competition.getId())).isEmpty();
        assertThat(duelRepo.findByCompetitionIdOrderByRoundnum(competition.getId())).hasSize(2);
    }
}
