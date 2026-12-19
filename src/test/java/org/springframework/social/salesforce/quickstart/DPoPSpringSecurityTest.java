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

import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.salesforce.dpop.DPoPException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * The Spring Security DPoP client credentials example: Spring Security's authorized client manager
 * gets the token, and the library signs the request and answers Salesforce's nonce challenge.
 */
class DPoPSpringSecurityTest {

  private static final String DOMAIN = "https://mydomain.my.salesforce.com";
  private static final String TOKEN_URL = DOMAIN + "/services/oauth2/token";

  private MockRestServiceServer server;
  private DPoPSpringSecurityApi api;

  @BeforeEach
  void setUp() {
    RestTemplate template = new RestTemplate();
    server = MockRestServiceServer.bindTo(template).build();
    api =
        new DPoPSpringSecurityApi(
            true,
            DOMAIN,
            "id",
            "secret",
            "api",
            builder -> builder.requestFactory(template.getRequestFactory()));
  }

  @Test
  void enabledButWithoutACredentialStaysOff() {
    DPoPSpringSecurityApi off = new DPoPSpringSecurityApi(true, DOMAIN, "", "", "");
    assertThatThrownBy(off::tokenInfo)
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("SF_DPOP_CLIENT_ID");
  }

  @Test
  void disabledStaysOffEvenWithACredential() {
    DPoPSpringSecurityApi off = new DPoPSpringSecurityApi(false, DOMAIN, "id", "secret", "");
    assertThatThrownBy(off::tokenInfo).isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void getsADPoPTokenAnswersTheNonceChallengeAndNeverReturnsTheTokenOrKey() {
    expectChallenge();
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(header("DPoP", Matchers.not(Matchers.emptyOrNullString())))
        .andExpect(content().string(Matchers.containsString("grant_type=client_credentials")))
        .andRespond(withSuccess(token("DPoP"), MediaType.APPLICATION_JSON));

    Map<String, Object> info = api.tokenInfo();

    server.verify();
    assertThat(info)
        .containsEntry("tokenType", "DPoP")
        .containsEntry("scope", "api")
        .containsEntry("instanceUrl", DOMAIN)
        .containsKey("keyThumbprint");
    assertThat(info.toString()).doesNotContain("SECRET_TOKEN");
  }

  @Test
  void anUnexpiredTokenIsReusedWithoutANewTokenRequest() {
    expectChallenge();
    server
        .expect(requestTo(TOKEN_URL))
        .andRespond(withSuccess(token("DPoP"), MediaType.APPLICATION_JSON));

    Map<String, Object> first = api.tokenInfo();
    Map<String, Object> second = api.tokenInfo();

    // Only the two token requests above were expected; a third would fail the server
    server.verify();
    assertThat(second).isEqualTo(first);
  }

  @Test
  void aBearerTokenFailsClosed() {
    expectChallenge();
    server
        .expect(requestTo(TOKEN_URL))
        .andRespond(withSuccess(token("Bearer"), MediaType.APPLICATION_JSON));

    assertThatThrownBy(api::tokenInfo).isInstanceOf(DPoPException.class);
  }

  private void expectChallenge() {
    server
        .expect(requestTo(TOKEN_URL))
        .andRespond(
            withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .header("DPoP-Nonce", "nonce-1")
                .body("{\"error\":\"use_dpop_nonce\"}"));
  }

  private static String token(String type) {
    return "{\"access_token\":\"SECRET_TOKEN\",\"instance_url\":\""
        + DOMAIN
        + "\",\"token_type\":\""
        + type
        + "\",\"scope\":\"api\",\"expires_in\":3600}";
  }
}
