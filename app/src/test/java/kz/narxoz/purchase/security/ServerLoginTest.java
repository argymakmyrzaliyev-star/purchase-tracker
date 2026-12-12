package kz.narxoz.purchase.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringJUnitConfig(LoginConfig.class)
@ActiveProfiles("prod")
class ServerLoginTest {
    private static final String first = UUID.randomUUID().toString();
    private static final String second = UUID.randomUUID().toString();

    @DynamicPropertySource
    static void passwords(DynamicPropertyRegistry registry) {
        registry.add("CSS_REQUESTER_PASSWORD", () -> first);
        registry.add("CSS_APPROVER_PASSWORD", () -> second);
    }

    @Autowired AuthenticationManager login;

    private String role(String username, String password) {
        var result = login.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username, password));
        assertEquals(username, result.getName());
        assertEquals(1, result.getAuthorities().size());
        return result.getAuthorities().iterator().next().getAuthority();
    }

    @Test
    void separatesServerAccountsAndRejectsInvalidPasswords() {
        assertEquals("ROLE_REQUESTER", role("buyer", first));
        assertEquals("ROLE_APPROVER", role("manager", second));
        assertThrows(BadCredentialsException.class, () -> role("manager", first));
        assertThrows(BadCredentialsException.class, () -> role("requester", first));
        assertThrows(BadCredentialsException.class, () -> role("approver", second));
    }
}
