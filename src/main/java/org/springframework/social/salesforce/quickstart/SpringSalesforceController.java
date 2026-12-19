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

import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.salesforce.api.InvalidAuthorizationException;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.AccessGrant;
import org.springframework.salesforce.connect.Pkce;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Flow 1: Spring Salesforce without Spring Security.
 *
 * <p>The library's {@code SalesforceOAuth2Client} runs the authorization code flow. Each user's
 * tokens live in <em>their own</em> HTTP session; nothing user specific is stored in a field,
 * because controllers are shared by every request.
 *
 * <p>Try it: open {@code /spring-salesforce/login}; you land back on the home page, logged in.
 */
@RestController
@RequestMapping("/spring-salesforce")
public class SpringSalesforceController {

  private static final Logger log = LoggerFactory.getLogger(SpringSalesforceController.class);
  private static final String TOKENS = "salesforce.tokens";
  static final String NAME = "salesforce.name";
  static final String PHOTO = "salesforce.photo-url";
  private static final String STATE = "salesforce.oauth.state";
  private static final String VERIFIER = "salesforce.oauth.pkce-verifier";
  private static final SecureRandom RANDOM = new SecureRandom();

  /** What we keep per user. Tokens are never returned in a response. */
  record Tokens(String accessToken, String refreshToken, String instanceUrl)
      implements Serializable {}

  private final SalesforceServiceProvider provider;
  private final SalesforceExamples examples;
  private final String redirectUri;
  private final String scope;

  public SpringSalesforceController(
      SalesforceServiceProvider provider,
      SalesforceExamples examples,
      @Value("${spring.salesforce.redirect-uri}") String redirectUri,
      @Value("${spring.salesforce.scope}") String scope) {
    this.provider = provider;
    this.examples = examples;
    this.redirectUri = redirectUri;
    this.scope = scope;
  }

  // ---- OAuth2 authorization code flow -------------------------------------------------------

  /**
   * Step 1: send the user to Salesforce. {@code state} is a random value we verify on return. The
   * PKCE verifier stays in the session; only its hash (the challenge) goes to Salesforce.
   */
  @GetMapping("/login")
  public ResponseEntity<Void> login(HttpSession session) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    session.setAttribute(STATE, state);
    String verifier = Pkce.generateCodeVerifier();
    session.setAttribute(VERIFIER, verifier);

