package com.ixtom.uds.service;

import com.ixtom.uds.model.CompetitionEntry;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.repository.CompetitionEntryRepository;
import com.ixtom.uds.repository.DuelRepository;
import com.ixtom.uds.repository.VoteRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DuelScoringService {

    @Autowired private DuelRepository duelRepo;
    @Autowired private VoteRepository voteRepo;
    @Autowired private CompetitionEntryRepository entryRepo;

    @Scheduled(fixedRate = 60000)
    @Transactional
    public void scoreExpiredDuels() {
        List<Duel> expired = duelRepo.findByEndDateBeforeAndScoredFalse(Instant.now());
        for (Duel duel : expired) {
            finalizeDuelIfEnded(duel);
        }
    }

    @Transactional
    public void finalizeDuelIfEnded(Duel duel) {
        if (duel.isScored()
                || duel.getEndDate() == null
                || Instant.now().isBefore(duel.getEndDate())
                || duel.getCompetition() == null
                || duel.getDuelist1() == null
                || duel.getDuelist2() == null) {
            return;
        }

        Long duelId = duel.getId();
        Long compId = duel.getCompetition().getId();
        Long d1Id = duel.getDuelist1().getId();
        Long d2Id = duel.getDuelist2().getId();

        int d1Points = 0;
        int d2Points = 0;

        long d1Story = voteRepo.countByDuelIdAndStoryWinner(duelId, d1Id);
        long d2Story = voteRepo.countByDuelIdAndStoryWinner(duelId, d2Id);
        if (d1Story > d2Story) d1Points++;
        else if (d2Story > d1Story) d2Points++;

        long d1Animation = voteRepo.countByDuelIdAndAnimationWinner(duelId, d1Id);
        long d2Animation = voteRepo.countByDuelIdAndAnimationWinner(duelId, d2Id);
        if (d1Animation > d2Animation) d1Points++;
        else if (d2Animation > d1Animation) d2Points++;

        long d1Completeness = voteRepo.countByDuelIdAndCompletenessWinner(duelId, d1Id);
        long d2Completeness = voteRepo.countByDuelIdAndCompletenessWinner(duelId, d2Id);
        if (d1Completeness > d2Completeness) d1Points++;
        else if (d2Completeness > d1Completeness) d2Points++;

        long d1Art = voteRepo.countByDuelIdAndArtWinner(duelId, d1Id);
        long d2Art = voteRepo.countByDuelIdAndArtWinner(duelId, d2Id);
        if (d1Art > d2Art) d1Points++;
        else if (d2Art > d1Art) d2Points++;

        long d1Entertainment = voteRepo.countByDuelIdAndEntertainmentWinner(duelId, d1Id);
        long d2Entertainment = voteRepo.countByDuelIdAndEntertainmentWinner(duelId, d2Id);
        if (d1Entertainment > d2Entertainment) d1Points++;
        else if (d2Entertainment > d1Entertainment) d2Points++;

        final int finalD1Points = d1Points;
        final int finalD2Points = d2Points;

        entryRepo.findByCompetitionIdAndDuelistId(compId, d1Id).ifPresent(entry1 -> {
            entry1.setScore(entry1.getScore() + finalD1Points);
            entryRepo.save(entry1);
        });

        entryRepo.findByCompetitionIdAndDuelistId(compId, d2Id).ifPresent(entry2 -> {
            entry2.setScore(entry2.getScore() + finalD2Points);
            entryRepo.save(entry2);
        });

        duel.setScored(true);
        duelRepo.save(duel);
    }
}