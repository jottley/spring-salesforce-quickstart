package org.springframework.social.salesforce.quickstart;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Only {@code /spring-security/**} requires a Spring Security login. The {@code
 * /spring-salesforce/**} flow keeps its own tokens in the HTTP session and needs no Spring Security
 * features, so it is open here.
 *
 * <p>CSRF protection stays on. The token is published in an {@code XSRF-TOKEN} cookie so the
 * landing page's script can send it back on the one POST endpoint.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ClientRegistrationRepository clients,
            OAuth2AuthorizedClientRepository authorizedClients,
            SalesforceServiceProvider provider)
            throws Exception {
        // Spring Security only sends PKCE for public clients by default; Salesforce External Client
        // Apps require it even though we also authenticate with a client secret.
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());

        http.authorizeHttpRequests(authz -> authz
                        .requestMatchers("/spring-security/**")
                        .authenticated()
                        .anyRequest()
                        .permitAll())
                .oauth2Login(login -> login
                        .authorizationEndpoint(a -> a.authorizationRequestResolver(resolver))
                        // Land on the home page so the other examples are one click away
                        .defaultSuccessUrl("/?flow=spring-security", true))
                .logout(logout -> logout
                        .logoutSuccessUrl("/")
                        // Revoke the Salesforce tokens while the session still holds them; the handler
                        // then invalidates the session itself
                        .invalidateHttpSession(false)
                        .clearAuthentication(false)
                        .addLogoutHandler(new SalesforceRevokeLogoutHandler(authorizedClients, provider)))
                .csrf(csrf -> csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);
        return http.build();
    }
}
