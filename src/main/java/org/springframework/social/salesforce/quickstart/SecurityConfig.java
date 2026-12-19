/**
 * Copyright (C) 2016-2026 https://github.com/jottley/spring-salesforce-quickstart
 *
 * <p>Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License. You may obtain a copy of the License at
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.social.salesforce.quickstart;

import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.salesforce.security.DPoPAuthorizationRequestCustomizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter;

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

  /** Pages that may frame the Canvas App: Salesforce's own domains. */
  private static final String CANVAS_FRAME_ANCESTORS =
      "frame-ancestors 'self' https://*.salesforce.com https://*.force.com"
          + " https://*.salesforce-setup.com https://*.visualforce.com";

  /**
   * Rules for {@code /canvas}, which Salesforce POSTs to from an iframe.
   *
   * <ul>
   *   <li>CSRF is off for this path only: Salesforce cannot send our token, and the request is
   *       authenticated by its HMAC signature instead.
   *   <li>The default {@code X-Frame-Options: DENY} would stop Salesforce showing the page, so it
   *       is replaced by a {@code frame-ancestors} policy naming Salesforce's domains.
   *   <li>No session is created: a third-party iframe cannot rely on cookies anyway.
   * </ul>
   */
  @Bean
  @Order(1)
  public SecurityFilterChain canvasSecurityFilterChain(HttpSecurity http) throws Exception {
    http.securityMatcher("/canvas", "/canvas/**")
        .authorizeHttpRequests(authz -> authz.anyRequest().permitAll())
        .csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .headers(
            headers ->
                headers
                    .frameOptions(frame -> frame.disable())
                    .addHeaderWriter(
                        new ContentSecurityPolicyHeaderWriter(CANVAS_FRAME_ANCESTORS)));
    return http.build();
  }

  @Bean
  @Order(2)
  public SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      ClientRegistrationRepository clients,
      OAuth2AuthorizedClientRepository authorizedClients,
      SalesforceServiceProvider provider,
      OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> codeTokenClient)
      throws Exception {
    // Spring Security only sends PKCE for public clients by default; Salesforce External Client
    // Apps require it even though we also authenticate with a client secret.
    var resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
    // The DPoP registration also gets a key per login and sends its thumbprint as dpop_jkt
    resolver.setAuthorizationRequestCustomizer(
        OAuth2AuthorizationRequestCustomizers.withPkce()
            .andThen(
                new DPoPAuthorizationRequestCustomizer(
                    Set.of(DPoPSpringLoginConfig.REGISTRATION_ID))));

    http.authorizeHttpRequests(
            authz ->
                authz
                    .requestMatchers("/spring-security/**")
                    .authenticated()
                    .anyRequest()
                    .permitAll())
        .oauth2Login(
            login ->
                login
                    .authorizationEndpoint(a -> a.authorizationRequestResolver(resolver))
                    .tokenEndpoint(t -> t.accessTokenResponseClient(codeTokenClient))
                    // Land on the home page so the other examples are one click away
                    .defaultSuccessUrl("/?flow=spring-security", true))
        // The DPoP registration uses oauth2Client, not oauth2Login: login would call userinfo with
        // a plain Bearer header, which a DPoP-bound token refuses
        .oauth2Client(
            client ->
                client.authorizationCodeGrant(
                    grant ->
                        grant
                            .authorizationRequestResolver(resolver)
                            .accessTokenResponseClient(codeTokenClient)))
        .logout(
            logout ->
                logout
                    .logoutSuccessUrl("/")
                    // Revoke the Salesforce tokens while the session still holds them; the handler
                    // then invalidates the session itself
                    .invalidateHttpSession(false)
                    .clearAuthentication(false)
                    .addLogoutHandler(
                        new SalesforceRevokeLogoutHandler(authorizedClients, provider)))
        .csrf(
            csrf ->
                csrf.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                    .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
        .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);
    return http.build();
  }
}
