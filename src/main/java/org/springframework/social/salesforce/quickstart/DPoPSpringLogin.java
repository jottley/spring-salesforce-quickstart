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
import jakarta.servlet.http.HttpSession;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.salesforce.dpop.DPoPBinding;
import org.springframework.salesforce.dpop.DPoPNonceProvider;
import org.springframework.salesforce.dpop.DPoPProofFactory;
import org.springframework.salesforce.security.DPoPTokenBindings;
import org.springframework.salesforce.security.SalesforceDPoP;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.stereotype.Component;

/**
 * The DPoP login done with Spring Security's {@code oauth2Client}: Spring Security runs the
 * redirect, the code exchange and the refresh (see {@link DPoPSpringLoginConfig} and {@link
 * SecurityConfig}) and keeps the tokens in the HTTP session; this class turns the stored client
 * into a {@link Salesforce} that signs its requests, and ends the session with a signed revoke.
 *
 * <p>It uses {@code oauth2Client}, not {@code oauth2Login}, on purpose: {@code oauth2Login} would
 * call Salesforce's userinfo endpoint with a plain Bearer header, which a DPoP-bound token refuses.
 * The name and photo for the page header come from a signed API call instead.
 */
@Component
public class DPoPSpringLogin {

  private static final Logger log = LoggerFactory.getLogger(DPoPSpringLogin.class);

  static final String NAME = "dpop-spring.name";
  static final String PHOTO = "dpop-spring.photo-url";

  private final OAuth2AuthorizedClientRepository authorizedClients;
  private final DPoPTokenBindings tokenBindings;
  private final SalesforceDPoP salesforceDPoP;
  private final SalesforceExamples examples;

  /** Only used to revoke: it carries the DPoP app's client authentication. Null when off. */
  private final SalesforceServiceProvider provider;

  @Autowired
  public DPoPSpringLogin(
      OAuth2AuthorizedClientRepository authorizedClients,
      DPoPTokenBindings tokenBindings,
      SalesforceDPoP salesforceDPoP,
      SalesforceExamples examples,
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${quickstart.dpop.client-id}") String clientId,
      @Value("${quickstart.dpop.client-secret}") String clientSecret) {
    this.authorizedClients = authorizedClients;
    this.tokenBindings = tokenBindings;
    this.salesforceDPoP = salesforceDPoP;
    this.examples = examples;
    String base = loginUrl.replaceAll("/+$", "");
    this.provider =
        clientId.isBlank()
            ? null
            : new SalesforceServiceProvider(
                clientId,
                clientSecret.isBlank() ? null : clientSecret,
                base + SalesforceServiceProvider.AUTHORIZE_PATH,
                base + SalesforceServiceProvider.TOKEN_PATH);
  }

  /** The stored authorized client of the current user, or {@code null} before login. */
  public OAuth2AuthorizedClient client(HttpServletRequest request) {
    Authentication principal = SecurityContextHolder.getContext().getAuthentication();
    return authorizedClients.loadAuthorizedClient(
        DPoPSpringLoginConfig.REGISTRATION_ID, principal, request);
  }

  /** Whether this session holds a DPoP login. */
  public boolean loggedIn(HttpServletRequest request) {
    return client(request) != null;
  }

  /**
   * A {@link Salesforce} that signs every request with the key of the client's refresh token. The
   * instance URL is the origin of the token URI, which is your My Domain URL.
   */
  public Salesforce api(OAuth2AuthorizedClient client) {
    return salesforceDPoP.userApi(client, tokenBindings);
  }

  /** What the session holds, without any token or key. */
  public Map<String, Object> tokenInfo(OAuth2AuthorizedClient client) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("tokenType", client.getAccessToken().getTokenType().getValue());
    out.put("scope", client.getAccessToken().getScopes());
    out.put("hasRefreshToken", client.getRefreshToken() != null);
    DPoPBinding binding =
        client.getRefreshToken() == null
            ? null
            : tokenBindings.find(client.getRefreshToken().getTokenValue());
    // The thumbprint identifies the key without revealing it
    out.put("keyThumbprint", binding != null ? binding.thumbprint() : null);
    return out;
  }

  /** The user's name for the header, read once with a signed call and kept in the session. */
  public String name(HttpServletRequest request) {
    remember(request);
    HttpSession session = request.getSession(false);
    return session == null ? null : (String) session.getAttribute(NAME);
  }

  /** Whether the user has a photo. */
  public boolean hasPhoto(HttpServletRequest request) {
    remember(request);
    HttpSession session = request.getSession(false);
    return session != null && session.getAttribute(PHOTO) != null;
  }

  private void remember(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    OAuth2AuthorizedClient client = client(request);
    if (session == null || client == null || session.getAttribute(NAME) != null) {
      return;
    }
    try {
      SalesforceExamples.Who who = examples.whoAmI(api(client));
      if (who != null) {
        session.setAttribute(NAME, who.name());
        session.setAttribute(PHOTO, who.photoUrl());
      }
    } catch (RuntimeException e) {
      log.warn("Could not read the user's name: {}", e.getMessage());
    }
  }

  /**
   * Fetches the user's photo with a signed request: the photo host is Salesforce too, so each URL
   * needs {@code Authorization: DPoP} and its own proof.
   */
  public PhotoProxy.Image photo(HttpServletRequest request, PhotoProxy photos) {
    OAuth2AuthorizedClient client = client(request);
    HttpSession session = request.getSession(false);
    String url = session == null ? null : (String) session.getAttribute(PHOTO);
    if (client == null || client.getRefreshToken() == null || url == null) {
      return null;
    }
    DPoPBinding binding = tokenBindings.find(client.getRefreshToken().getTokenValue());
    if (binding == null) {
      return null;
    }
    String token = client.getAccessToken().getTokenValue();
    ClientRegistration registration = client.getClientRegistration();
    DPoPNonceProvider nonces = salesforceDPoP.nonceProvider(registration);
    DPoPProofFactory proofs = new DPoPProofFactory();
    return photos.fetch(
        url,
        hop ->
            Map.of(
                "Authorization",
                "DPoP " + token,
                "DPoP",
                proofs.create(binding, "GET", hop, nonces.current(hop, binding), token)));
  }

  /**
   * Revokes the refresh token with a signed request, forgets the key and ends the session. Revoke
   * needs a proof: the plain {@code revokeToken(token)} would leave a DPoP session alive. Best
   * effort, so a token that is already dead does not block the logout.
   */
  public void logout(HttpServletRequest request, HttpServletResponse response) {
    OAuth2AuthorizedClient client = client(request);
    if (client != null && client.getRefreshToken() != null) {
      String refreshToken = client.getRefreshToken().getTokenValue();
      DPoPBinding binding = tokenBindings.find(refreshToken);
      if (binding != null && provider != null) {
        try {
          provider.getOAuth2Client().revokeToken(refreshToken, binding);
        } catch (RuntimeException e) {
          log.warn("Could not revoke the Salesforce token: {}", e.getMessage());
        }
      }
      tokenBindings.remove(refreshToken);
      authorizedClients.removeAuthorizedClient(
          DPoPSpringLoginConfig.REGISTRATION_ID,
          SecurityContextHolder.getContext().getAuthentication(),
          request,
          response);
    }
    HttpSession session = request.getSession(false);
    if (session != null) {
      session.removeAttribute(NAME);
      session.removeAttribute(PHOTO);
    }
  }
}
