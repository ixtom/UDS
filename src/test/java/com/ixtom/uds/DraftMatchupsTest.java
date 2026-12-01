package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.CompetitionEntry;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.Matchup;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.UserAuth.Role;

class DraftMatchupsTest extends CompetitionRoundTest {

    private UserAuth admin;

    @BeforeEach
    void createAdmin() {
        admin = createUser("keith_admin", Role.ADMIN);
    }

    private ResultActions adminPosts(Competition competition, String action) throws Exception {
        flushAndClear();
        ResultActions result = mvc.perform(post("/admin/competitions/" + competition.getId() + "/" + action)
                .with(as(admin))
                .with(csrf()))
            .andExpect(redirectedUrl("/admin/competitions/" + competition.getId()));
        flushAndClear();
        return result;
    }

    private ResultActions generateMatchups(Competition competition) throws Exception {
        return adminPosts(competition, "matchups");
    }

    private ResultActions submitMatchups(Competition competition) throws Exception {
        return adminPosts(competition, "duels");
    }

    private List<Matchup> drafts(Competition competition) {
        return matchupRepo.findByCompetitionId(competition.getId());
    }

    private static List<Long> duelistIdsIn(List<Matchup> drafts) {
        List<Long> ids = new ArrayList<>();
        for (Matchup m : drafts) {
            ids.add(m.getDuelist1().getId());
            ids.add(m.getDuelist2().getId());
        }
        return ids;
    }

    // Story 30, Success row: in a started round with four eligible duelists, Generate then Submit matchups -> two drafts, then two duel pages for the round
    @Test
    void generatedDraftsBecomeDuelPagesWhenSubmitted() throws Exception {
        Competition competition = competitionIn(1, Phase.ANIMATING, 3);
        List<Long> entrants = new ArrayList<>();
        for (String name : List.of("Ash", "Blaze", "Cinder", "Dusk")) {
            entrants.add(entrant(competition, name).getId());
        }

        generateMatchups(competition);

        assertThat(drafts(competition)).hasSize(2);
        assertThat(duelistIdsIn(drafts(competition))).containsExactlyInAnyOrderElementsOf(entrants);
        assertThat(duelRepo.findByCompetitionIdOrderByRoundnum(competition.getId())).isEmpty();

        submitMatchups(competition);

        Competition saved = competitionRepo.findById(competition.getId()).orElseThrow();
        List<Duel> round1 = duelRepo.findByCompetitionIdAndRoundnum(competition.getId(), 1);
        assertThat(round1).hasSize(2);
        for (Duel duel : round1) {
            assertThat(duel.getStartDate()).isEqualTo(saved.votingStart(1));
            assertThat(duel.getEndDate()).isEqualTo(saved.votingEnd(1));
        }
        assertThat(drafts(competition)).isEmpty();
    }

    // Story 30 (acceptance criteria): the administrator can regenerate the draft, which replaces the old one
    @Test
    void regeneratingReplacesTheDraft() throws Exception {
        Competition competition = competitionIn(1, Phase.ANIMATING, 3);
        for (String name : List.of("Ash", "Blaze", "Cinder", "Dusk")) {
            entrant(competition, name);
        }

        generateMatchups(competition);
        generateMatchups(competition);

        assertThat(drafts(competition)).hasSize(2);
        assertThat(duelistIdsIn(drafts(competition))).doesNotHaveDuplicates().hasSize(4);
    }

    // Story 30, Failure row: select Generate matchups before the round starts -> error shown, no draft created
    @Test
    void generatingBeforeTheRoundStartsIsRefused() throws Exception {
        Competition competition = createCompetition("Future Cup", Instant.now().plus(7, ChronoUnit.DAYS), 3);
        entrant(competition, "Ash");
        entrant(competition, "Blaze");

        generateMatchups(competition)
            .andExpect(flash().attribute("error", "This round hasn't started yet."));

        assertThat(drafts(competition)).isEmpty();
    }

