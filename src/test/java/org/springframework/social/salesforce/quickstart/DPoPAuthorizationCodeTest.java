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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.salesforce.api.InvalidAuthorizationException;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * The DPoP authorization code example: the key made at login, the code exchange, refreshing through
 * the library's coordinator, and a logout that revokes with a proof.
 */
class DPoPAuthorizationCodeTest {

  private static final String DOMAIN = "https://mydomain.my.salesforce.com";
  private static final String TOKEN_URL = DOMAIN + "/services/oauth2/token";
  private static final String REVOKE_URL = DOMAIN + "/services/oauth2/revoke";
  private static final String REDIRECT = "http://localhost:8080/dpop-code/oauth2/code";

  private MockRestServiceServer server;
  private DPoPAuthorizationCodeApi api;
  private MockHttpSession session;

  @BeforeEach
  void setUp() {
    SalesforceServiceProvider provider =
        new SalesforceServiceProvider(
            "id",
            "secret",
            DOMAIN + SalesforceServiceProvider.AUTHORIZE_PATH,
            DOMAIN + SalesforceServiceProvider.TOKEN_PATH);
    server = MockRestServiceServer.createServer(provider.getOAuth2Client().getRestTemplate());
    api = new DPoPAuthorizationCodeApi(provider, REDIRECT, "api refresh_token");
    session = new MockHttpSession();
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSession(session);
    // The example store finds the session through the current request
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  @AfterEach
  void tearDown() {
    RequestContextHolder.resetRequestAttributes();
  }

  private static String token(String access, String refresh) {
    return "{\"access_token\":\""
        + access
        + "\",\"refresh_token\":\""
        + refresh
        + "\",\"instance_url\":\""
        + DOMAIN
        + "\",\"token_type\":\"DPoP\",\"scope\":\"api refresh_token\"}";
  }

  private static Map<String, String> params(String url) {
    return UriComponentsBuilder.fromUri(URI.create(url))
        .build()
        .getQueryParams()
        .toSingleValueMap();
  }

  /** Logs in and completes the callback with a code, returning the key thumbprint. */
  private String logIn() {
    Map<String, String> query = params(api.login(session));
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(header("DPoP", Matchers.not(Matchers.emptyOrNullString())))
        .andRespond(withSuccess(token("at0", "rt0"), MediaType.APPLICATION_JSON));
    api.complete(session, "the-code", query.get("state"), null);
    server.verify();
    server.reset(); // later expectations can only be added to a reset server
    return query.get("dpop_jkt");
  }

  @Test
  void loginKeepsTheKeyInTheSessionAndSendsOnlyItsThumbprint() {
    String url = api.login(session);
    Map<String, String> query = params(url);

    assertThat(query).containsKeys("dpop_jkt", "code_challenge", "state");
    assertThat(query).containsEntry("code_challenge_method", "S256");
    assertThat(session.getAttribute("dpop.oauth.pending-key")).isNotNull();
    assertThat(session.getAttribute("dpop.oauth.pkce-verifier")).isNotNull();
    assertThat(url).doesNotContain(session.getAttribute("dpop.oauth.pkce-verifier").toString());
  }

  @Test
  void theCodeExchangeUsesTheKeyFromLoginAndAnswersTheNonceChallenge() {
    Map<String, String> query = params(api.login(session));
    server
        .expect(requestTo(TOKEN_URL))
        .andRespond(
            withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .header("DPoP-Nonce", "n1")
                .body("{\"error\":\"use_dpop_nonce\"}"));
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(content().string(Matchers.containsString("code=the-code")))
        .andExpect(content().string(Matchers.containsString("code_verifier=")))
        .andRespond(withSuccess(token("at0", "rt0"), MediaType.APPLICATION_JSON));

    api.complete(session, "the-code", query.get("state"), null);

    Map<String, Object> info = api.tokenInfo(session);
    assertThat(info).containsEntry("tokenType", "DPoP").containsEntry("hasRefreshToken", true);
    // The key that was bound at login is the one the session holds now
    assertThat(info).containsEntry("keyThumbprint", query.get("dpop_jkt"));
    assertThat(info.toString()).doesNotContain("at0").doesNotContain("rt0");
    assertThat(session.getAttribute("dpop.oauth.pending-key")).isNull();
    server.verify();
  }

  @Test
  void aWrongStateIsRejected() {
    api.login(session);
    assertThatThrownBy(() -> api.complete(session, "c", "forged", null))
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("Invalid OAuth state");
  }

  @Test
  void aRejectedAccessTokenIsRefreshedAndTheRotatedTokenIsKept() {
    logIn();
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(content().string(Matchers.containsString("refresh_token=rt0")))
        .andRespond(withSuccess(token("at1", "rt1"), MediaType.APPLICATION_JSON));
    AtomicInteger attempts = new AtomicInteger();

    String result =
        api.call(
            session,
            sf -> {
              if (attempts.getAndIncrement() == 0) {
                throw new InvalidAuthorizationException("expired");
              }
              return "ok";
            });

    assertThat(result).isEqualTo("ok");
    assertThat(attempts).hasValue(2);

    // A second refresh must present the rotated token, not the first one
    server.verify();
    server.reset();
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(content().string(Matchers.containsString("refresh_token=rt1")))
        .andRespond(withSuccess(token("at2", "rt2"), MediaType.APPLICATION_JSON));
    AtomicInteger again = new AtomicInteger();
    api.call(
        session,
        sf -> {
          if (again.getAndIncrement() == 0) {
            throw new InvalidAuthorizationException("expired");
          }
          return "ok";
        });
    server.verify();
  }

  @Test
  void aDeadRefreshTokenEndsTheSession() {
    logIn();
    server
        .expect(requestTo(TOKEN_URL))
        .andRespond(
            withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_grant\",\"error_description\":\"expired\"}"));

    assertThatThrownBy(
            () ->
                api.call(
                    session,
                    sf -> {
                      throw new InvalidAuthorizationException("expired");
                    }))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));

    assertThat(session.getAttribute("dpop.access")).isNull();
    assertThat(session.getAttribute("dpop.credential")).isNull();
  }

  @Test
  void logoutRevokesWithAProofAndEndsTheSession() {
    logIn();
    server
        .expect(requestTo(REVOKE_URL))
        .andExpect(content().string(Matchers.containsString("token=rt0")))
        .andExpect(header("DPoP", Matchers.not(Matchers.emptyOrNullString())))
        .andRespond(withSuccess());

    api.logout(session);

    assertThat(session.isInvalid()).isTrue();
    server.verify();
  }

  @Test
  void aFailedRevokeStillEndsTheSession() {
    logIn();
    server.expect(requestTo(REVOKE_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

    api.logout(session);

    assertThat(session.isInvalid()).isTrue();
  }

  @Test
  void withoutALoginThereIsNothingToCall() {
    assertThatThrownBy(() -> api.call(session, sf -> "x"))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
  }

  @Test
  void withoutAnAppItStaysOff() {
    DPoPAuthorizationCodeApi off = new DPoPAuthorizationCodeApi(null, REDIRECT, "api");
    assertThatThrownBy(() -> off.login(session))
        .isInstanceOfSatisfying(
            ResponseStatusException.class,
            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
  }
}
