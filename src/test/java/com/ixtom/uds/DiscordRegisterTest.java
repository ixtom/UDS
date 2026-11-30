package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.ixtom.uds.dto.DiscordUserDataResponse;
import com.ixtom.uds.repository.AccountLinkRepository;
import com.ixtom.uds.service.DiscordService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Story 24 failure rows. Discord is mocked the same way as in LinkDiscordTest, so no request
 * leaves the machine. The Discord user "newcomer" (ID 42) has never been linked to UDS.
 */
class DiscordRegisterTest extends IntegrationTest {

    @MockitoSpyBean private DiscordService discordService;
    @MockitoSpyBean private OAuth2AuthorizedClientRepository authorizedClientRepository;
    @Autowired private ClientRegistrationRepository clientRegistrationRepository;
    @Autowired private AccountLinkRepository accountLinkRepo;

    private static final DiscordUserDataResponse NEWCOMER =
        new DiscordUserDataResponse(42, "newcomer@example.com", "newcomer", null, true);

    @BeforeEach
    void discordApprovesAsNewcomer() {
        doReturn(NEWCOMER).when(discordService).getUserData();

        OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "test-access-token",
            Instant.now(), Instant.now().plusSeconds(3600), Set.of("identify", "email"));
        OAuth2AuthorizedClient client = new OAuth2AuthorizedClient(
            clientRegistrationRepository.findByRegistrationId("discord"), "newcomer", token);
        doReturn(client).when(authorizedClientRepository)
            .loadAuthorizedClient(eq("discord"), any(Authentication.class), any(HttpServletRequest.class));
    }

    // Story 24, Failure row: submit a Discord registration with an email already in use -> duplicate email error, no second account
    @Test
    void discordRegistrationWithUsedEmailIsRejected() throws Exception {
        createUser("existing"); // existing@example.com
        long accountsBefore = userAuthRepo.count();

        mvc.perform(post("/register/discord")
                .param("email", "existing@example.com")
                .param("username", "newcomer")
                .param("cf-turnstile-response", VALID_TURNSTILE_TOKEN)
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(view().name("auth/oauth_register"))
            .andExpect(model().attributeHasFieldErrorCode("oauthRegisterRequest", "email", "register.email.already_exists"))
            .andExpect(content().string(containsString("An account with this email already exists")));

        assertThat(userAuthRepo.count()).isEqualTo(accountsBefore);
        assertThat(userProfileRepo.findByUsername("newcomer")).isEmpty();
        assertThat(accountLinkRepo.findByProviderAndExternalId("discord", "42")).isEmpty();
    }

    // Story 24 (acceptance criteria): UDS checks for a duplicate username before it creates the account
    @Test
    void discordRegistrationWithTakenUsernameIsRejected() throws Exception {
        createUser("newcomer"); // the Discord username is already a UDS username
        long accountsBefore = userAuthRepo.count();

        mvc.perform(post("/register/discord")
                .param("email", "newcomer.discord@example.com")
                .param("username", "newcomer")
                .param("cf-turnstile-response", VALID_TURNSTILE_TOKEN)
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(view().name("auth/oauth_register"))
            .andExpect(model().attributeHasFieldErrorCode("oauthRegisterRequest", "username", "register.username.already_taken"));

        assertThat(userAuthRepo.count()).isEqualTo(accountsBefore);
        assertThat(userAuthRepo.findByEmail("newcomer.discord@example.com")).isEmpty();
        assertThat(accountLinkRepo.findByProviderAndExternalId("discord", "42")).isEmpty();
    }
}
