package com.urbanpulse.controller;

import com.urbanpulse.dto.DemoAccountResponse;
import com.urbanpulse.dto.DemoLoginRequest;
import com.urbanpulse.dto.UserResponse;
import com.urbanpulse.security.SessionOpener;
import com.urbanpulse.service.DemoAccountService;
import com.urbanpulse.service.UserService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Login by role without credentials, only for development and demos (ADR-12). When the property is
 * not enabled this controller is not registered at all, so both routes answer 404.
 */
@RestController
@RequestMapping("/api/auth")
@ConditionalOnProperty(name = DemoAccountService.ENABLED_PROPERTY, havingValue = "true")
public class DemoLoginController {

    private final DemoAccountService demoAccountService;
    private final UserService userService;
    private final SessionOpener sessionOpener;

    public DemoLoginController(DemoAccountService demoAccountService, UserService userService,
                               SessionOpener sessionOpener) {
        this.demoAccountService = demoAccountService;
        this.userService = userService;
        this.sessionOpener = sessionOpener;
    }

    @GetMapping("/demo-accounts")
    public List<DemoAccountResponse> findAvailable() {
        return demoAccountService.findAvailableRoles().stream()
                .map(DemoAccountResponse::new)
                .collect(Collectors.toList());
    }

    @PostMapping("/demo-login")
    public UserResponse login(@Valid @RequestBody DemoLoginRequest request,
                              HttpServletRequest servletRequest,
                              HttpServletResponse servletResponse) {
        UserDetails account = demoAccountService.loadAccount(request.getRole());
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(account, null, account.getAuthorities());
        // As AuthenticationManager does in the normal login: no password hash in the session.
        authentication.eraseCredentials();
        sessionOpener.open(authentication, servletRequest, servletResponse);
        return userService.findResponseByEmail(account.getUsername());
    }
}
