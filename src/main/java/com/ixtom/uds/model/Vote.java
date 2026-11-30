package com.ixtom.uds.model;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity 
@Table(
    name = "votes", uniqueConstraints = @UniqueConstraint(columnNames = {"duel_id", "voter_id"})
)
public class Vote {
    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "duel_id", nullable = false)
    private Duel duel;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "voter_id", nullable = false)
    private UserProfile voter;

    private Long storyWinner;
    private Long animationWinner;
    private Long completenessWinner;
    private Long artWinner;
    private Long entertainmentWinner;
    public Long getId() {
        return id;
    }
    public void setId(Long id) {
        this.id = id;
    }
    public Duel getDuel() {
        return duel;
    }
    public void setDuel(Duel duel) {
        this.duel = duel;
    }
    public UserProfile getVoter() {
        return voter;
    }
    public void setVoter(UserProfile voter) {
        this.voter = voter;
    }
    public Long getStoryWinner() {
        return storyWinner;
    }
    public void setStoryWinner(Long storyWinner) {
        this.storyWinner = storyWinner;
    }
    public Long getAnimationWinner() {
        return animationWinner;
    }
    public void setAnimationWinner(Long animationWinner) {
        this.animationWinner = animationWinner;
    }
    public Long getCompletenessWinner() {
        return completenessWinner;
    }
    public void setCompletenessWinner(Long completenessWinner) {
        this.completenessWinner = completenessWinner;
    }
    public Long getArtWinner() {
        return artWinner;
    }
    public void setArtWinner(Long artWinner) {
        this.artWinner = artWinner;
    }
    public Long getEntertainmentWinner() {
        return entertainmentWinner;
    }
    public void setEntertainmentWinner(Long entertainmentWinner) {
        this.entertainmentWinner = entertainmentWinner;
    }
    
}
