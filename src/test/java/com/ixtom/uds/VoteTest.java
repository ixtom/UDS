package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.Vote;

class VoteTest extends CompetitionRoundTest {

    private Competition competition;
    private Duelist ash;
    private Duelist blaze;
    private Duel duel;

    /** Round 1 of a competition in the given phase, with one duel page: Ash vs Blaze. */
    private void duelIn(Phase phase) {
        competition = competitionIn(1, phase, 3);
        ash = entrant(competition, "Ash");
        blaze = entrant(competition, "Blaze");
        duel = roundDuel(competition, 1, ash, blaze);
    }

    private MockHttpServletRequestBuilder vote(Duelist story, Duelist animation, Duelist completeness,
            Duelist art, Duelist entertainment) {
        return post("/duelpage/" + duel.getId())
            .param("storyWinner", story.getId().toString())
            .param("animationWinner", animation.getId().toString())
            .param("completenessWinner", completeness.getId().toString())
            .param("artWinner", art.getId().toString())
            .param("entertainmentWinner", entertainment.getId().toString())
            .with(csrf());
    }

    // Story 28, Success row: vote in all five categories, change the Story selection and submit again -> new selection recorded under the same ballot
    @Test
    void secondSubmissionUpdatesTheSameBallot() throws Exception {
        duelIn(Phase.VOTING);
        UserAuth voter = createUser("spectator");
        flushAndClear();

        mvc.perform(vote(ash, ash, blaze, blaze, ash).with(as(voter)))
            .andExpect(redirectedUrl("/duelpage/" + duel.getId()));
        flushAndClear();
        List<Vote> first = voteRepo.findByDuelId(duel.getId());
        assertThat(first).hasSize(1);
        assertThat(first.get(0).getStoryWinner()).isEqualTo(ash.getId());

        mvc.perform(vote(blaze, ash, blaze, blaze, ash).with(as(voter)))
            .andExpect(redirectedUrl("/duelpage/" + duel.getId()));
        flushAndClear();

        List<Vote> ballots = voteRepo.findByDuelId(duel.getId());
        assertThat(ballots).hasSize(1);
        Vote ballot = ballots.get(0);
        assertThat(ballot.getId()).isEqualTo(first.get(0).getId());
        assertThat(ballot.getStoryWinner()).isEqualTo(blaze.getId());
        assertThat(ballot.getAnimationWinner()).isEqualTo(ash.getId());
        assertThat(ballot.getCompletenessWinner()).isEqualTo(blaze.getId());
        assertThat(ballot.getArtWinner()).isEqualTo(blaze.getId());
        assertThat(ballot.getEntertainmentWinner()).isEqualTo(ash.getId());
    }

    // Story 28, Failure row: try to vote on your own duel -> the server rejects the vote
    @Test
    void competitorCannotVoteOnOwnDuel() throws Exception {
        duelIn(Phase.VOTING);
        UserAuth ashOwner = userAuthRepo.findByEmail("ash_owner@example.com").orElseThrow();
        flushAndClear();

        mvc.perform(vote(ash, ash, ash, ash, ash).with(as(ashOwner)))
            .andExpect(status().isForbidden());

        assertThat(voteRepo.findByDuelId(duel.getId())).isEmpty();
    }

    @Test
    void votingFormIsHiddenFromCompetitorsButVisibleToSpectators() throws Exception {
        duelIn(Phase.VOTING);
        UserAuth ashOwner = userAuthRepo.findByEmail("ash_owner@example.com").orElseThrow();
        UserAuth spectator = createUser("spectator");
        flushAndClear();

        mvc.perform(get("/duelpage/" + duel.getId()).with(as(ashOwner)))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("name=\"storyWinner\""))));

        mvc.perform(get("/duelpage/" + duel.getId()).with(as(spectator)))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("name=\"storyWinner\"")));
    }

    // Story 28, Failure row: try to submit a vote after voting closes -> the server rejects the vote and leaves the result unchanged
    @Test
    void voteAfterVotingClosesIsRejected() throws Exception {
        duelIn(Phase.AWAITING_FINISH);
        ballot(duel, createUser("early_voter"), ash);
        UserAuth lateVoter = createUser("late_voter");
        flushAndClear();

        mvc.perform(vote(blaze, blaze, blaze, blaze, blaze).with(as(lateVoter)))
            .andExpect(status().isBadRequest());

        assertThat(voteRepo.findByDuelId(duel.getId())).hasSize(1);
        assertThat(voteRepo.countByDuelIdAndStoryWinner(duel.getId(), ash.getId())).isEqualTo(1);
        assertThat(voteRepo.countByDuelIdAndStoryWinner(duel.getId(), blaze.getId())).isZero();
    }

    // Story 28 (preconditions): the voter must be signed in
    @Test
    void loggedOutVoteIsSentToLogin() throws Exception {
        duelIn(Phase.VOTING);
        flushAndClear();

        mvc.perform(vote(ash, ash, ash, ash, ash))
            .andExpect(redirectedUrl("/login"));

        assertThat(voteRepo.findByDuelId(duel.getId())).isEmpty();
    }

    // Story 28 (postconditions): after voting closes, the duel page shows the totals by category and the result
    @Test
    void closedDuelShowsCategoryTotalsAndResult() throws Exception {
        duelIn(Phase.AWAITING_FINISH);
        ballot(duel, createUser("voter_one"), ash);
        ballot(duel, createUser("voter_two"), ash, ash, ash, blaze, blaze);
        ballot(duel, createUser("voter_three"), blaze);
        flushAndClear();

        // Ash wins Story, Fundamental Animation and Completeness 2-1; Blaze wins Art Direction and Entertainment 2-1
        mvc.perform(get("/duelpage/" + duel.getId()))
            .andExpect(status().isOk())
            .andExpect(model().attribute("d1StoryVotes", 2L))
            .andExpect(model().attribute("d2StoryVotes", 1L))
            .andExpect(model().attribute("d1AnimationVotes", 2L))
            .andExpect(model().attribute("d1CompletenessVotes", 2L))
            .andExpect(model().attribute("d1ArtVotes", 1L))
            .andExpect(model().attribute("d2ArtVotes", 2L))
            .andExpect(model().attribute("d2EntertainmentVotes", 2L))
            .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                .contains("Results", "Winner: <strong>Ash</strong>", "<span>3</span> to <span>2</span>"));
    }
}