    String url =
        provider
            .getOAuth2Client()
            .buildAuthorizeUrl(redirectUri, scope, state, Pkce.codeChallenge(verifier));
    return redirect(url);
  }

  /** Step 2: Salesforce redirects back here with a code, which we exchange for tokens. */
  @GetMapping("/oauth2/code")
  public ResponseEntity<Void> callback(
      @RequestParam(required = false) String code,
      @RequestParam(required = false) String state,
      @RequestParam(required = false) String error,
      HttpSession session) {
    String expected = (String) session.getAttribute(STATE);
    session.removeAttribute(STATE); // single use
    String verifier = (String) session.getAttribute(VERIFIER);
    session.removeAttribute(VERIFIER);
    if (expected == null
        || state == null
        || !MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OAuth state");
    }
    if (error != null || code == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Salesforce login failed: " + error);
    }

    AccessGrant grant = provider.getOAuth2Client().exchangeForAccess(code, redirectUri, verifier);
    Tokens tokens =
        new Tokens(grant.getAccessToken(), grant.getRefreshToken(), grant.getInstanceUrl());
    session.setAttribute(TOKENS, tokens);
    SalesforceExamples.Who who = examples.whoAmI(api(tokens)); // shown in the page header
    if (who != null) {
      session.setAttribute(NAME, who.name());
      session.setAttribute(PHOTO, who.photoUrl());
    }
    return redirect("/?flow=spring-salesforce");
  }

  /**
   * Revokes the user's tokens at Salesforce, then ends the session. Revoking the refresh token also
   * revokes the access tokens issued from it, so only one call is needed.
   */
  @PostMapping("/logout")
  public Map<String, String> logout(HttpSession session) {
    Tokens tokens = (Tokens) session.getAttribute(TOKENS);
    session.invalidate();
    if (tokens != null) {
      String token = tokens.refreshToken() != null ? tokens.refreshToken() : tokens.accessToken();
      try {
        provider.getOAuth2Client().revokeToken(token);
      } catch (RuntimeException e) {
        // Best effort: an already revoked or expired token must not block the logout
        log.warn("Could not revoke the Salesforce token: {}", e.getMessage());
      }
    }
    return Map.of("status", "logged out");
  }

  // ---- API examples ---------------------------------------------------------------------------

  @GetMapping("/me")
  public Object me(HttpSession session) {
    return call(session, examples::userDetails);
  }

  @GetMapping("/profile")
  public Object profile(HttpSession session) {
    return call(session, examples::chatterProfile);
  }

  @GetMapping("/versions")
  public Object versions(HttpSession session) {
    return call(session, examples::apiVersions);
  }

  @GetMapping("/sobjects")
  public Object sObjects(HttpSession session) {
    return call(session, examples::sObjects);
  }

  @GetMapping("/sobjects/{name}")
  public Object describe(@PathVariable String name, HttpSession session) {
    return call(session, sf -> examples.describe(sf, name));
  }

  @GetMapping("/query")
  public Object query(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      HttpSession session) {
    return call(session, sf -> examples.query(sf, soql));
  }

  @GetMapping("/query/all-pages")
  public Object queryAllPages(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      HttpSession session) {
    return call(session, sf -> examples.queryAllPages(sf, soql));
  }

  @GetMapping("/search")
  public Object search(@RequestParam("q") String term, HttpSession session) {
    return call(session, sf -> examples.search(sf, term));
  }

  @GetMapping("/recent")
  public Object recent(HttpSession session) {
    return call(session, examples::recent);
  }

  @GetMapping("/limits")
  public Object limits(HttpSession session) {
    return call(session, examples::limits);
  }

  @GetMapping("/communities")
  public Object communities(HttpSession session) {
    return call(session, examples::communities);
  }

  @GetMapping("/apex")
  public Object apex(HttpSession session) {
    return call(session, examples::apex);
  }

  @PostMapping("/demo/account-lifecycle")
  public Object accountLifecycle(HttpSession session) {
    return call(session, examples::accountLifecycle);
  }

  // ---- helpers --------------------------------------------------------------------------------

  /**
   * Builds a {@link Salesforce} for this user's session and runs {@code action}. If Salesforce
   * rejects the access token (it has expired) the refresh token is used to get a new one and the
   * action is retried once.
   */
  private <T> T call(HttpSession session, Function<Salesforce, T> action) {
    Tokens tokens = (Tokens) session.getAttribute(TOKENS);
    if (tokens == null) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Not connected. Open /spring-salesforce/login first.");
    }
    try {
      return action.apply(api(tokens));
    } catch (InvalidAuthorizationException expired) {
      if (tokens.refreshToken() == null) {
        throw expired;
      }
      AccessGrant refreshed = provider.getOAuth2Client().refreshAccess(tokens.refreshToken());
      String instanceUrl =
          refreshed.getInstanceUrl() != null ? refreshed.getInstanceUrl() : tokens.instanceUrl();
      // With refresh token rotation the response carries a new refresh token and the old one stops
      // working, so keep the new one (the old one stays when Salesforce sends none)
      String refreshToken =
          refreshed.getRefreshToken() != null ? refreshed.getRefreshToken() : tokens.refreshToken();
      tokens = new Tokens(refreshed.getAccessToken(), refreshToken, instanceUrl);
      session.setAttribute(TOKENS, tokens);
      return action.apply(api(tokens));
    }
  }

  /**
   * Always pass the instance URL for <em>this</em> user. {@code provider.getApi(token)} falls back
   * to the last instance URL the OAuth client saw, which is shared by all users.
   */
  private Salesforce api(Tokens tokens) {
    return provider.getApi(tokens.accessToken(), tokens.instanceUrl());
  }

  private static ResponseEntity<Void> redirect(String url) {
    return ResponseEntity.status(HttpStatus.FOUND)
        .header(HttpHeaders.LOCATION, URI.create(url).toString())
        .build();
  }
}
