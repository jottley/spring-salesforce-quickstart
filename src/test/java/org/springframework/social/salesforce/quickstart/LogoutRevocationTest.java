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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.salesforce.connect.SalesforceOAuth2Client;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.web.client.RestClientException;

/** Logging out revokes the Salesforce token, and a failed revoke never blocks the logout. */
class LogoutRevocationTest {

  private final SalesforceOAuth2Client oauth = mock(SalesforceOAuth2Client.class);
  private final SalesforceServiceProvider provider = mock(SalesforceServiceProvider.class);

  LogoutRevocationTest() {
    when(provider.getOAuth2Client()).thenReturn(oauth);
  }

  private SpringSalesforceController controller() {
    return new SpringSalesforceController(
        provider, mock(SalesforceExamples.class), "http://x/cb", "api");
  }

  @Test
  void nativeLogoutRevokesTheRefreshToken() {
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        "salesforce.tokens",
        new SpringSalesforceController.Tokens("access", "refresh", "https://i"));

    controller().logout(session);

    verify(oauth).revokeToken("refresh");
    assertThat(session.isInvalid()).isTrue();
  }

  @Test
  void nativeLogoutFallsBackToTheAccessToken() {
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        "salesforce.tokens", new SpringSalesforceController.Tokens("access", null, "https://i"));

    controller().logout(session);

    verify(oauth).revokeToken("access");
  }

  @Test
  void nativeLogoutSucceedsEvenIfRevocationFails() {
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        "salesforce.tokens",
        new SpringSalesforceController.Tokens("access", "refresh", "https://i"));
    doThrow(new RestClientException("already revoked")).when(oauth).revokeToken("refresh");

    controller().logout(session);

    assertThat(session.isInvalid()).isTrue();
  }

  @Test
  void nativeLogoutWithoutLoginRevokesNothing() {
    controller().logout(new MockHttpSession());
    verify(oauth, never()).revokeToken(org.mockito.ArgumentMatchers.anyString());
  }

  @Test
  void securityLogoutRevokesBeforeEndingTheSession() {
    OAuth2AuthorizedClientRepository repo = mock(OAuth2AuthorizedClientRepository.class);
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpSession session = (MockHttpSession) request.getSession(true);
    TestingAuthenticationToken auth = new TestingAuthenticationToken("u", "p");

    Instant now = Instant.now();
    ClientRegistration registration =
        ClientRegistration.withRegistrationId("salesforce")
            .clientId("id")
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri("http://x/cb")
            .authorizationUri("https://a")
            .tokenUri("https://t")
            .build();
    OAuth2AuthorizedClient client =
        new OAuth2AuthorizedClient(
            registration,
            "u",
            new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "access", now, now.plusSeconds(60)),
            new OAuth2RefreshToken("refresh", now));
    when(repo.loadAuthorizedClient("salesforce", auth, request)).thenReturn(client);

    new SalesforceRevokeLogoutHandler(repo, provider)
        .logout(request, new MockHttpServletResponse(), auth);

    verify(oauth).revokeToken("refresh");
    assertThat(session.isInvalid()).isTrue();
  }
}
