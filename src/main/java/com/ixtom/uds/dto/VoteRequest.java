package com.ixtom.uds.dto;


public record VoteRequest(
    Long storyWinner,
    Long animationWinner,
    Long completenessWinner,
    Long artWinner,
    Long entertainmentWinner
) {}
