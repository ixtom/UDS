package com.ixtom.uds.controller;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import com.ixtom.uds.dto.ChallengeDuelistRequest;
import com.ixtom.uds.dto.EditDuelistRequest;
import com.ixtom.uds.model.Competition;
import com.ixtom.uds.model.CompetitionEntry;
import com.ixtom.uds.model.Duel;
import com.ixtom.uds.model.Duelist;
import com.ixtom.uds.model.UserAuthPrincipal;
import com.ixtom.uds.model.UserProfile;
import com.ixtom.uds.repository.CompetitionEntryRepository;
import com.ixtom.uds.repository.DuelRepository;
import com.ixtom.uds.repository.DuelistRepository;
import com.ixtom.uds.repository.UserProfileRepository;
import com.ixtom.uds.service.ImageUpload;
import com.ixtom.uds.service.UserImageService;
import com.ixtom.uds.utils.SocialLink;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@Controller
@RequestMapping("/duelist")
public class DuelistController {

    @Value("${uds.portraits.cloud-name}")
    private String portraitCloud;

    @Value("${uds.portraits.upload-preset}")
    private String portraitPreset;

    @Autowired
    private DuelRepository duelRepo;

    @Autowired
    private CompetitionEntryRepository competitionEntryRepo;

    @Autowired
    private DuelistRepository duelistRepo;

    @Autowired
    private UserProfileRepository userProfileRepo;

    @Autowired
    private UserImageService images;

    @GetMapping("/{id:[0-9]+}")
    public String viewDuelist(@PathVariable Long id, Model model, @AuthenticationPrincipal UserAuthPrincipal principal) {
        Duelist duelist = getDuelist(id);
        List<Duel> duels = duelRepo.findByDuelist(id);

        model.addAttribute("duelist", duelist);
        model.addAttribute("isOwner", principal != null && duelist.getOwner().getId().equals(principal.getId()));
        model.addAttribute("duelHistory", duels);
        model.addAttribute("competitionHistory", competitionHistory(id, duels));

        return "duelist/view";
    }

    private List<CompetitionHistoryItem> competitionHistory(Long duelistId, List<Duel> duels) {
        Map<Long, CompetitionHistoryItem> history = new TreeMap<>(Comparator.reverseOrder());
        for (Duel duel : duels) {
            Competition competition = duel.getCompetition();
            if (competition != null) {
                history.putIfAbsent(competition.getId(), new CompetitionHistoryItem(competition, true));
            }
        }
        for (CompetitionEntry entry : competitionEntryRepo.findByDuelistId(duelistId)) {
            Competition competition = entry.getCompetition();
            history.putIfAbsent(competition.getId(), new CompetitionHistoryItem(competition, false));
        }
        return List.copyOf(history.values());
    }

    public record CompetitionHistoryItem(Competition competition, boolean hasMatchup) {}

