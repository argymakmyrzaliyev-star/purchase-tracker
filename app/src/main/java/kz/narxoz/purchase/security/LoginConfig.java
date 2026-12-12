package kz.narxoz.purchase.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

import java.nio.charset.StandardCharsets;

@Configuration
public class LoginConfig {
    @Bean
    PasswordEncoder passwords() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    @Profile("dev")
    InMemoryUserDetailsManager devUsers(PasswordEncoder encoder,
            @Value("${CSS_REQUESTER_PASSWORD}") String requester,
            @Value("${CSS_APPROVER_PASSWORD}") String approver) {
        return accounts(encoder, "requester", requester, "approver", approver);
    }

    @Bean
    @Profile("prod")
    InMemoryUserDetailsManager serverUsers(PasswordEncoder encoder,
            @Value("${CSS_REQUESTER_PASSWORD}") String requester,
            @Value("${CSS_APPROVER_PASSWORD}") String approver) {
        return accounts(encoder, "buyer", requester, "manager", approver);
    }

    private static InMemoryUserDetailsManager accounts(PasswordEncoder encoder,
            String junior, String first, String senior, String second) {
        if (!valid(first) || !valid(second) || first.equals(second)) {
            throw new IllegalArgumentException("Use two distinct passwords, 16+ characters and at most 72 UTF-8 bytes");
        }
        return new InMemoryUserDetailsManager(
                User.withUsername(junior).password(encoder.encode(first)).roles("REQUESTER").build(),
                User.withUsername(senior).password(encoder.encode(second)).roles("APPROVER").build());
    }

    private static boolean valid(String value) {
        return !value.isBlank() && value.length() >= 16 && value.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @Bean
    AuthenticationManager login(InMemoryUserDetailsManager users, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(users);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }
}
