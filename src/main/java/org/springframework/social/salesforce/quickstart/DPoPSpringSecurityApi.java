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

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.salesforce.api.InvalidAuthorizationException;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.salesforce.dpop.DPoPNonceStore;
import org.springframework.salesforce.dpop.InMemoryDPoPNonceStore;
import org.springframework.salesforce.security.DPoPBindings;
import org.springframework.salesforce.security.DPoPClientCredentialsTokenResponseClient;
import org.springframework.salesforce.security.InMemoryDPoPBindings;
import org.springframework.salesforce.security.SalesforceDPoP;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

/**
 * The DPoP client credentials flow of {@link DPoPClientCredentialsApi}, done the Spring Security
 * way: an {@code OAuth2AuthorizedClientManager} gets and keeps the token, and the library adds DPoP
 * to it. Spring Security itself has no client-side DPoP.
 *
 * <p>The manager reuses a token until it expires, so there is no token field here. The library
 * supplies a token response client that signs the token request with the registration's key and
 * answers Salesforce's nonce challenge, and {@code SalesforceDPoP}, which turns the authorized
 * client into a {@link Salesforce} that signs every request. The key and nonces are kept in memory;
 * they are lost on restart, and the token with them, so a new one is requested.
 *
 * <p>Off unless {@code quickstart.client-credentials.enabled=true} and this app's key and secret
 * are set (the same DPoP app as {@link DPoPClientCredentialsApi}).
 */
@Component
public class DPoPSpringSecurityApi {

  private static final String REGISTRATION_ID = "salesforce-dpop";
  private static final String PRINCIPAL = "quickstart";

  private final boolean enabled;

  /** The key of the registration. Never returned, logged or written anywhere. */
  private final DPoPBindings bindings = new InMemoryDPoPBindings();

  private final DPoPNonceStore nonces = new InMemoryDPoPNonceStore();
  private final SalesforceDPoP salesforceDPoP;
  private final OAuth2AuthorizedClientService clients;
  private final AuthorizedClientServiceOAuth2AuthorizedClientManager manager;

  @Autowired
  public DPoPSpringSecurityApi(
      @Value("${quickstart.client-credentials.enabled}") boolean enabled,
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${quickstart.dpop.client-id}") String clientId,
      @Value("${quickstart.dpop.client-secret}") String clientSecret,
      @Value("${quickstart.client-credentials.scope}") String scope) {
    this(enabled, loginUrl, clientId, clientSecret, scope, builder -> {});
  }

  /** Lets a test choose how the token and nonce requests are sent. */
  DPoPSpringSecurityApi(
      boolean enabled,
      String loginUrl,
      String clientId,
      String clientSecret,
      String scope,
      Consumer<RestClient.Builder> httpClient) {
    this.enabled = enabled;
    this.salesforceDPoP = new SalesforceDPoP(bindings, nonces, httpClient);
    if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
      this.clients = null;
      this.manager = null;
      return;
    }
    // A repository of its own: the login registration in application.properties is not touched
    ClientRegistrationRepository registrations =
        new InMemoryClientRegistrationRepository(
            registration(loginUrl, clientId, clientSecret, scope));
    this.clients = new InMemoryOAuth2AuthorizedClientService(registrations);
    this.manager = manager(registrations, clients, httpClient);
  }

  /**
   * Registers the Salesforce app as a Spring Security client: {@code client_credentials}, with the
   * secret in the form, against the My Domain token URI.
   */
  private static ClientRegistration registration(
      String loginUrl, String clientId, String clientSecret, String scope) {
    ClientRegistration.Builder registration =
        ClientRegistration.withRegistrationId(REGISTRATION_ID)
            .clientId(clientId)
            .clientSecret(clientSecret)
            .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
            .tokenUri(loginUrl.replaceAll("/+$", "") + SalesforceServiceProvider.TOKEN_PATH);
    if (scope != null && !scope.isBlank()) {
      registration.scope(scope.split("[ ,]+"));
    }
    return registration.build();
  }

  /**
   * The usual authorized client manager, with one change: the client credentials provider gets the
   * library's token response client, which signs the token request with the registration's key,
   * answers Salesforce's nonce challenge, and throws {@code DPoPException} if the token that comes
   * back is not DPoP-bound.
   */
  private AuthorizedClientServiceOAuth2AuthorizedClientManager manager(
      ClientRegistrationRepository registrations,
      OAuth2AuthorizedClientService clients,
      Consumer<RestClient.Builder> httpClient) {
    AuthorizedClientServiceOAuth2AuthorizedClientManager manager =
        new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, clients);
    manager.setAuthorizedClientProvider(
        OAuth2AuthorizedClientProviderBuilder.builder()
            .clientCredentials(
                c ->
                    c.accessTokenResponseClient(
                        new DPoPClientCredentialsTokenResponseClient(bindings, nonces, httpClient)))
            .build());
    return manager;
  }

  /**
   * Runs {@code action} with a {@link Salesforce} for the app. If Salesforce rejects the request
   * even after the library has retried with a new nonce, the token is dropped, a new one is
   * requested and the action is retried once.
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
    OAuth2AuthorizedClient client = token();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("tokenType", client.getAccessToken().getTokenType().getValue());
    out.put("scope", String.join(" ", client.getAccessToken().getScopes()));
    out.put("instanceUrl", instanceUrl(client));
    // The thumbprint identifies the key without revealing it
    out.put("keyThumbprint", bindings.forRegistration(REGISTRATION_ID).thumbprint());
    return out;
  }

  /**
   * Gets the authorized client from Spring Security's manager. It sends a token request only when
   * there is no unexpired token.
   */
  private synchronized OAuth2AuthorizedClient token() {
    OAuth2AuthorizedClient client =
        manager.authorize(
            OAuth2AuthorizeRequest.withClientRegistrationId(REGISTRATION_ID)
                .principal(PRINCIPAL)
                .build());
    if (client == null) {
      throw new IllegalStateException("Spring Security did not return an authorized client");
    }
    return client;
  }

  private synchronized void forget() {
    clients.removeAuthorizedClient(REGISTRATION_ID, PRINCIPAL);
  }

  /**
   * {@code SalesforceDPoP} builds a {@code Salesforce} that sends {@code Authorization: DPoP} and a
   * new proof on every request; a Bearer header is never sent. Spring Security's authorized client
   * does not keep the token response's {@code instance_url}, so the instance URL is the origin of
   * the token URI, which is the My Domain URL.
   */
  private Salesforce api() {
    return salesforceDPoP.api(token());
  }

  private static String instanceUrl(OAuth2AuthorizedClient client) {
    URI tokenUri = URI.create(client.getClientRegistration().getProviderDetails().getTokenUri());
    return tokenUri.getScheme() + "://" + tokenUri.getAuthority();
  }

  private void requireAvailable() {
    if (!enabled || manager == null) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND,
          "Off. Set QUICKSTART_ENABLE_CLIENT_CREDENTIALS=true, SF_DPOP_CLIENT_ID and"
              + " SF_DPOP_CLIENT_SECRET, and restart.");
    }
  }
}