    // Story 30, Failure row: submit the matchups again after the duel pages exist -> request rejected, no duplicate duels
    @Test
    void resubmittingAfterDuelPagesExistIsRejected() throws Exception {
        Competition competition = competitionIn(1, Phase.ANIMATING, 3);
        for (String name : List.of("Ash", "Blaze", "Cinder", "Dusk")) {
            entrant(competition, name);
        }
        generateMatchups(competition);
        submitMatchups(competition);

        submitMatchups(competition)
            .andExpect(flash().attribute("error", "Duels for this round already exist."));

        assertThat(duelRepo.findByCompetitionIdOrderByRoundnum(competition.getId())).hasSize(2);
    }

    // Story 30 (acceptance criteria): an odd duelist stays unpaired
    @Test
    void oddDuelistStaysUnpaired() throws Exception {
        Competition competition = competitionIn(1, Phase.ANIMATING, 4);
        for (String name : List.of("Ash", "Blaze", "Cinder", "Dusk", "Ember")) {
            entrant(competition, name);
        }

        generateMatchups(competition);

        assertThat(drafts(competition)).hasSize(2);
        assertThat(duelistIdsIn(drafts(competition))).doesNotHaveDuplicates().hasSize(4);
    }

    // Story 30 (acceptance criteria): only active duelists are paired; eliminated ones are left out
    @Test
    void eliminatedDuelistsAreNotPaired() throws Exception {
        Competition competition = competitionIn(3, Phase.ANIMATING, 3);
        Duelist ash = entrant(competition, "Ash");
        Duelist blaze = entrant(competition, "Blaze");
        for (String name : List.of("Cinder", "Dusk")) {
            CompetitionEntry entry = entryOf(competition, entrant(competition, name));
            entry.setEliminated(true);
            competitionEntryRepo.save(entry);
        }

        generateMatchups(competition);

        assertThat(drafts(competition)).hasSize(1);
        assertThat(duelistIdsIn(drafts(competition))).containsExactlyInAnyOrder(ash.getId(), blaze.getId());
    }

    // Story 30 (acceptance criteria): the app prefers opponents who have not faced each other in the competition
    @Test
    void newOpponentsArePreferred() throws Exception {
        Competition competition = competitionIn(2, Phase.ANIMATING, 3);
        Duelist ash = entrant(competition, "Ash");
        Duelist blaze = entrant(competition, "Blaze");
        Duelist cinder = entrant(competition, "Cinder");
        Duelist dusk = entrant(competition, "Dusk");
        roundDuel(competition, 1, ash, blaze);
        roundDuel(competition, 1, cinder, dusk);
        Set<Set<Long>> pastPairs = Set.of(Set.of(ash.getId(), blaze.getId()), Set.of(cinder.getId(), dusk.getId()));

        generateMatchups(competition);

        assertThat(drafts(competition)).hasSize(2);
        for (Matchup m : drafts(competition)) {
            assertThat(pastPairs).doesNotContain(Set.of(m.getDuelist1().getId(), m.getDuelist2().getId()));
        }
    }

    // Story 30 (acceptance criteria): a repeat is used when no new opponent is left in the pool
    @Test
    void repeatOpponentIsUsedWhenNoNewOneIsLeft() throws Exception {
        Competition competition = competitionIn(2, Phase.ANIMATING, 3);
        Duelist ash = entrant(competition, "Ash");
        Duelist blaze = entrant(competition, "Blaze");
        roundDuel(competition, 1, ash, blaze);

        generateMatchups(competition);

        assertThat(drafts(competition)).hasSize(1);
        assertThat(duelistIdsIn(drafts(competition))).containsExactlyInAnyOrder(ash.getId(), blaze.getId());
    }

    // Story 30 (postconditions): submitting without a draft creates no duel pages
    @Test
    void submittingWithoutADraftIsRefused() throws Exception {
        Competition competition = competitionIn(1, Phase.ANIMATING, 3);
        entrant(competition, "Ash");
        entrant(competition, "Blaze");

        submitMatchups(competition)
            .andExpect(flash().attribute("error", "No draft matchups. Generate matchups first."));

        assertThat(duelRepo.findByCompetitionIdOrderByRoundnum(competition.getId())).isEmpty();
    }
}
