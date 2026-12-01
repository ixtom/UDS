package com.ixtom.uds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.junit.jupiter.api.Test;

import jakarta.servlet.http.Cookie;

/**
 * Story 23. Cloudflare is never contacted: IntegrationTest mocks TurnstileService so that
 * "valid-token" passes and anything else (including no token) fails, which is what the real
 * service answers for a missing token.
 */
class TurnstileTest extends IntegrationTest {

    private static final String TURNSTILE_ERROR = "Turnstile verification failed";

    // Story 23, Success row: complete Turnstile and submit valid login details -> the app signs in the user
    @Test
    void verifiedLoginSignsUserIn() throws Exception {
        createUser("benny");

        Cookie session = login("benny@example.com", PASSWORD); // posts the valid token, asserts redirect to "/"

        mvc.perform(get("/dashboard").cookie(session))
            .andExpect(status().isOk());
        // the server passed the browser's token on for verification
        verify(turnstileService).isValidToken(eq(VALID_TURNSTILE_TOKEN), any());
    }

    // Story 23 (acceptance criteria): a rejected token prevents the login, even with the right password
    @Test
    void rejectedTokenBlocksLogin() throws Exception {
        createUser("benny");

        mvc.perform(post("/login")
                .param("email", "benny@example.com")
                .param("password", PASSWORD)
                .param("cf-turnstile-response", INVALID_TURNSTILE_TOKEN)
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(view().name("auth/login"))
            .andExpect(content().string(containsString(TURNSTILE_ERROR)))
            .andExpect(unauthenticated());
    }

    // Story 23, Failure row: submit a registration request with an invalid token -> verification fails, no account
    @Test
    void invalidTokenCreatesNoAccount() throws Exception {
        mvc.perform(post("/register")
                .param("email", "benny@example.com")
                .param("username", "benny")
                .param("password", PASSWORD)
                .param("cf-turnstile-response", INVALID_TURNSTILE_TOKEN)
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(view().name("auth/register"))
            .andExpect(content().string(containsString(TURNSTILE_ERROR)))
            .andExpect(unauthenticated());

        assertThat(userAuthRepo.findByEmail("benny@example.com")).isEmpty();
        assertThat(userProfileRepo.findByUsername("benny")).isEmpty();
    }

    // Story 23, Failure row: submit a registration request with a missing token -> verification fails, no account
    @Test
    void missingTokenCreatesNoAccount() throws Exception {
        mvc.perform(post("/register")
                .param("email", "benny@example.com")
                .param("username", "benny")
                .param("password", PASSWORD)
                .with(csrf()))
            .andExpect(status().isOk())
            .andExpect(view().name("auth/register"))
            .andExpect(content().string(containsString(TURNSTILE_ERROR)))
            .andExpect(unauthenticated());

        assertThat(userAuthRepo.findByEmail("benny@example.com")).isEmpty();
    }
}