    @GetMapping("/{id:[0-9]+}/edit")
    public String getEditDuelist(@PathVariable Long id, @AuthenticationPrincipal UserAuthPrincipal principal, Model model, HttpServletResponse response) {
        Duelist duelist = getDuelist(id);

        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        } else if (!duelist.getOwner().getId().equals(principal.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        String demo = duelist.getDemo();
        if (!demo.isEmpty()) {
            demo = "youtu.be/" + demo;
        }

        model.addAttribute("editDuelistRequest", new EditDuelistRequest(duelist.getName(), duelist.getTitle(), duelist.getDescription(), demo));
        populatePortraitEditor(model, duelist);

        return "duelist/edit";
    }

    @PostMapping("/{id:[0-9]+}/edit")
    @Transactional
    public String editDuelist(@PathVariable Long id, @Valid @ModelAttribute EditDuelistRequest req, BindingResult bindingResult, @AuthenticationPrincipal UserAuthPrincipal principal, Model model, HttpServletResponse response) {
        Duelist duelist = getDuelist(id);

        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        } else if (!duelist.getOwner().getId().equals(principal.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        String videoId = SocialLink.YOUTUBE_VIDEO.extractId(req.demoVideo());
        if (videoId == null) { // url was blank
            videoId = "";
        }

        if (bindingResult.hasErrors()) {
            populatePortraitEditor(model, duelist);
            return "duelist/edit";
        }

        duelist.setName(req.name());
        duelist.setTitle(req.title());
        duelist.setDescription(req.description());
        duelist.setDemo(videoId);

        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        return "redirect:/duelist/" + id;
    }

    private void populatePortraitEditor(Model model, Duelist duelist) {
        model.addAttribute("duelistId", duelist.getId());
        model.addAttribute("portraitUrl", duelist.getPortraitUrl());
        model.addAttribute("portraitCloud", portraitCloud);
        model.addAttribute("portraitPreset", portraitPreset);
    }

    @GetMapping("/{id:[0-9]+}/challenge")
    public String getChallengeDuelist(@PathVariable Long id, @AuthenticationPrincipal UserAuthPrincipal principal, Model model) {
        Duelist duelist = getDuelist(id);

        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        } else if (duelist.getOwner().getId().equals(principal.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Can't duel self");
        }

        // UserProfile profile = userProfileRepo.findById(principal.getId()).get();
        // check if user has duelists

        model.addAttribute("duelists", duelistRepo.findByOwnerIdOrderByNameAsc(principal.getId()));
        model.addAttribute("challengeDuelistRequest", new ChallengeDuelistRequest(null));

        return "duelist/challenge";
    }

    @PostMapping("/{id:[0-9]+}/challenge")
    public String challengeDuelist(@PathVariable Long id, @AuthenticationPrincipal UserAuthPrincipal principal, @Valid @ModelAttribute ChallengeDuelistRequest req, BindingResult bindingResult, Model model) {
        Duelist duelist = getDuelist(id);

        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        } else if (duelist.getOwner().getId().equals(principal.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Can't duel self");
        }

        Duelist selectedDuelist = null;
        if (req.duelistId() != null) {
            selectedDuelist = duelistRepo.findById(req.duelistId()).orElse(null);
            if (selectedDuelist == null) {
                bindingResult.rejectValue("duelistId", "invalid", "Duelist does not exist");
            } else if (!selectedDuelist.getOwner().getId().equals(principal.getId())) {
                bindingResult.rejectValue("duelistId", "invalid", "You dont own this duelist");
            }
        }

        if (bindingResult.hasErrors()) {
            model.addAttribute("duelists", duelistRepo.findByOwnerIdOrderByNameAsc(principal.getId()));
            return "duelist/challenge";
        }

        Duel duel = duelRepo.save(new Duel(duelist, selectedDuelist));

        return "redirect:/duelpage/" + duel.getId();
    }

    @GetMapping("/create")
    public String getCreateDuelist(@AuthenticationPrincipal UserAuthPrincipal principal, Model model) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        model.addAttribute("createDuelistRequest", new EditDuelistRequest(null, null, null, null));
        populateCreatePortrait(model, null);

        return "duelist/create";
    }

    @PostMapping("/create")
    public String createDuelist(@Valid @ModelAttribute(value = "createDuelistRequest") EditDuelistRequest req, BindingResult bindingResult,
            @RequestParam(name = "portraitUrl", required = false) String portraitUrl,
            @AuthenticationPrincipal UserAuthPrincipal principal, Model model, HttpServletResponse response) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }

        String videoId = SocialLink.YOUTUBE_VIDEO.extractId(req.demoVideo());
        if (videoId == null) {
            videoId = "";
        }

        // Optional portrait, uploaded in the browser through the same Cloudinary widget as the edit page
        String portrait = portraitUrl == null || portraitUrl.isBlank() ? null : portraitUrl.strip();
        if (portrait != null) {
            try {
                images.validateUploadUrl(portrait);
            } catch (ImageUpload.InvalidImage ex) {
                bindingResult.reject("portrait.invalid", ex.getMessage());
                portrait = null;
            }
        }

        if (bindingResult.hasErrors()) {
            populateCreatePortrait(model, portrait);
            return "duelist/create";
        }

        UserProfile profile = userProfileRepo.findById(principal.getId()).get();

        Duelist duelist = new Duelist(req.name(), req.title(), req.description(), videoId, portrait);
        duelist.setOwner(profile);
        duelist = duelistRepo.save(duelist);

        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        return "redirect:/duelist/" + duelist.getId();
    }

    private void populateCreatePortrait(Model model, String portraitUrl) {
        model.addAttribute("portraitUrl", portraitUrl);
        model.addAttribute("portraitCloud", portraitCloud);
        model.addAttribute("portraitPreset", portraitPreset);
    }

    private Duelist getDuelist(long id) {
        return duelistRepo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
