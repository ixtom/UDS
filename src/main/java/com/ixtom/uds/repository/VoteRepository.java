package com.ixtom.uds.repository;

import com.ixtom.uds.model.Vote;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoteRepository extends JpaRepository<Vote, Long> {
    Optional<Vote> findByDuelIdAndVoterId(Long duelId, Long voterId);
    List<Vote> findByDuelId(Long duelId);
    
    long countByDuelIdAndStoryWinner(Long duelId, Long duelistId);
    long countByDuelIdAndAnimationWinner(Long duelId, Long duelistId);
    long countByDuelIdAndCompletenessWinner(Long duelId, Long duelistId);
    long countByDuelIdAndArtWinner(Long duelId, Long duelistId);
    long countByDuelIdAndEntertainmentWinner(Long duelId, Long duelistId);
}
