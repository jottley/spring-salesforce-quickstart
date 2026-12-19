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

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.salesforce.dpop.DPoPNonceStore;
import org.springframework.salesforce.dpop.InMemoryDPoPNonceStore;
import org.springframework.salesforce.security.DPoPAuthorizationCodeTokenResponseClient;
import org.springframework.salesforce.security.DPoPRefreshTokenTokenResponseClient;
import org.springframework.salesforce.security.DPoPTokenBindings;
import org.springframework.salesforce.security.InMemoryDPoPBindings;
import org.springframework.salesforce.security.InMemoryDPoPTokenBindings;
import org.springframework.salesforce.security.SalesforceDPoP;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.RestClientRefreshTokenTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;

/**
 * The pieces of the DPoP login done with Spring Security ({@code /dpop-spring-code/**}).
 *
 * <p>Two registrations share one Spring Security setup: {@code salesforce} (plain Bearer) and
 * {@value #REGISTRATION_ID} (DPoP). Spring Security takes a single token response client per grant,
 * so each one here sends the DPoP registration to the library's client and every other registration
 * to Spring's own.
 */
@Configuration
public class DPoPSpringLoginConfig {

  /** The Spring Security registration of the DPoP app. */
  static final String REGISTRATION_ID = "salesforce-dpop-code";

  /**
   * Where the key of each refresh token is kept. In memory here, so a restart means logging in
   * again; keep it in an encrypted store in a real app.
   */
  @Bean
  public DPoPTokenBindings dpopTokenBindings() {
    return new InMemoryDPoPTokenBindings();
  }

  /** Nonces issued by the token endpoint. */
  @Bean
  public DPoPNonceStore dpopLoginNonces() {
    return new InMemoryDPoPNonceStore();
  }

  /** Builds the {@code Salesforce} for a user's authorized client and signs photo requests. */
  @Bean
  public SalesforceDPoP dpopLoginSalesforce(DPoPNonceStore dpopLoginNonces) {
    // The per-registration key store is not used by userApi, which finds the key by refresh token
    return new SalesforceDPoP(new InMemoryDPoPBindings(), dpopLoginNonces);
  }

  /** Exchanges the code: DPoP for the DPoP registration, Spring's own client for the rest. */
  @Bean
  public OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> codeTokenClient(
      DPoPTokenBindings dpopTokenBindings, DPoPNonceStore dpopLoginNonces) {
    var dpop = new DPoPAuthorizationCodeTokenResponseClient(dpopTokenBindings, dpopLoginNonces);
    var plain = new RestClientAuthorizationCodeTokenResponseClient();
    return request ->
        REGISTRATION_ID.equals(request.getClientRegistration().getRegistrationId())
            ? dpop.getTokenResponse(request)
            : plain.getTokenResponse(request);
  }

  /** Refreshes: DPoP for the DPoP registration, Spring's own client for the rest. */
  @Bean
  public OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> refreshTokenClient(
      DPoPTokenBindings dpopTokenBindings, DPoPNonceStore dpopLoginNonces) {
    var dpop = new DPoPRefreshTokenTokenResponseClient(dpopTokenBindings, dpopLoginNonces);
    var plain = new RestClientRefreshTokenTokenResponseClient();
    return request ->
        REGISTRATION_ID.equals(request.getClientRegistration().getRegistrationId())
            ? dpop.getTokenResponse(request)
            : plain.getTokenResponse(request);
  }

  /**
   * The manager that {@code @RegisteredOAuth2AuthorizedClient} uses: it hands out the stored token
   * and refreshes it through the clients above when it has expired.
   */
  @Bean
  public OAuth2AuthorizedClientManager authorizedClientManager(
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientRepository authorizedClients,
      OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> refreshTokenClient) {
    var manager = new DefaultOAuth2AuthorizedClientManager(registrations, authorizedClients);
    manager.setAuthorizedClientProvider(
        OAuth2AuthorizedClientProviderBuilder.builder()
            .authorizationCode()
            .refreshToken(refresh -> refresh.accessTokenResponseClient(refreshTokenClient))
            .build());
    return manager;
  }
}
