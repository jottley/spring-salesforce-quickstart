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
import org.springframework.salesforce.dpop.DPoPBinding;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * The same client credentials flow as {@link ClientCredentialsApi}, for an app that requires DPoP
 * (RFC 9449). The token Salesforce issues is bound to a key pair this application holds, and every
 * request must carry a fresh proof signed with that key, so a stolen token is of no use on its own.
 *
 * <p>The library builds the proofs and handles Salesforce's nonces. This class only decides where
 * the key lives: here, in memory, one per application. It is lost on restart, and the token with
 * it, so a new one is requested.
 *
 * <p>Off unless {@code quickstart.client-credentials.enabled=true} and this app's key and secret
 * are set.
 */
@Component
public class DPoPClientCredentialsApi {

  /** The token the app holds. It is never returned in a response. */
  private record Token(String accessToken, String instanceUrl, String tokenType, String scope) {}

  private final boolean enabled;
  private final String scope;
  private final String loginUrl;
  private final SalesforceServiceProvider provider;

  /** The key the token is bound to. Never returned, logged or written anywhere. */
  private final DPoPBinding binding = DPoPBinding.generate();

  private Token token;

  @Autowired
  public DPoPClientCredentialsApi(
      @Value("${quickstart.client-credentials.enabled}") boolean enabled,
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${quickstart.dpop.client-id}") String clientId,
      @Value("${quickstart.dpop.client-secret}") String clientSecret,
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
  DPoPClientCredentialsApi(
      boolean enabled, String loginUrl, String scope, SalesforceServiceProvider provider) {
    this.enabled = enabled;
    this.loginUrl = loginUrl.replaceAll("/+$", "");
    this.scope = scope == null || scope.isBlank() ? null : scope;
    this.provider = provider;
  }

  /**
   * Runs {@code action} with a {@link Salesforce} for the app. If Salesforce rejects the request
   * even after the library has retried with a new nonce, a new token is requested and the action is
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

  /** What the app holds, without the token or the key. */
  public Map<String, Object> tokenInfo() {
    requireAvailable();
    Token t = token();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("tokenType", t.tokenType());
    out.put("scope", t.scope());
    out.put("instanceUrl", t.instanceUrl());
    // The thumbprint identifies the key without revealing it
    out.put("keyThumbprint", binding.thumbprint());
    return out;
  }

  /**
   * Requests a DPoP-bound access token. The binding goes with the call, so the library signs the
   * token request, answers Salesforce's nonce challenge, and throws {@code DPoPException} if the
   * token that comes back is not DPoP-bound.
   */
  private synchronized Token token() {
    if (token == null) {
      AccessGrant grant = provider.getOAuth2Client().clientCredentialsAccess(scope, binding);
      String instanceUrl = grant.getInstanceUrl() != null ? grant.getInstanceUrl() : loginUrl;
      token =
          new Token(grant.getAccessToken(), instanceUrl, grant.getTokenType(), grant.getScope());
    }
    return token;
  }

  private synchronized void forget() {
    token = null;
  }

  /**
   * Passing the binding makes every request carry {@code Authorization: DPoP} and a new proof; a
   * Bearer header is never sent.
   */
  private Salesforce api() {
    Token t = token();
    return provider.getApi(t.accessToken(), t.instanceUrl(), binding);
  }

  private void requireAvailable() {
    if (!enabled || provider == null) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND,
          "Off. Set QUICKSTART_ENABLE_CLIENT_CREDENTIALS=true, SF_DPOP_CLIENT_ID and"
              + " SF_DPOP_CLIENT_SECRET, and restart.");
    }
  }
}
