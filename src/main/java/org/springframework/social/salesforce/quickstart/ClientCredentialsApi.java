/**
 * Copyright (C) 2026 https://github.com/jottley/spring-salesforce-quickstart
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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.salesforce.api.InvalidAuthorizationException;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.AccessGrant;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Calls Salesforce as the app itself, with the OAuth 2.0 client credentials flow: no user logs in,
 * and every call runs as the app's "run-as" user. The access token belongs to the whole
 * application, so one is kept here and shared.
 *
 * <p>Off unless {@code quickstart.client-credentials.enabled=true} and the app's key and secret are
 * set, because anyone who can reach this application could otherwise read that user's data.
 */
@Component
public class ClientCredentialsApi {

  /** The token the app holds. It is never returned in a response. */
  private record Token(String accessToken, String instanceUrl, String tokenType, String scope) {}

  private final boolean enabled;
  private final String scope;
  private final String loginUrl;
  private final SalesforceServiceProvider provider;
  private Token token;

  @Autowired
  public ClientCredentialsApi(
      @Value("${quickstart.client-credentials.enabled}") boolean enabled,
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${quickstart.client-credentials.client-id}") String clientId,
      @Value("${quickstart.client-credentials.client-secret}") String clientSecret,
      @Value("${quickstart.client-credentials.scope}") String scope) {
    this(
        enabled,
        loginUrl,
        scope,
        clientId.isBlank() || clientSecret.isBlank()
            ? null
            : new SalesforceServiceProvider(
                clientId,
                clientSecret,
                loginUrl.replaceAll("/+$", "") + SalesforceServiceProvider.AUTHORIZE_PATH,
                loginUrl.replaceAll("/+$", "") + SalesforceServiceProvider.TOKEN_PATH));
  }

  /** Lets a test supply the provider. */
  ClientCredentialsApi(
      boolean enabled, String loginUrl, String scope, SalesforceServiceProvider provider) {
    this.enabled = enabled;
    this.loginUrl = loginUrl.replaceAll("/+$", "");
    this.scope = scope == null || scope.isBlank() ? null : scope;
    this.provider = provider;
  }

  /**
   * Runs {@code action} with a {@link Salesforce} for the app. If Salesforce rejects the access
   * token (it has expired; there is no refresh token) a new one is requested and the action is
   * retried once.
   */
  public <T> T call(Function<Salesforce, T> action) {
    requireAvailable();
    try {
      return action.apply(api());
    } catch (InvalidAuthorizationException expired) {
      forget();
      return action.apply(api());
    }
  }

  /** What the app holds, without the token itself. */
  public Map<String, Object> tokenInfo() {
    requireAvailable();
    Token t = token();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("tokenType", t.tokenType());
    out.put("scope", t.scope());
    out.put("instanceUrl", t.instanceUrl());
    return out;
  }

  /**
   * Requests an access token with the client credentials flow, once, and keeps it. There is no
   * refresh token, so an expired token is replaced by asking again.
   */
  private synchronized Token token() {
    if (token == null) {
      AccessGrant grant = provider.getOAuth2Client().clientCredentialsAccess(scope);
      String instanceUrl = grant.getInstanceUrl() != null ? grant.getInstanceUrl() : loginUrl;
      token =
          new Token(grant.getAccessToken(), instanceUrl, grant.getTokenType(), grant.getScope());
    }
    return token;
  }

  private synchronized void forget() {
    token = null;
  }

  /** Always pass the instance URL; the app's token came from this org. */
  private Salesforce api() {
    Token t = token();
    return provider.getApi(t.accessToken(), t.instanceUrl());
  }

  private void requireAvailable() {
    if (!enabled || provider == null) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND,
          "Off. Set QUICKSTART_ENABLE_CLIENT_CREDENTIALS=true, SF_CC_CLIENT_ID and"
              + " SF_CC_CLIENT_SECRET, and restart.");
    }
  }
}
