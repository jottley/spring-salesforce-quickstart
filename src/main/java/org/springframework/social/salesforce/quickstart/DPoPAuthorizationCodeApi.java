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

import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.salesforce.api.InvalidAuthorizationException;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.AccessGrant;
import org.springframework.salesforce.connect.DPoPReauthorizationRequiredException;
import org.springframework.salesforce.connect.DPoPRefreshCoordinator;
import org.springframework.salesforce.connect.DPoPRefreshStore;
import org.springframework.salesforce.connect.Pkce;
import org.springframework.salesforce.connect.RotatedTokenNotPersistedException;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.salesforce.dpop.DPoPBinding;
import org.springframework.salesforce.dpop.DPoPNonceProvider;
import org.springframework.salesforce.dpop.DPoPProofFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/**
 * The authorization code flow for an app that requires DPoP (RFC 9449), with a refresh token.
 *
 * <p>The key is made at login, because Salesforce wants its thumbprint ({@code dpop_jkt}) on the
 * authorize request, and it stays in the user's server-side session beside {@code state} and the
 * PKCE verifier: never in a cookie, a URL or a response. After the code exchange the refresh token
 * and the key are kept through a {@link DPoPRefreshStore}. Salesforce rotates the refresh token on
 * every refresh, and replaying an old one revokes the whole family, so refreshing goes through the
 * library's {@link DPoPRefreshCoordinator}, which saves the new token before anyone uses the new
 * access token.
 *
 * <p><b>The store here is an example.</b> It keeps the credential in the HTTP session, so it is
 * lost when the session ends and is only as safe as the session store. A real application would
 * encrypt the refresh token and the key and keep them in a database or vault.
 *
 * <p>Uses the same app as the DPoP client credentials examples ({@code SF_DPOP_CLIENT_ID}); its
 * callback URL list must include {@code quickstart.dpop.redirect-uri}.
 */
@Component
public class DPoPAuthorizationCodeApi {

  private static final Logger log = LoggerFactory.getLogger(DPoPAuthorizationCodeApi.class);
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String STATE = "dpop.oauth.state";
  private static final String VERIFIER = "dpop.oauth.pkce-verifier";
  private static final String PENDING_KEY = "dpop.oauth.pending-key";
  private static final String CREDENTIAL = "dpop.credential";
  private static final String ACCESS = "dpop.access";
  static final String NAME = "dpop.name";
  static final String PHOTO = "dpop.photo-url";

  /** The short-lived part of the session: never returned in a response. */
  private record Access(String accessToken, String instanceUrl, String scope)
      implements Serializable {}

  /** A key pair in the form a database column would hold it. */
  private record SavedKey(byte[] privateKeyPkcs8, byte[] publicKeyX509) implements Serializable {

    static SavedKey of(DPoPBinding binding) {
      return new SavedKey(binding.privateKeyPkcs8(), binding.publicKeyX509());
    }

    DPoPBinding binding() {
      return DPoPBinding.of(privateKeyPkcs8, publicKeyX509);
    }
  }

  /** What the example store keeps: the refresh token, the key and the instance URL. */
  private record Saved(String refreshToken, SavedKey key, String instanceUrl)
      implements Serializable {}

  /**
   * The example {@link DPoPRefreshStore}: the credential lives in the current HTTP session, and the
   * key is the session id. The key pair is stored as bytes, the way a real store would persist it.
   */
  static final class SessionRefreshStore implements DPoPRefreshStore {

    private static HttpSession session(String key) {
      var attributes = RequestContextHolder.getRequestAttributes();
      if (!(attributes instanceof ServletRequestAttributes servlet)) {
        throw new IllegalStateException("No current request");
      }
      HttpSession session = servlet.getRequest().getSession(false);
      if (session == null || !session.getId().equals(key)) {
        throw new IllegalStateException("The key does not belong to the current session");
      }
      return session;
    }

    @Override
    public Credential load(String key) {
      Saved saved = (Saved) session(key).getAttribute(CREDENTIAL);
      return saved == null
          ? null
          : new Credential(saved.refreshToken(), saved.key().binding(), saved.instanceUrl());
    }

    @Override
    public void save(String key, Credential credential) {
      session(key)
          .setAttribute(
              CREDENTIAL,
              new Saved(
                  credential.refreshToken(),
                  SavedKey.of(credential.binding()),
                  credential.instanceUrl()));
    }

