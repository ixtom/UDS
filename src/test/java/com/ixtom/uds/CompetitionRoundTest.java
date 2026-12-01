package com.ixtom.uds;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Autowired;

import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.Competition.Phase;
import com.ixtom.uds.model.CompetitionEntry;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuth;
import com.ixtom.uds.model.Vote;
import com.ixtom.uds.repository.MatchupRepository;
import com.ixtom.uds.repository.VoteRepository;

/**
 * Shared setup for the Iteration 3 competition-round stories (27-31). Competitions here use
 * 7 animation days and the fixed 7 voting days, so every round lasts 14 days. Instead of
 * waiting for time to pass, a test picks the round and phase it needs and the competition's
 * start date is moved into the past by the right amount.
 */
abstract class CompetitionRoundTest extends IntegrationTest {

    protected static final int ANIMATION_DAYS = 7;
    protected static final int ROUND_DAYS = ANIMATION_DAYS + 7;

    @Autowired protected VoteRepository voteRepo;
    @Autowired protected MatchupRepository matchupRepo;

    /** A competition whose given round is in the given phase right now; earlier rounds are finished. */
    protected Competition competitionIn(int round, Phase phase, int rounds) {
        long daysIntoRound = switch (phase) {
            case ANIMATING -> 1;
            case VOTING -> ANIMATION_DAYS + 1;
            case AWAITING_FINISH -> ROUND_DAYS + 1;
            default -> throw new IllegalArgumentException("Use a future start date for " + phase);
        };
        Instant start = Instant.now().minus((round - 1L) * ROUND_DAYS + daysIntoRound, ChronoUnit.DAYS);
        Competition competition = new Competition("Winter Showdown", start, rounds, ANIMATION_DAYS);
        competition.setRoundsFinished(round - 1);
        return competitionRepo.save(competition);
    }

    /** Creates a user named after the duelist ("Ash" is owned by "ash_owner") and enters the duelist. */
    protected Duelist entrant(Competition competition, String name) {
        Duelist duelist = createDuelist(createUser(name.toLowerCase() + "_owner"), name);
        enter(competition, duelist);
        return duelist;
    }

    protected Duelist entrantWithScore(Competition competition, String name, int score) {
        Duelist duelist = entrant(competition, name);
        CompetitionEntry entry = entryOf(competition, duelist);
        entry.setScore(score);
        competitionEntryRepo.save(entry);
        return duelist;
    }

    protected CompetitionEntry entryOf(Competition competition, Duelist duelist) {
        return competitionEntryRepo.findByCompetitionIdAndDuelistId(competition.getId(), duelist.getId()).orElseThrow();
    }

    /** A duel page for the round, with the same voting window the app gives it on Submit matchups. */
    protected Duel roundDuel(Competition competition, int round, Duelist duelist1, Duelist duelist2) {
        Duel duel = new Duel(competition, round, duelist1, duelist2);
        duel.setStartDate(competition.votingStart(round));
        duel.setEndDate(competition.votingEnd(round));
        return duelRepo.save(duel);
    }

    /** Saves a ballot directly, for tests that need votes to already exist. */
    protected Vote ballot(Duel duel, UserAuth voter, Duelist story, Duelist animation, Duelist completeness,
            Duelist art, Duelist entertainment) {
        Vote vote = new Vote();
        vote.setDuel(duel);
        vote.setVoter(voter.getProfile());
        vote.setStoryWinner(story.getId());
        vote.setAnimationWinner(animation.getId());
        vote.setCompletenessWinner(completeness.getId());
        vote.setArtWinner(art.getId());
        vote.setEntertainmentWinner(entertainment.getId());
        return voteRepo.save(vote);
    }

    protected Vote ballot(Duel duel, UserAuth voter, Duelist allCategories) {
        return ballot(duel, voter, allCategories, allCategories, allCategories, allCategories, allCategories);
    }
}
