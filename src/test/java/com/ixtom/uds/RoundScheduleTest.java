package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.UserAuth.Role;

/**
 * Story 31, scheduling half: the administrator sets the animation period, voting is fixed at
 * seven days, and the competition page shows the current phase and its countdown. The duration
 * preview on the form itself is JavaScript, so the success row here checks the same numbers in
 * the model the page is built from; the preview stays a manual test.
 */
class RoundScheduleTest extends CompetitionRoundTest {

    private static final Instant FUTURE = Instant.now().plus(7, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

    @Test
    void adminCanStartRoundOneImmediatelyAndOnlyOnce() throws Exception {
        UserAuth admin = createUser("admin", Role.ADMIN);
        Competition competition = createCompetition("Sample Competition", FUTURE, 5);
        Long id = competition.getId();
        String manage = "/admin/competitions/" + id;
        var session = login(admin.getEmail(), PASSWORD);
        mvc.perform(get(manage).cookie(session))
            .andExpect(content().string(containsString("Start competition now")));

        mvc.perform(post(manage + "/start").cookie(session).with(csrf()))
            .andExpect(redirectedUrl(manage));
        flushAndClear();
        Competition started = competitionRepo.findById(id).orElseThrow();
        Instant actualStart = started.getStart();
        assertThat(started.currentPhase()).isEqualTo(Phase.ANIMATING);
        assertThat(started.votingStart(1)).isEqualTo(actualStart.plus(started.getAnimationDays(), ChronoUnit.DAYS));
        mvc.perform(get(manage).cookie(session))
            .andExpect(content().string(not(containsString("Start competition now"))))
            .andExpect(content().string(containsString("End current phase")));

        mvc.perform(post(manage + "/start").cookie(session).with(csrf()))
            .andExpect(flash().attributeExists("error"));
        flushAndClear();
        assertThat(competitionRepo.findById(id).orElseThrow().getStart()).isEqualTo(actualStart);
    }

    @Test
    void regularUserCannotStartCompetition() throws Exception {
        Competition competition = createCompetition("Sample Competition", FUTURE, 5);
        mvc.perform(post("/admin/competitions/" + competition.getId() + "/start")
                .with(as(createUser("spectator"))).with(csrf()))
            .andExpect(status().isForbidden());
        flushAndClear();
        assertThat(competitionRepo.findById(competition.getId()).orElseThrow().getStart()).isEqualTo(FUTURE);
    }

    // Story 31, Success row: set three rounds with 14 animation days per round -> 21 days per round and 63 days for the competition
    @Test
    void threeRoundsOfFourteenAnimationDaysLastSixtyThreeDays() {
        Competition competition = new Competition("Winter Showdown", FUTURE, 3, 14);

        assertThat(competition.getVotingDays()).isEqualTo(7);
        assertThat(competition.roundDuration()).isEqualTo(21);
        assertThat(competition.competitionDuration()).isEqualTo(63);
        assertThat(competition.competitionEnd()).isEqualTo(FUTURE.plus(63, ChronoUnit.DAYS));
    }

    // Story 31 (acceptance criteria): the administrator can set an animation period of 7 to 60 days; voting stays seven days
    @ParameterizedTest(name = "{0} animation days")
    @ValueSource(ints = {7, 14, 60})
    void adminSetsAnimationPeriod(int animationDays) throws Exception {
        UserAuth admin = createUser("keith_admin", Role.ADMIN);

        mvc.perform(post("/admin/competitions/new")
                .param("title", "Winter Showdown 2027")
                .param("start", FUTURE.toString())
                .param("rounds", "3")
                .param("animationDays", String.valueOf(animationDays))
                .with(as(admin))
                .with(csrf()))
            .andExpect(redirectedUrlPattern("/admin/competitions/*"));

        flushAndClear();
        Competition created = competitionRepo.findAll().get(0);
        assertThat(created.getAnimationDays()).isEqualTo(animationDays);
        assertThat(created.getVotingDays()).isEqualTo(7);
    }

    // Story 31, Failure row: enter six animation days -> the app rejects the invalid duration (and 61, past the upper limit)
    @ParameterizedTest(name = "{0} animation days")
    @CsvSource({
        "6,  must be at least 7 days",
        "61, must be at most 60 days",
    })
    void animationPeriodOutsideSevenToSixtyDaysIsRejected(int animationDays, String message) throws Exception {
        UserAuth admin = createUser("keith_admin", Role.ADMIN);

        mvc.perform(post("/admin/competitions/new")
                .param("title", "Winter Showdown 2027")
                .param("start", FUTURE.toString())
                .param("rounds", "3")
                .param("animationDays", String.valueOf(animationDays))
                .with(as(admin))
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(view().name("competition/form"))
            .andExpect(content().string(containsString(message)));

        assertThat(competitionRepo.count()).isZero();
    }

    // Story 31 (postconditions): the competition page shows the current phase and a countdown to the phase's end
    @Test
    void competitionPageShowsPhaseAndCountdown() throws Exception {
        Long votingId = competitionIn(2, Phase.VOTING, 3).getId();
        Long animatingId = competitionIn(1, Phase.ANIMATING, 3).getId();
        flushAndClear();
        Competition voting = competitionRepo.findById(votingId).orElseThrow();
        Competition animating = competitionRepo.findById(animatingId).orElseThrow();

        mvc.perform(get("/competitions/" + voting.getId()))
            .andExpect(content().string(containsString("Round <span>2</span>: voting")))
            .andExpect(content().string(containsString("data-end=\"" + voting.votingEnd(2) + "\"")));
        mvc.perform(get("/competitions/" + animating.getId()))
            .andExpect(content().string(containsString("Round <span>1</span>: animating")))
            .andExpect(content().string(containsString("data-end=\"" + animating.votingStart(1) + "\"")));
    }

    // Story 31 (postconditions): a phase with no end time shows no countdown
    @Test
    void awaitingResultsShowsNoCountdown() throws Exception {
        Competition competition = competitionIn(1, Phase.AWAITING_FINISH, 3);
        flushAndClear();

        mvc.perform(get("/competitions/" + competition.getId()))
            .andExpect(content().string(containsString("Round <span>1</span>: voting has ended, results pending")))
            .andExpect(content().string(not(containsString("id=\"countdown\""))));
    }
}
