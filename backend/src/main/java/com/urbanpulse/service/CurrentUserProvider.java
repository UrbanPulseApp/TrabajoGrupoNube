package com.urbanpulse.service;

import com.urbanpulse.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Optional;
import java.util.UUID;

/**
 * Resolves the user behind the current request from the Spring Security context.
 *
 * <p>The principal name is the account email (see {@link UserService#loadUserByUsername}),
 * so the actor is looked up by email. It never throws: any missing, anonymous or
 * unknown principal yields {@link Optional#empty()}.</p>
 */
@Component
public class CurrentUserProvider {

    private static final Logger log = LoggerFactory.getLogger(CurrentUserProvider.class);

    private final UserRepository userRepository;

    public CurrentUserProvider(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Returns the authenticated actor, or empty when there is no authenticated,
     * non-anonymous principal or when its email does not match a stored user
     * (for example, a {@code @WithMockUser} principal in tests).
     */
    public Optional<AuthenticatedActor> getCurrentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return Optional.empty();
        }

        String email = authentication.getName();
        if (!StringUtils.hasText(email)) {
            return Optional.empty();
        }

        Optional<AuthenticatedActor> actor = userRepository.findByEmailIgnoreCase(email.trim())
                .map(user -> new AuthenticatedActor(user.getId(), user.getRole()));
        if (!actor.isPresent()) {
            // The email is personal data, so it is intentionally left out of the log.
            log.warn("Authenticated principal not found in the user store; the action will be recorded without actor.");
        }
        return actor;
    }

    /**
     * Shortcut for the identifier of the authenticated actor, if any.
     */
    public Optional<UUID> getCurrentUserId() {
        return getCurrentActor().map(AuthenticatedActor::getId);
    }
}
