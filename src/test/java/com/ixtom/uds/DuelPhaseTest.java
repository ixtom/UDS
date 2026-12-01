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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.UserAuth.Role;

/**
 * Story 31, phases half: what competitors, administrators and the public can do with a duel
 * during the animating and voting phases.
 */
class DuelPhaseTest extends CompetitionRoundTest {

    private static final String ASH_VIDEO = "dQw4w9WgXcQ";
    private static final String ASH_EMBED = "youtube-nocookie.com/embed/" + ASH_VIDEO;

    private Competition competition;
    private Duelist ash;
    private Duel duel;
    private UserAuth ashOwner;

    /** Round 1 in the given phase, with one duel page (Ash vs Blaze) where Ash has submitted a video. */
    private void submittedDuelIn(Phase phase) {
        competition = competitionIn(1, phase, 3);
        ash = entrant(competition, "Ash");
        ashOwner = userAuthRepo.findByEmail("ash_owner@example.com").orElseThrow();
        duel = roundDuel(competition, 1, ash, entrant(competition, "Blaze"));
        duel.setVideoid1(ASH_VIDEO);
        duelRepo.save(duel);
    }

    // Story 31, Success row: open a duel with a submitted video as a guest before voting, and again when voting starts -> hidden first, shown second
    @Test
    void animationIsHiddenFromGuestsUntilVotingOpens() throws Exception {
        submittedDuelIn(Phase.ANIMATING);
        flushAndClear();

        mvc.perform(get("/duelpage/" + duel.getId()))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString(ASH_EMBED))))
            .andExpect(content().string(containsString("Animations are hidden until voting opens.")));

        // the animating phase ends: move the competition and its duel forward to the voting phase
        Competition c = competitionRepo.findById(competition.getId()).orElseThrow();
        c.setStart(c.getStart().minus(ANIMATION_DAYS, ChronoUnit.DAYS));
        Duel d = duelRepo.findById(duel.getId()).orElseThrow();
        d.setStartDate(c.votingStart(1));
        d.setEndDate(c.votingEnd(1));
        flushAndClear();

        mvc.perform(get("/duelpage/" + duel.getId()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(ASH_EMBED)))
            .andExpect(content().string(not(containsString("Animations are hidden until voting opens."))));
    }

    // Story 31 (acceptance criteria): before voting opens, the competitors and administrators can see submitted videos
    @Test
    void competitorsAndAdminsSeeVideosBeforeVoting() throws Exception {
        submittedDuelIn(Phase.ANIMATING);
        UserAuth blazeOwner = userAuthRepo.findByEmail("blaze_owner@example.com").orElseThrow();
        UserAuth admin = createUser("keith_admin", Role.ADMIN);
        UserAuth spectator = createUser("spectator");
        flushAndClear();

        for (UserAuth allowed : new UserAuth[] {ashOwner, blazeOwner, admin}) {
            mvc.perform(get("/duelpage/" + duel.getId()).with(as(allowed)))
                .andExpect(content().string(containsString(ASH_EMBED)));
        }
        mvc.perform(get("/duelpage/" + duel.getId()).with(as(spectator)))
            .andExpect(content().string(not(containsString(ASH_EMBED))));
    }

    // Story 31 (acceptance criteria): competitors can still change their submission during the animating phase
    @Test
    void competitorCanEditSubmissionWhileAnimating() throws Exception {
        submittedDuelIn(Phase.ANIMATING);
        flushAndClear();

        mvc.perform(post("/duel/" + duel.getId() + "/edit")
                .param("video", "https://youtu.be/9bZkp7q19f0")
                .param("banner", "")
                .param("title", "")
                .param("description", "")
                .with(as(ashOwner))
                .with(csrf()))
            .andExpect(redirectedUrl("/duelpage/" + duel.getId()));

        flushAndClear();
        assertThat(duelRepo.findById(duel.getId()).orElseThrow().getVideoid1()).isEqualTo("9bZkp7q19f0");
    }

    // Story 31, Failure row: try to edit a submission after voting starts -> the app rejects the late edit
    @Test
    void editAfterVotingStartsIsRejected() throws Exception {
        submittedDuelIn(Phase.VOTING);
        flushAndClear();

        mvc.perform(post("/duel/" + duel.getId() + "/edit")
                .param("video", "https://youtu.be/9bZkp7q19f0")
                .param("banner", "")
                .param("title", "Late change")
                .param("description", "")
                .with(as(ashOwner))
                .with(csrf()))
            .andExpect(redirectedUrl("/duelpage/" + duel.getId()))
            .andExpect(flash().attribute("error", "Uploads for this round are closed."));

        flushAndClear();
        Duel saved = duelRepo.findById(duel.getId()).orElseThrow();
        assertThat(saved.getVideoid1()).isEqualTo(ASH_VIDEO);
        assertThat(saved.getTitle()).isNull();
    }

    // Story 31 (acceptance criteria): votes are only accepted once voting opens
    @Test
    void voteBeforeVotingOpensIsRejected() throws Exception {
        submittedDuelIn(Phase.ANIMATING);
        UserAuth spectator = createUser("spectator");
        flushAndClear();

        mvc.perform(post("/duelpage/" + duel.getId())
                .param("storyWinner", ash.getId().toString())
                .with(as(spectator))
                .with(csrf()))
            .andExpect(status().isBadRequest());

        assertThat(voteRepo.findByDuelId(duel.getId())).isEmpty();
    }
}
