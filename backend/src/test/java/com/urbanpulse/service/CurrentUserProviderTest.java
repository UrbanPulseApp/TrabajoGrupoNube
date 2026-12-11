package com.urbanpulse.service;

import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import com.urbanpulse.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CurrentUserProviderTest {

    private static final String EMAIL = "auditor@urbanpulse.test";

    private UserRepository userRepository;
    private CurrentUserProvider currentUserProvider;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        currentUserProvider = new CurrentUserProvider(userRepository);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String email, String role) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                email, "n/a", AuthorityUtils.createAuthorityList("ROLE_" + role)));
        SecurityContextHolder.setContext(context);
    }

    @Test
    void shouldReturnActorWhenAuthenticatedUserExists() {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail(EMAIL);
        user.setRole(Role.AUDITOR);
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        authenticateAs(EMAIL, "AUDITOR");

        Optional<AuthenticatedActor> actor = currentUserProvider.getCurrentActor();

        assertThat(actor).contains(new AuthenticatedActor(userId, Role.AUDITOR));
        assertThat(currentUserProvider.getCurrentUserId()).contains(userId);
    }

    @Test
    void shouldReturnEmptyWhenThereIsNoAuthentication() {
        assertThat(currentUserProvider.getCurrentActor()).isEmpty();
        assertThat(currentUserProvider.getCurrentUserId()).isEmpty();
        verify(userRepository, never()).findByEmailIgnoreCase(anyString());
    }

    @Test
    void shouldReturnEmptyWhenAuthenticationIsAnonymous() {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        SecurityContextHolder.setContext(context);

        assertThat(currentUserProvider.getCurrentActor()).isEmpty();
        verify(userRepository, never()).findByEmailIgnoreCase(anyString());
    }

    @Test
    void shouldReturnEmptyWhenAuthenticationIsNotAuthenticated() {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        // Two-argument constructor builds an unauthenticated token.
        context.setAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, "n/a"));
        SecurityContextHolder.setContext(context);

        assertThat(currentUserProvider.getCurrentActor()).isEmpty();
        verify(userRepository, never()).findByEmailIgnoreCase(anyString());
    }

    @Test
    void shouldReturnEmptyWhenEmailDoesNotExist() {
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.empty());
        authenticateAs(EMAIL, "OPERATOR");

        assertThat(currentUserProvider.getCurrentActor()).isEmpty();
        assertThat(currentUserProvider.getCurrentUserId()).isEmpty();
    }
}
