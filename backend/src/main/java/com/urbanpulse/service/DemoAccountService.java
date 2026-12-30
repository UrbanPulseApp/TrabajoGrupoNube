package com.urbanpulse.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urbanpulse.config.DatabaseDataLoader;
import com.urbanpulse.dto.CreateManagedUserRequest;
import com.urbanpulse.entity.User;
import com.urbanpulse.enums.Role;
import com.urbanpulse.exception.ResourceNotFoundException;
import com.urbanpulse.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Accounts of the demo login (ADR-12): the first active user of each role in initial-data.json.
 * It only exists when the demo login is enabled.
 */
@Service
@ConditionalOnProperty(name = DemoAccountService.ENABLED_PROPERTY, havingValue = "true")
public class DemoAccountService {

    public static final String ENABLED_PROPERTY = "urbanpulse.demo-login.enabled";

    private static final Logger log = LoggerFactory.getLogger(DemoAccountService.class);
    private static final int PASSWORD_BYTES = 32;

    private final UserRepository userRepository;
    private final UserService userService;
    private final Map<Role, DemoAccount> accounts;

    public DemoAccountService(UserRepository userRepository, UserService userService, ObjectMapper objectMapper)
            throws IOException {
        this.userRepository = userRepository;
        this.userService = userService;
        this.accounts = readAccounts(objectMapper);
    }

    /**
     * Creates the accounts that are missing, for databases older than the current initial-data.json.
     * It waits for the application to be ready because DatabaseDataLoader, which runs before that
     * event, loads nothing if there is already any user.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void createMissingAccounts() {
        log.warn("ACCESO RÁPIDO DE PRUEBA ACTIVADO: cualquiera puede entrar con cualquier rol, también ADMIN, "
                + "sin contraseña. No lo actives en un despliegue accesible desde fuera.");
        accounts.forEach((role, account) -> {
            if (!userRepository.existsByEmailIgnoreCase(account.email)) {
                createAccount(role, account);
            } else if (!isUsable(role)) {
                log.warn("La cuenta de prueba de {} está desactivada o tiene otro rol: no se ofrece.", role);
            }
        });
    }

    public List<Role> findAvailableRoles() {
        return accounts.keySet().stream().filter(this::isUsable).collect(Collectors.toList());
    }

    public UserDetails loadAccount(Role role) {
        if (!isUsable(role)) {
            throw new ResourceNotFoundException("No hay una cuenta de prueba disponible para ese rol.");
        }
        return userService.loadUserByUsername(accounts.get(role).email);
    }

    /** An administrator may have changed the role of the account or deactivated it. */
    private boolean isUsable(Role role) {
        DemoAccount account = accounts.get(role);
        return account != null && userRepository.findByEmailIgnoreCase(account.email)
                .filter(user -> user.getRole() == role)
                .map(User::getActive)
                .orElse(false);
    }

    /**
     * The password is random and unknown instead of the public one in initial-data.json, so the
     * account cannot be used once the demo login is disabled.
     */
    private void createAccount(Role role, DemoAccount account) {
        byte[] password = new byte[PASSWORD_BYTES];
        new SecureRandom().nextBytes(password);

        CreateManagedUserRequest request = new CreateManagedUserRequest();
        request.setName(account.name);
        request.setEmail(account.email);
        request.setPassword(Base64.getUrlEncoder().withoutPadding().encodeToString(password));
        request.setRole(role);
        userService.createManagedUser(request);
        log.info("Creada la cuenta de prueba de {}.", role);
    }

    private static Map<Role, DemoAccount> readAccounts(ObjectMapper objectMapper) throws IOException {
        Map<Role, DemoAccount> accounts = new EnumMap<>(Role.class);
        try (InputStream input = new ClassPathResource(DatabaseDataLoader.INITIAL_DATA).getInputStream()) {
            for (JsonNode user : objectMapper.readTree(input).path("users")) {
                if (user.path("active").asBoolean(true)) {
                    accounts.putIfAbsent(Role.valueOf(user.path("role").asText()),
                            new DemoAccount(user.path("name").asText(), user.path("email").asText()));
                }
            }
        }
        return accounts;
    }

    private static final class DemoAccount {
        private final String name;
        private final String email;

        private DemoAccount(String name, String email) {
            this.name = name;
            this.email = email;
        }
    }
}