    @Override
    public void invalidate(String key) {
      session(key).removeAttribute(CREDENTIAL);
    }
  }

  private final SalesforceServiceProvider provider;
  private final DPoPRefreshCoordinator coordinator;
  private final DPoPRefreshStore store = new SessionRefreshStore();
  private final String redirectUri;
  private final String scope;

  @Autowired
  public DPoPAuthorizationCodeApi(
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${quickstart.dpop.client-id}") String clientId,
      @Value("${quickstart.dpop.client-secret}") String clientSecret,
      @Value("${quickstart.dpop.redirect-uri}") String redirectUri,
      @Value("${quickstart.dpop.scope}") String scope) {
    this(
        clientId.isBlank()
            ? null
            : new SalesforceServiceProvider(
                clientId,
                clientSecret.isBlank() ? null : clientSecret,
                loginUrl.replaceAll("/+$", "") + SalesforceServiceProvider.AUTHORIZE_PATH,
                loginUrl.replaceAll("/+$", "") + SalesforceServiceProvider.TOKEN_PATH),
        redirectUri,
        scope);
  }

  /** Lets a test supply the provider. */
  DPoPAuthorizationCodeApi(SalesforceServiceProvider provider, String redirectUri, String scope) {
    this.provider = provider;
    this.redirectUri = redirectUri;
    this.scope = scope;
    this.coordinator =
        provider == null ? null : new DPoPRefreshCoordinator(provider.getOAuth2Client(), store);
  }

  /**
   * Step 1: makes the key, keeps it in the session with {@code state} and the PKCE verifier, and
   * returns the Salesforce URL to send the user to. The URL carries the key's thumbprint, not the
   * key.
   */
  public String login(HttpSession session) {
    requireConfigured();
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    String verifier = Pkce.generateCodeVerifier();
    DPoPBinding binding = DPoPBinding.generate();
    session.setAttribute(STATE, state);
    session.setAttribute(VERIFIER, verifier);
    session.setAttribute(PENDING_KEY, SavedKey.of(binding));
    return provider
        .getOAuth2Client()
        .buildAuthorizeUrl(redirectUri, scope, state, Pkce.codeChallenge(verifier), binding);
  }

  /**
   * Step 2: checks {@code state}, exchanges the code with the key made at login, and keeps the
   * refresh token and the key in the store. The library signs the exchange, answers Salesforce's
   * nonce challenge, and throws {@code DPoPException} if the token is not DPoP-bound.
   */
  public void complete(HttpSession session, String code, String state, String error) {
    requireConfigured();
    String expected = (String) session.getAttribute(STATE);
    String verifier = (String) session.getAttribute(VERIFIER);
    SavedKey key = (SavedKey) session.getAttribute(PENDING_KEY);
    session.removeAttribute(STATE); // single use
    session.removeAttribute(VERIFIER);
    session.removeAttribute(PENDING_KEY);
    if (expected == null
        || state == null
        || !MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OAuth state");
    }
    if (error != null || code == null || key == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Salesforce login failed: " + error);
    }
    DPoPBinding binding = key.binding();
    AccessGrant grant =
        provider.getOAuth2Client().exchangeForAccess(code, redirectUri, verifier, binding);
    session.setAttribute(
        ACCESS, new Access(grant.getAccessToken(), grant.getInstanceUrl(), grant.getScope()));
    if (grant.getRefreshToken() != null) {
      store.save(
          session.getId(),
          new DPoPRefreshStore.Credential(
              grant.getRefreshToken(), binding, grant.getInstanceUrl()));
    }
  }

  /**
   * Runs {@code action} with a {@link Salesforce} that signs every request. If Salesforce rejects
   * the access token, the coordinator refreshes it (saving the rotated refresh token first) and the
   * action is retried once.
   */
  public <T> T call(HttpSession session, Function<Salesforce, T> action) {
    requireConfigured();
    Access access = access(session);
    try {
      return action.apply(api(session, access));
    } catch (InvalidAuthorizationException rejected) {
      access = refresh(session, access);
      return action.apply(api(session, access));
    }
  }

  /** Keeps the user's name and photo URL for the page header. Neither is secret. */
  public void rememberUser(HttpSession session, SalesforceExamples.Who who) {
    session.setAttribute(NAME, who.name());
    session.setAttribute(PHOTO, who.photoUrl());
  }

