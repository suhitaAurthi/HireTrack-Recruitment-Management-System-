package com.rms.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security for Spring Boot Actuator endpoints (/actuator/**).
 *
 * - /actuator/health and /actuator/info are public (Render's health check uses /actuator/health).
 * - /actuator/prometheus requires HTTP Basic auth with METRICS_USERNAME / METRICS_PASSWORD,
 *   which Prometheus (or Grafana Cloud) sends when it scrapes metrics.
 *
 * The metrics user lives only inside this filter chain, so it never mixes with HireTrack's
 * real user accounts and is never registered as a UserDetailsService bean.
 */
@Configuration
public class ActuatorSecurityConfig {

    @Value("${metrics.auth.username}")
    private String metricsUsername;

    @Value("${metrics.auth.password}")
    private String metricsPassword;

    @Bean
    @Order(1)
    public SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http) throws Exception {
        InMemoryUserDetailsManager metricsUsers = new InMemoryUserDetailsManager(
                User.withUsername(metricsUsername)
                        .password("{noop}" + metricsPassword)
                        .roles("METRICS")
                        .build());

        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(metricsUsers);

        http
            .securityMatcher("/actuator/**")
            .authenticationManager(new ProviderManager(provider))
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .anyRequest().hasRole("METRICS")
            )
            .httpBasic(Customizer.withDefaults());

        return http.build();
    }
}
