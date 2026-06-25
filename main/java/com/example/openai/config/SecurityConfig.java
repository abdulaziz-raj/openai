package com.example.openai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable()) // Disable CSRF for API testing
                .authorizeHttpRequests(auth -> auth
                        // Permit the API surfaces the controllers expose. "/termlife_api"
                        // alone did NOT match sub-paths like "/termlife_api/eapp", so every
                        // request was rejected (403). The "/**" suffixes fix that.
                        .requestMatchers("/termlife_api/**", "/api/**").permitAll()
                        .anyRequest().authenticated()
                );
        return http.build();
    }
}