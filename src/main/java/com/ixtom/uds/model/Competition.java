package com.ixtom.uds.model;

import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "Competition")
public class Competition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    private String title;

    // Older deployments derive every phase from this column and the configured round lengths.
    @Column(name = "start")
    private Instant scheduleStart;

    // Set on the first early close so moving the shared schedule preserves round history locally.
    private Instant actualStart;

    private int rounds;

    @Column(columnDefinition = "integer default 0")
    private int roundsFinished = 0;

    @Column(columnDefinition = "integer default 28")
    private int animationDays = 28;

    @Column(columnDefinition = "integer default 7")
    private int votingDays = 7;

    @Embeddable
    public record VotingWindow(Instant opensAt, Instant closesAt) {}

    @ElementCollection
    @MapKeyColumn(name = "round_number")
    private Map<Integer, VotingWindow> adjustedWindows = new HashMap<>();

    @OneToMany(mappedBy = "competition")
    private List<CompetitionEntry> participants = new ArrayList<>();

    public Competition() {}

    public Competition(String title, Instant start, int rounds) {
        this.title = title;
        this.scheduleStart = start;
        this.rounds = rounds;
    }

    public Competition(String title, Instant start, int rounds, int animationDays) {
        this.title = title;
        this.scheduleStart = start;
        this.rounds = rounds;
        this.animationDays = animationDays;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Instant getStart() {
        return actualStart != null ? actualStart : scheduleStart;
    }

    public void setStart(Instant start) {
        this.scheduleStart = start;
        this.actualStart = null;
    }

    public int getRounds() {
        return rounds;
    }

    public void setRounds(int rounds) {
        this.rounds = rounds;
    }

    public int getRoundsFinished() {
        return roundsFinished;
    }

    public void setRoundsFinished(int roundsFinished) {
        this.roundsFinished = roundsFinished;
    }

    public int getAnimationDays() {
        return animationDays;
    }

    public void setAnimationDays(int days) {
        this.animationDays = days;
    }

    public int getVotingDays(){
        return votingDays;
    }

    public void setVotingDays(int days) {
        this.votingDays = days;
    }

    public List<CompetitionEntry> getParticipants() {
        return participants;
    }

    public int getMaxParticipants() {
        // each round, exactly half of the participants get eliminated except for the first one
        return 1 << (rounds - 1);
    }

    public boolean started() {
        return getStart() != null && !getStart().isAfter(Instant.now());
    }

    public boolean startNow() {
        Instant now = Instant.now();
        if (roundsFinished != 0 || currentPhase(now) != Phase.NOT_STARTED) {
            return false;
        }
        setStart(now);
        return true;
    }

    public int roundDuration() {
        return animationDays + votingDays;
    }

    public Instant roundStart(int round) {
        // An early close shifts every later round. Use the latest preceding adjustment as the anchor.
        int firstRound = 1;
        Instant firstStart = getStart();
        for (var entry : adjustedWindows.entrySet()) {
            int adjustedRound = entry.getKey();
            if (adjustedRound < round && adjustedRound >= firstRound) {
                firstRound = adjustedRound + 1;
                firstStart = entry.getValue().closesAt();
            }
        }
        return firstStart.plus((long) (round - firstRound) * roundDuration(), ChronoUnit.DAYS);
    }

    public Instant votingStart(int round) {
        VotingWindow window = adjustedWindows.get(round);
        return window == null ? roundStart(round).plus(animationDays, ChronoUnit.DAYS) : window.opensAt();
    }

    public Instant votingEnd(int round) {
        VotingWindow window = adjustedWindows.get(round);
        return window == null ? votingStart(round).plus(votingDays, ChronoUnit.DAYS) : window.closesAt();
    }

    public int competitionDuration() {
        return rounds * (roundDuration());
    }

    public Instant competitionEnd() {
        return votingEnd(rounds);
    }

    public int currentRound() {
        return Math.min(roundsFinished + 1, rounds);
    }

    public enum Phase {
        NOT_STARTED, ANIMATING, VOTING, AWAITING_FINISH, FINISHED
    }

    public Phase currentPhase() {
        return currentPhase(Instant.now());
    }

    private Phase currentPhase(Instant now) {
        if (getStart() == null || now.isBefore(getStart())) {
            return Phase.NOT_STARTED;
        }
        if (roundsFinished >= rounds) {
            return Phase.FINISHED;
        }
        int round = roundsFinished + 1;
        if (now.isBefore(votingStart(round))) {
            return Phase.ANIMATING;
        }
        if (now.isBefore(votingEnd(round))) {
            return Phase.VOTING;
        }
        return Phase.AWAITING_FINISH;
    }

    public boolean endPhaseEarly(int round, Phase phase) {
        Instant now = Instant.now();
        if (round != currentRound() || phase != currentPhase(now)) {
            return false;
        }

        VotingWindow window;
        switch (phase) {
            case ANIMATING -> window = new VotingWindow(now, now.plus(votingDays, ChronoUnit.DAYS));
            case VOTING -> window = new VotingWindow(votingStart(round), now);
            default -> { return false; }
        }
        adjustedWindows.put(round, window);
        actualStart = getStart();
        scheduleStart = window.closesAt().minus((long) round * roundDuration(), ChronoUnit.DAYS);
        return true;
    }

    public Instant phaseEnd() {
        int round = currentRound();
        return switch (currentPhase()) {
            case NOT_STARTED -> getStart();
            case ANIMATING -> votingStart(round);
            case VOTING -> votingEnd(round);
            case AWAITING_FINISH, FINISHED -> null;
        };
    }

}
