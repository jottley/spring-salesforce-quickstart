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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;

/**
 * Flow 2 logout: revokes the user's Salesforce tokens, then ends the Spring Security session.
 *
 * <p>The tokens are read from the session, so they must be revoked <em>before</em> the session is
 * invalidated. That is why {@link SecurityConfig} turns off the default session handling and this
 * class does it afterwards.
 */
class SalesforceRevokeLogoutHandler implements LogoutHandler {

  private static final Logger log = LoggerFactory.getLogger(SalesforceRevokeLogoutHandler.class);

  private final OAuth2AuthorizedClientRepository clients;
  private final SalesforceServiceProvider provider;
  private final SecurityContextLogoutHandler sessionHandler = new SecurityContextLogoutHandler();

  SalesforceRevokeLogoutHandler(
      OAuth2AuthorizedClientRepository clients, SalesforceServiceProvider provider) {
    this.clients = clients;
    this.provider = provider;
  }

  @Override
  public void logout(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
    try {
      if (authentication != null) {
        OAuth2AuthorizedClient client =
            clients.loadAuthorizedClient("salesforce", authentication, request);
        if (client != null) {
          revoke(client);
        }
      }
    } finally {
      sessionHandler.logout(request, response, authentication);
    }
  }

  private void revoke(OAuth2AuthorizedClient client) {
    OAuth2RefreshToken refresh = client.getRefreshToken();
    // Revoking the refresh token also revokes the access tokens issued from it
    String token =
        refresh != null ? refresh.getTokenValue() : client.getAccessToken().getTokenValue();
    try {
      provider.getOAuth2Client().revokeToken(token);
    } catch (RuntimeException e) {
      // Best effort: an already revoked or expired token must not block the logout
      log.warn("Could not revoke the Salesforce token: {}", e.getMessage());
    }
  }
}
