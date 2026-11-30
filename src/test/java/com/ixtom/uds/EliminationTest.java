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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.UserAuth.Role;

import jakarta.servlet.http.Cookie;

class EliminationTest extends CompetitionRoundTest {

    private UserAuth admin;

    @BeforeEach
    void createAdmin() {
        admin = createUser("keith_admin", Role.ADMIN);
    }

    private ResultActions finishRound(Competition competition) throws Exception {
        flushAndClear();
        ResultActions result = mvc.perform(post("/admin/competitions/" + competition.getId() + "/finish")
                .with(as(admin))
                .with(csrf()))
            .andExpect(redirectedUrl("/admin/competitions/" + competition.getId()));
        flushAndClear();
        return result;
    }

    private int roundsFinished(Competition competition) {
        return competitionRepo.findById(competition.getId()).orElseThrow().getRoundsFinished();
    }

    // Story 29 (acceptance criteria): each category win adds one point to the winner's competition score
    @Test
    void eachCategoryWinAddsOnePoint() throws Exception {
        Competition competition = competitionIn(1, Phase.AWAITING_FINISH, 3);
        Duelist ash = entrant(competition, "Ash");
        Duelist blaze = entrant(competition, "Blaze");
        Duel duel = roundDuel(competition, 1, ash, blaze);
        // Ash wins Story, Animation and Completeness; Blaze wins Art Direction; Entertainment is tied 1-1
        ballot(duel, createUser("voter_one"), ash, ash, ash, blaze, blaze);
        ballot(duel, createUser("voter_two"), ash, ash, ash, blaze, ash);

        finishRound(competition);

        assertThat(entryOf(competition, ash).getScore()).isEqualTo(3);
        assertThat(entryOf(competition, blaze).getScore()).isEqualTo(1);
        assertThat(roundsFinished(competition)).isEqualTo(1);
        // nobody is eliminated after round one
        assertThat(entryOf(competition, ash).isEliminated()).isFalse();
        assertThat(entryOf(competition, blaze).isEliminated()).isFalse();
    }

    // Story 29, Success row: finish round two with four active duelists scoring 8, 6, 3 and 1 -> 8 and 6 stay in, the others show Eliminated
    @Test
    void roundTwoEliminatesDuelistsBelowTheCutoff() throws Exception {
        Competition competition = competitionIn(2, Phase.AWAITING_FINISH, 3);
        Duelist ash = entrantWithScore(competition, "Ash", 8);
        Duelist blaze = entrantWithScore(competition, "Blaze", 6);
        Duelist cinder = entrantWithScore(competition, "Cinder", 3);
        Duelist dusk = entrantWithScore(competition, "Dusk", 1);
        // round-two duel pages with no votes, so no scores change when the round is finished
        roundDuel(competition, 2, ash, dusk);
        roundDuel(competition, 2, blaze, cinder);

        finishRound(competition);

        assertThat(entryOf(competition, ash).isEliminated()).isFalse();
        assertThat(entryOf(competition, blaze).isEliminated()).isFalse();
        assertThat(entryOf(competition, cinder).isEliminated()).isTrue();
        assertThat(entryOf(competition, dusk).isEliminated()).isTrue();
        assertThat(roundsFinished(competition)).isEqualTo(2);

        String page = mvc.perform(get("/competitions/" + competition.getId()))
            .andReturn().getResponse().getContentAsString();
        assertThat(page.split("<td>Eliminated</td>", -1)).hasSize(3); // two Eliminated rows
        assertThat(page.split("<td>In</td>", -1)).hasSize(3); // two In rows
    }

    // Story 29 (acceptance criteria): duelists tied at the cutoff score stay in
    @Test
    void duelistsTiedAtTheCutoffStayIn() throws Exception {
        Competition competition = competitionIn(2, Phase.AWAITING_FINISH, 3);
        Duelist ash = entrantWithScore(competition, "Ash", 8);
        Duelist blaze = entrantWithScore(competition, "Blaze", 6);
        Duelist cinder = entrantWithScore(competition, "Cinder", 6);
        Duelist dusk = entrantWithScore(competition, "Dusk", 1);
        roundDuel(competition, 2, ash, dusk);
        roundDuel(competition, 2, blaze, cinder);

        finishRound(competition);

        assertThat(entryOf(competition, ash).isEliminated()).isFalse();
        assertThat(entryOf(competition, blaze).isEliminated()).isFalse();
        assertThat(entryOf(competition, cinder).isEliminated()).isFalse();
        assertThat(entryOf(competition, dusk).isEliminated()).isTrue();
    }

    // Story 29, Failure row: select Finish round before voting ends -> error shown, the round does not advance
    @Test
    void finishingBeforeVotingEndsIsRefused() throws Exception {
        Competition competition = competitionIn(1, Phase.VOTING, 3);
        Duelist ash = entrant(competition, "Ash");
        Duelist blaze = entrant(competition, "Blaze");
        Duel duel = roundDuel(competition, 1, ash, blaze);
        ballot(duel, createUser("voter_one"), ash);
        flushAndClear();
        Cookie session = mvc.perform(post("/admin/competitions/" + competition.getId() + "/finish")
                .with(as(admin))
                .with(csrf()))
            .andExpect(redirectedUrl("/admin/competitions/" + competition.getId()))
            .andExpect(flash().attribute("error", "Voting for this round has not ended yet."))
            .andReturn().getResponse().getCookie("SESSION");
        // follow the redirect with the session cookie, like a browser: the manage page shows the error
        mvc.perform(get("/admin/competitions/" + competition.getId())
                .cookie(session)
                .with(as(admin)))
            .andExpect(content().string(containsString("Voting for this round has not ended yet.")));

        flushAndClear();
        assertThat(roundsFinished(competition)).isZero();
        assertThat(entryOf(competition, ash).getScore()).isZero();
    }

    // Story 29, Failure row: try to finish a round with no duel pages -> error shown, the round does not advance
    @Test
    void finishingRoundWithoutDuelPagesIsRefused() throws Exception {
        Competition competition = competitionIn(1, Phase.AWAITING_FINISH, 3);
        entrant(competition, "Ash");
        entrant(competition, "Blaze");

        finishRound(competition)
            .andExpect(flash().attribute("error", "No duels were created for this round."));

        assertThat(roundsFinished(competition)).isZero();
    }

    // Story 29 (actors): only an administrator can finish a round
    @Test
    void regularUserCannotFinishRound() throws Exception {
        Competition competition = competitionIn(1, Phase.AWAITING_FINISH, 3);
        roundDuel(competition, 1, entrant(competition, "Ash"), entrant(competition, "Blaze"));
        UserAuth user = createUser("regular");
        flushAndClear();

        mvc.perform(post("/admin/competitions/" + competition.getId() + "/finish")
                .with(as(user))
                .with(csrf()))
            .andExpect(status().isForbidden());

        assertThat(roundsFinished(competition)).isZero();
    }
}
