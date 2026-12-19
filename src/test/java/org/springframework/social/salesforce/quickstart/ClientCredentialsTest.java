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
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

/** The client credentials examples: off by default, and the token request each one sends. */
@SpringBootTest(
    properties = {
      "SF_CLIENT_ID=test-key",
      "SF_CLIENT_SECRET=test-secret",
      "quickstart.salesforce.login-url=https://login.salesforce.com",
      "quickstart.client-credentials.enabled=false",
      "quickstart.client-credentials.client-id=",
      "quickstart.client-credentials.client-secret=",
      "quickstart.dpop.client-id=",
      "quickstart.dpop.client-secret="
    })
@AutoConfigureMockMvc
class ClientCredentialsTest {

  private static final String DOMAIN = "https://mydomain.my.salesforce.com";
  private static final String TOKEN_URL = DOMAIN + "/services/oauth2/token";
  private static final String FORM =
      "grant_type=client_credentials&client_id=id&client_secret=secret";

  @Autowired private MockMvc mvc;

  @Test
  void offByDefault() throws Exception {
    for (String path :
        new String[] {
          "/client-credentials/token",
          "/client-credentials/limits",
          "/dpop/token",
          "/dpop/limits",
          "/dpop-spring/token",
          "/dpop-spring/limits"
        }) {
      mvc.perform(get(path)).andExpect(status().isNotFound());
    }
  }

  @Test
  void enabledButWithoutACredentialStaysOff() {
    ClientCredentialsApi api = new ClientCredentialsApi(true, DOMAIN, null, null);
    assertThatThrownBy(api::tokenInfo)
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("SF_CC_CLIENT_ID");
    DPoPClientCredentialsApi dpop = new DPoPClientCredentialsApi(true, DOMAIN, null, null);
    assertThatThrownBy(dpop::tokenInfo)
        .isInstanceOf(ResponseStatusException.class)
        .hasMessageContaining("SF_DPOP_CLIENT_ID");
  }

  @Test
  void plainFlowSendsNoDPoPHeaderAndNeverReturnsTheToken() {
    SalesforceServiceProvider provider = provider();
    MockRestServiceServer server =
        MockRestServiceServer.createServer(provider.getOAuth2Client().getRestTemplate());
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(content().string(FORM))
        .andExpect(headerDoesNotExist("DPoP"))
        .andRespond(withSuccess(token("Bearer"), MediaType.APPLICATION_JSON));

    Map<String, Object> info = new ClientCredentialsApi(true, DOMAIN, null, provider).tokenInfo();

    server.verify();
    assertThat(info).containsEntry("tokenType", "Bearer").containsEntry("scope", "api");
    assertThat(info.toString()).doesNotContain("SECRET_TOKEN");
  }

  @Test
  void dpopFlowSignsTheTokenRequestAndNeverReturnsTheTokenOrKey() {
    SalesforceServiceProvider provider = provider();
    MockRestServiceServer server =
        MockRestServiceServer.createServer(provider.getOAuth2Client().getRestTemplate());
    // Salesforce first asks for a nonce, then accepts the retried, signed request
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(
            header("DPoP", org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())))
        .andRespond(
            withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .header("DPoP-Nonce", "nonce-1")
                .body("{\"error\":\"use_dpop_nonce\"}"));
    server
        .expect(requestTo(TOKEN_URL))
        .andExpect(
            header("DPoP", org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())))
        .andRespond(withSuccess(token("DPoP"), MediaType.APPLICATION_JSON));

    Map<String, Object> info =
        new DPoPClientCredentialsApi(true, DOMAIN, null, provider).tokenInfo();

    server.verify();
    assertThat(info).containsEntry("tokenType", "DPoP").containsKey("keyThumbprint");
    assertThat(info.toString()).doesNotContain("SECRET_TOKEN");
  }

  private static SalesforceServiceProvider provider() {
    return new SalesforceServiceProvider(
        "id", "secret", DOMAIN + "/services/oauth2/authorize", TOKEN_URL);
  }

  private static String token(String type) {
    return "{\"access_token\":\"SECRET_TOKEN\",\"instance_url\":\""
        + DOMAIN
        + "\",\"token_type\":\""
        + type
        + "\",\"scope\":\"api\"}";
  }
}
