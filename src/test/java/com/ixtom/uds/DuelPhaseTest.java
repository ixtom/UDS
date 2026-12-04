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

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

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

    // Reconstruct the schedule using only the fields read by the deployed application.
    private Competition deployedSchedule(Competition saved) {
        Instant anchor = em.createQuery("select c.scheduleStart from Competition c where c.id = :id", Instant.class)
            .setParameter("id", saved.getId()).getSingleResult();
        Competition deployed = new Competition(saved.getTitle(), anchor, saved.getRounds(), saved.getAnimationDays());
        deployed.setVotingDays(saved.getVotingDays());
        deployed.setRoundsFinished(saved.getRoundsFinished());
        return deployed;
    }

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
        Instant originalStart = competitionRepo.findById(competition.getId()).orElseThrow().getStart();

        mvc.perform(get("/duelpage/" + duel.getId()))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString(ASH_EMBED))))
            .andExpect(content().string(containsString("Animations are hidden until voting opens.")));

        UserAuth admin = createUser("admin", Role.ADMIN);
        String manage = "/admin/competitions/" + competition.getId();
        mvc.perform(get(manage).cookie(login(admin.getEmail(), PASSWORD)))
            .andExpect(content().string(containsString("End current phase")));
        mvc.perform(post(manage + "/end-phase").param("round", "1").param("phase", "ANIMATING")
                .with(as(admin)).with(csrf()))
            .andExpect(redirectedUrl(manage));
        flushAndClear();

        Competition c = competitionRepo.findById(competition.getId()).orElseThrow();
        assertThat(c.currentPhase()).isEqualTo(Phase.VOTING);
        assertThat(c.roundStart(1)).isEqualTo(originalStart);
        assertThat(deployedSchedule(c).currentPhase()).isEqualTo(Phase.VOTING);
        assertThat(deployedSchedule(c).phaseEnd()).isEqualTo(c.phaseEnd());
        Duel d = duelRepo.findById(duel.getId()).orElseThrow();
        assertThat(d.getStartDate()).isEqualTo(c.votingStart(1));
        assertThat(d.getEndDate()).isEqualTo(c.votingStart(1).plus(c.getVotingDays(), ChronoUnit.DAYS));
        mvc.perform(post(manage + "/end-phase").param("round", "1").param("phase", "ANIMATING")
                .with(as(admin)).with(csrf()))
            .andExpect(flash().attributeExists("error"));
        assertThat(c.currentPhase()).isEqualTo(Phase.VOTING);

        mvc.perform(get("/duelpage/" + duel.getId()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(ASH_EMBED)))
            .andExpect(content().string(not(containsString("Animations are hidden until voting opens."))));
    }

    @Test
    void endingVotingClosesTheDuelsAndAllowsTheRoundToFinish() throws Exception {
        submittedDuelIn(Phase.VOTING);
        UserAuth admin = createUser("admin", Role.ADMIN);
        String manage = "/admin/competitions/" + competition.getId();
        flushAndClear();
        mvc.perform(post(manage + "/end-phase").param("round", "1").param("phase", "VOTING")
                .with(as(admin)).with(csrf()))
            .andExpect(redirectedUrl(manage));
        flushAndClear();

        Competition saved = competitionRepo.findById(competition.getId()).orElseThrow();
        assertThat(saved.currentPhase()).isEqualTo(Phase.AWAITING_FINISH);
        assertThat(deployedSchedule(saved).currentPhase()).isEqualTo(Phase.AWAITING_FINISH);
        assertThat(duelRepo.findById(duel.getId()).orElseThrow().getEndDate()).isEqualTo(saved.votingEnd(1));
        mvc.perform(get(manage).cookie(login(admin.getEmail(), PASSWORD)))
            .andExpect(content().string(not(containsString("End current phase"))));
        mvc.perform(post(manage + "/finish").with(as(admin)).with(csrf()))
            .andExpect(redirectedUrl(manage));
        assertThat(saved.currentRound()).isEqualTo(2);
        assertThat(saved.currentPhase()).isEqualTo(Phase.ANIMATING);
        assertThat(saved.roundStart(2)).isEqualTo(saved.votingEnd(1));
        assertThat(deployedSchedule(saved).phaseEnd()).isEqualTo(saved.phaseEnd());
    }

    @Test
    void remoteAdminCannotSeeOrInvokeLocalPhaseControls() throws Exception {
        submittedDuelIn(Phase.ANIMATING);
        UserAuth admin = createUser("admin", Role.ADMIN);
        String manage = "/admin/competitions/" + competition.getId();
        RequestPostProcessor remote = request -> {
            request.setRemoteAddr("192.0.2.10");
            return request;
        };
        mvc.perform(get(manage).cookie(login(admin.getEmail(), PASSWORD)).with(remote))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("End current phase"))));
        mvc.perform(post(manage + "/end-phase").param("round", "1").param("phase", "ANIMATING")
                .with(as(admin)).with(csrf()).with(remote))
            .andExpect(status().isForbidden());
        mvc.perform(post(manage + "/start").with(as(admin)).with(csrf()).with(remote))
            .andExpect(status().isForbidden());
    }

    @Test
    void regularUserCannotManageOrEndAPhase() throws Exception {
        submittedDuelIn(Phase.ANIMATING);
        String manage = "/admin/competitions/" + competition.getId();
        mvc.perform(get(manage).with(as(ashOwner))).andExpect(status().isForbidden());
        mvc.perform(get("/competitions/" + competition.getId()).cookie(login(ashOwner.getEmail(), PASSWORD)))
            .andExpect(content().string(not(containsString("End current phase"))));
        mvc.perform(post(manage + "/end-phase").param("round", "1").param("phase", "ANIMATING")
                .with(as(ashOwner)).with(csrf()))
            .andExpect(status().isForbidden());
        flushAndClear();
        assertThat(competitionRepo.findById(competition.getId()).orElseThrow().currentPhase())
            .isEqualTo(Phase.ANIMATING);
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