  /**
   * Fetches the user's photo with a signed request: the photo host is Salesforce too, so it needs
   * {@code Authorization: DPoP} and a proof for each URL, not the Bearer header the plain proxy
   * sends.
   */
  public PhotoProxy.Image photo(HttpSession session, PhotoProxy photos) {
    Access access = (Access) session.getAttribute(ACCESS);
    String url = (String) session.getAttribute(PHOTO);
    DPoPRefreshStore.Credential credential = store.load(session.getId());
    if (provider == null || access == null || url == null || credential == null) {
      return null;
    }
    DPoPBinding binding = credential.binding();
    DPoPProofFactory proofs = new DPoPProofFactory();
    DPoPNonceProvider nonces = provider.getOAuth2Client().dpopNonceProvider();
    return photos.fetch(
        url,
        hop ->
            Map.of(
                "Authorization",
                "DPoP " + access.accessToken(),
                "DPoP",
                proofs.create(
                    binding, "GET", hop, nonces.current(hop, binding), access.accessToken())));
  }

  /** Whether the session holds a DPoP login. */
  public boolean loggedIn(HttpSession session) {
    return session != null && session.getAttribute(ACCESS) != null;
  }

  /** What the session holds, without any token or key. */
  public Map<String, Object> tokenInfo(HttpSession session) {
    requireConfigured();
    Access access = access(session);
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("tokenType", "DPoP");
    out.put("scope", access.scope());
    out.put("instanceUrl", access.instanceUrl());
    DPoPRefreshStore.Credential credential = store.load(session.getId());
    out.put("hasRefreshToken", credential != null);
    // The thumbprint identifies the key without revealing it
    out.put("keyThumbprint", credential != null ? credential.binding().thumbprint() : null);
    return out;
  }

  /**
   * Refreshes through the coordinator. When the refresh token no longer works, or the new one could
   * not be saved, the session's access ends and the user logs in again.
   */
  private Access refresh(HttpSession session, Access old) {
    try {
      AccessGrant grant = coordinator.refresh(session.getId());
      String instanceUrl =
          grant.getInstanceUrl() != null ? grant.getInstanceUrl() : old.instanceUrl();
      Access fresh = new Access(grant.getAccessToken(), instanceUrl, old.scope());
      session.setAttribute(ACCESS, fresh);
      return fresh;
    } catch (DPoPReauthorizationRequiredException e) {
      session.removeAttribute(ACCESS);
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "The Salesforce session has ended. Log in again.", e);
    } catch (RotatedTokenNotPersistedException e) {
      // The new refresh token exists only in e.getGrant(). This example cannot recover it
      session.removeAttribute(ACCESS);
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Could not save the refreshed session. Log in again.", e);
    }
  }

  /**
   * Revokes the session at Salesforce, with a proof signed by the session's key, then ends the HTTP
   * session. The plain {@code revokeToken(token)} sends no proof and would leave a DPoP session
   * alive.
   */
  public void logout(HttpSession session) {
    DPoPRefreshStore.Credential credential = null;
    try {
      credential = store.load(session.getId());
    } catch (RuntimeException e) {
      log.warn("Could not read the stored credential: {}", e.getMessage());
    }
    session.invalidate();
    if (credential != null && provider != null) {
      try {
        provider.getOAuth2Client().revokeToken(credential.refreshToken(), credential.binding());
      } catch (RuntimeException e) {
        // Best effort: an already revoked or expired token must not block the logout
        log.warn("Could not revoke the Salesforce token: {}", e.getMessage());
      }
    }
  }

  /** Builds a client whose requests carry {@code Authorization: DPoP} and a new proof. */
  private Salesforce api(HttpSession session, Access access) {
    DPoPRefreshStore.Credential credential = store.load(session.getId());
    if (credential == null) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Log in again.");
    }
    return provider.getApi(access.accessToken(), access.instanceUrl(), credential.binding());
  }

  private static Access access(HttpSession session) {
    Access access = (Access) session.getAttribute(ACCESS);
    if (access == null) {
      throw new ResponseStatusException(
          HttpStatus.UNAUTHORIZED, "Not connected. Open /dpop-code/login first.");
    }
    return access;
  }

  private void requireConfigured() {
    if (provider == null) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE,
          "Set SF_DPOP_CLIENT_ID (and SF_DPOP_CLIENT_SECRET if the app has one) to use this example.");
    }
  }
}
