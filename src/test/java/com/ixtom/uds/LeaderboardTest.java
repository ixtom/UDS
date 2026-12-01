package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.CompetitionEntry;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuth;

class LeaderboardTest extends CompetitionRoundTest {

    @SuppressWarnings("unchecked")
    private List<CompetitionEntry> leaderboardOf(Competition competition, UserAuth viewer) throws Exception {
        var request = get("/competitions/" + competition.getId());
        if (viewer != null) {
            request.with(as(viewer));
        }
        return (List<CompetitionEntry>) mvc.perform(request)
            .andExpect(status().isOk())
            .andReturn().getModelAndView().getModel().get("leaderboard");
    }

    // Story 27, Success row: competitors enter the competition with their duelists -> detail page shows the competitor with a score of 0
    @Test
    void newEntrantAppearsWithScoreZero() throws Exception {
        Competition competition = createCompetition("Winter Showdown", Instant.now().plus(7, ChronoUnit.DAYS), 3);
        UserAuth owner = createUser("ash_owner");
        Duelist ash = createDuelist(owner, "Ash");
        flushAndClear();

        mvc.perform(post("/competitions/" + competition.getId() + "/join")
                .param("duelistId", ash.getId().toString())
                .with(as(owner))
                .with(csrf()))
            .andExpect(redirectedUrl("/competitions/" + competition.getId()));
        flushAndClear();

        List<CompetitionEntry> leaderboard = leaderboardOf(competition, null);
        assertThat(leaderboard).hasSize(1);
        assertThat(leaderboard.get(0).getDuelist().getName()).isEqualTo("Ash");
        assertThat(leaderboard.get(0).getScore()).isZero();

        mvc.perform(get("/competitions/" + competition.getId()))
            .andExpect(content().string(containsString("Ash (ash_owner)")));
    }

    // Story 27, Success row: open a competition page as a user (non admin) -> the page lists the entrants in score order
    @Test
    void entrantsAreListedInScoreOrder() throws Exception {
        Competition competition = competitionIn(1, Phase.ANIMATING, 3);
        entrantWithScore(competition, "Ash", 3);
        entrantWithScore(competition, "Blaze", 8);
        entrantWithScore(competition, "Cinder", 5);
        UserAuth viewer = createUser("spectator");
        flushAndClear();

        assertThat(leaderboardOf(competition, viewer))
            .extracting(e -> e.getDuelist().getName())
            .containsExactly("Blaze", "Cinder", "Ash");

        String page = mvc.perform(get("/competitions/" + competition.getId()).with(as(viewer)))
            .andReturn().getResponse().getContentAsString();
        assertThat(page.indexOf("Blaze (blaze_owner)"))
            .isLessThan(page.indexOf("Cinder (cinder_owner)"));
        assertThat(page.indexOf("Cinder (cinder_owner)"))
            .isLessThan(page.indexOf("Ash (ash_owner)"));
    }

    // Story 27 (acceptance criteria): the leaderboard shows whether each duelist is still in the competition
    @Test
    void leaderboardShowsWhoIsStillIn() throws Exception {
        Competition competition = competitionIn(3, Phase.ANIMATING, 3);
        entrantWithScore(competition, "Blaze", 8);
        Duelist ash = entrantWithScore(competition, "Ash", 1);
        CompetitionEntry ashEntry = entryOf(competition, ash);
        ashEntry.setEliminated(true);
        competitionEntryRepo.save(ashEntry);
        flushAndClear();

        List<CompetitionEntry> leaderboard = leaderboardOf(competition, null);
        assertThat(leaderboard).extracting(CompetitionEntry::isEliminated).containsExactly(false, true);

        String page = mvc.perform(get("/competitions/" + competition.getId()))
            .andReturn().getResponse().getContentAsString();
        assertThat(page).contains("<td>In</td>", "<td>Eliminated</td>");
        assertThat(page.indexOf("<td>In</td>")).isLessThan(page.indexOf("<td>Eliminated</td>"));
    }

    // Story 27, Failure row: open a competition ID that does not exist -> not-found response
    @Test
    void unknownCompetitionReturnsNotFound() throws Exception {
        mvc.perform(get("/competitions/999999"))
            .andExpect(status().isNotFound());
    }
}
