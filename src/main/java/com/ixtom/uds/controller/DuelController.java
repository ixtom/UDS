package com.ixtom.uds.controller;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.ixtom.uds.dto.EditDuelRequest;
import com.ixtom.uds.dto.VoteRequest;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.UserAuthPrincipal;
import com.ixtom.uds.model.UserProfile;
import com.ixtom.uds.model.Vote;
import com.ixtom.uds.repository.DuelRepository;
import com.ixtom.uds.repository.UserProfileRepository;
import com.ixtom.uds.repository.VoteRepository;
import com.ixtom.uds.service.DuelScoringService;
import com.ixtom.uds.utils.SocialLink;

import jakarta.validation.Valid;

@Controller
public class DuelController {

    @Autowired
    private DuelRepository duelRepo;
    @Autowired 
    private DuelScoringService duelScoringService;
    @Autowired
    private UserProfileRepository userProfileRepo;
    @Autowired 
    private VoteRepository voteRepo;

    @GetMapping("/duelpage/{id}")
    public String duelPage(@PathVariable Long id, Model model,  @AuthenticationPrincipal UserAuthPrincipal principal) {
        Duel duel = getDuel(id);
        duelScoringService.finalizeDuelIfEnded(duel);
        
        model.addAttribute("duel", duel);
        model.addAttribute("isLoggedIn", principal != null);
        model.addAttribute("isVotingOpen", isVotingOpen(duel));

        boolean released = duel.getCompetition() == null || uploadsClosed(duel);
        boolean isOwner = isOwner(duel, principal);
        boolean isAdmin = principal != null && principal.hasRole("ADMIN");
        boolean votingOpen = isVotingOpen(duel);

        model.addAttribute("showVideos", released || isOwner || isAdmin);
        model.addAttribute("canEdit", isOwner && !released);
        model.addAttribute("canVote", principal != null && votingOpen && !isOwner);
        model.addAttribute("isOwner", isOwner);
        model.addAttribute("released", released);


        Vote vote = null;
        if (principal != null) {
            UserProfile voter = userProfileRepo.findById(principal.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
            vote = voteRepo.findByDuelIdAndVoterId(id, voter.getId()).orElse(null);
        }
        model.addAttribute("hasVoted", vote != null);
        model.addAttribute("voteRequest", vote == null
        ? new VoteRequest(null, null, null, null, null)
        : new VoteRequest(
                vote.getStoryWinner(),
                vote.getAnimationWinner(),
                vote.getCompletenessWinner(),
                vote.getArtWinner(),
                vote.getEntertainmentWinner()));
        Long d1Id = duel.getDuelist1() != null ? duel.getDuelist1().getId() : null;
        Long d2Id = duel.getDuelist2() != null ? duel.getDuelist2().getId() : null;

        model.addAttribute("d1StoryVotes", d1Id != null ? voteRepo.countByDuelIdAndStoryWinner(id, d1Id) : 0);
        model.addAttribute("d2StoryVotes", d2Id != null ? voteRepo.countByDuelIdAndStoryWinner(id, d2Id) : 0);

        model.addAttribute("d1AnimationVotes", d1Id != null ? voteRepo.countByDuelIdAndAnimationWinner(id, d1Id) : 0);
        model.addAttribute("d2AnimationVotes", d2Id != null ? voteRepo.countByDuelIdAndAnimationWinner(id, d2Id) : 0);

        model.addAttribute("d1CompletenessVotes", d1Id != null ? voteRepo.countByDuelIdAndCompletenessWinner(id, d1Id) : 0);
        model.addAttribute("d2CompletenessVotes", d2Id != null ? voteRepo.countByDuelIdAndCompletenessWinner(id, d2Id) : 0);

        model.addAttribute("d1ArtVotes", d1Id != null ? voteRepo.countByDuelIdAndArtWinner(id, d1Id) : 0);
        model.addAttribute("d2ArtVotes", d2Id != null ? voteRepo.countByDuelIdAndArtWinner(id, d2Id) : 0);

        model.addAttribute("d1EntertainmentVotes", d1Id != null ? voteRepo.countByDuelIdAndEntertainmentWinner(id, d1Id) : 0);
        model.addAttribute("d2EntertainmentVotes", d2Id != null ? voteRepo.countByDuelIdAndEntertainmentWinner(id, d2Id) : 0);

        return "duel/view";
    }
    
    @Transactional
    @PostMapping("/duelpage/{id}")
    public String submitVote(@PathVariable Long id, @ModelAttribute VoteRequest voteRequest,
        @AuthenticationPrincipal UserAuthPrincipal principal) {
    
    if (principal == null) {
        return "redirect:/login";
    }

    Duel duel = getDuelForUpdate(id);
    if(!isVotingOpen(duel)){
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Voting is closed");
    }

    if (isOwner(duel, principal)) {
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can't vote on your own duel");
    }
    
    UserProfile voter = userProfileRepo.findById(principal.getId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    Vote vote = voteRepo.findByDuelIdAndVoterId(id, voter.getId())
            .orElse(new Vote());

    vote.setVoter(voter);
    vote.setDuel(duel);
    vote.setStoryWinner(voteRequest.storyWinner());
    vote.setAnimationWinner(voteRequest.animationWinner());
    vote.setCompletenessWinner(voteRequest.completenessWinner());
    vote.setArtWinner(voteRequest.artWinner());
    vote.setEntertainmentWinner(voteRequest.entertainmentWinner());

    voteRepo.save(vote);
    return "redirect:/duelpage/" + id;
}

    @GetMapping("/duel/{id}/edit")
    public String getEditDuel(@PathVariable Long id, @AuthenticationPrincipal UserAuthPrincipal principal, Model model, RedirectAttributes redirect) {
        Duel duel = getDuel(id);
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        boolean leftSide;
        if (duel.getDuelist1().getOwner().getId().equals(principal.getId())) {
            leftSide = true;
        } else if (duel.getDuelist2().getOwner().getId().equals(principal.getId())) {
            leftSide = false;
        } else {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        if (uploadsClosed(duel)) {
            redirect.addFlashAttribute("error", "Uploads for this round are closed.");
            return "redirect:/duelpage/" + id;
        }

        String video = leftSide ? duel.getVideoid1() : duel.getVideoid2();
        if (!video.isEmpty()) {
            video = "youtu.be/" + video;
        }

        model.addAttribute("editDuelRequest",
            new EditDuelRequest(video, duel.getDuelBanner(), duel.getTitle(), duel.getDescription()));

        return "duel/edit";
    }

    @Transactional
    @PostMapping("/duel/{id}/edit")
    public String editDuel(@PathVariable Long id, @AuthenticationPrincipal UserAuthPrincipal principal, @Valid @ModelAttribute EditDuelRequest req, BindingResult bindingResult, RedirectAttributes redirect) {
        Duel duel = getDuelForUpdate(id);
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        boolean leftSide;
        if (duel.getDuelist1().getOwner().getId().equals(principal.getId())) {
            leftSide = true;
        } else if (duel.getDuelist2().getOwner().getId().equals(principal.getId())) {
            leftSide = false;
        } else {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        
        if (uploadsClosed(duel)) {
            redirect.addFlashAttribute("error", "Uploads for this round are closed.");
            return "redirect:/duelpage/" + id;
        }

        if (bindingResult.hasErrors()) {
            return "duel/edit";
        }

        String videoId = SocialLink.YOUTUBE_VIDEO.extractId(req.video());
        if (videoId == null) {
            videoId = "";
        }

        if (leftSide) {
            duel.setVideoid1(videoId);
        } else {
            duel.setVideoid2(videoId);
        }

        duel.setDuelBanner(req.banner());
        duel.setTitle(req.title());
        duel.setDescription(req.description());
        duelRepo.save(duel);

        return "redirect:/duelpage/" + id;
    }

    private Duel getDuel(Long id) {
        return duelRepo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private Duel getDuelForUpdate(Long id) {
        return duelRepo.findForUpdate(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private boolean uploadsClosed(Duel duel) {
        if (duel.getStartDate() == null) {
            return false;
        }
        return !Instant.now().isBefore(duel.getStartDate());
    }

    private boolean isOwner(Duel duel, UserAuthPrincipal principal) {
        if (principal == null) {
            return false;
        }
        Long me = principal.getId();
        return (duel.getUser1() != null && duel.getUser1().getId().equals(me))
            || (duel.getUser2() != null && duel.getUser2().getId().equals(me));
    }

    private boolean isVotingOpen(Duel duel){
        if(duel == null){
            return false;
        }

        Instant now = Instant.now();
        boolean afterStart = duel.getStartDate() == null || !now.isBefore(duel.getStartDate());
        boolean beforeEnd = duel.getEndDate() == null || now.isBefore(duel.getEndDate());
        return afterStart && beforeEnd;
    }
}
