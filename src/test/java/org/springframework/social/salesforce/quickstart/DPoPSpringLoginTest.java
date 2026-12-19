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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.salesforce.dpop.DPoPBinding;
import org.springframework.salesforce.security.DPoPTokenBindings;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The DPoP login through Spring Security, end to end except for Salesforce: the authorization
 * request, the callback handled by Spring Security, and a call that finds the stored client.
 */
@SpringBootTest(
    properties = {
      "quickstart.dpop.client-id=test-dpop-key",
      "quickstart.salesforce.login-url=https://login.salesforce.com"
    })
@AutoConfigureMockMvc
class DPoPSpringLoginTest {

  @Autowired private MockMvc mvc;
  @Autowired private DPoPTokenBindings tokenBindings;

  @MockitoBean
  private OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> codeClient;

  @Test
  void theCallbackStoresTheClientAndLaterCallsFindIt() throws Exception {
    DPoPBinding binding = DPoPBinding.generate();
    when(codeClient.getTokenResponse(any()))
        .thenAnswer(
            call -> {
              tokenBindings.save("rt-1", binding);
              return OAuth2AccessTokenResponse.withToken("at-1")
                  .tokenType(OAuth2AccessToken.TokenType.DPOP)
                  .refreshToken("rt-1")
                  .expiresIn(3600)
                  .scopes(java.util.Set.of("api", "refresh_token"))
                  .build();
            });
    MockHttpSession session = new MockHttpSession();

    MvcResult start =
        mvc.perform(get("/oauth2/authorization/salesforce-dpop-code").session(session))
            .andExpect(status().is3xxRedirection())
            .andReturn();
    String state = param(start.getResponse().getRedirectedUrl(), "state");

    MvcResult callback =
        mvc.perform(
                get("/dpop-spring-code/callback")
                    .param("code", "abc")
                    .param("state", state)
                    .session(session))
            .andExpect(status().is3xxRedirection())
            .andReturn();

    MvcResult token = mvc.perform(get("/dpop-spring-code/token").session(session)).andReturn();
    MvcResult who = mvc.perform(get("/api/session").session(session)).andReturn();
    assertThat(who.getResponse().getContentAsString())
        .contains("\"flow\":\"dpop-spring-code\"")
        .contains("\"loggedIn\":true");
    assertThat(token.getResponse().getStatus()).isEqualTo(200);
    assertThat(token.getResponse().getContentAsString())
        .contains("DPoP")
        .contains(binding.thumbprint());
  }

  private static String param(String url, String name) {
    for (String pair : URI.create(url).getRawQuery().split("&")) {
      if (pair.startsWith(name + "=")) {
        return java.net.URLDecoder.decode(
            pair.substring(name.length() + 1), java.nio.charset.StandardCharsets.UTF_8);
      }
    }
    throw new IllegalStateException(name);
  }

  @Test
  void aFailedExchangeIsNotReportedAsALogin() throws Exception {
    when(codeClient.getTokenResponse(any()))
        .thenThrow(
            new org.springframework.security.oauth2.core.OAuth2AuthorizationException(
                new org.springframework.security.oauth2.core.OAuth2Error(
                    "invalid_client", "invalid client credentials", null)));
    MockHttpSession session = new MockHttpSession();
    String state =
        param(
            mvc.perform(get("/oauth2/authorization/salesforce-dpop-code").session(session))
                .andReturn()
                .getResponse()
                .getRedirectedUrl(),
            "state");
    MvcResult callback =
        mvc.perform(
                get("/dpop-spring-code/callback")
                    .param("code", "abc")
                    .param("state", state)
                    .session(session))
            .andReturn();
    String next = callback.getResponse().getRedirectedUrl();
    if (next != null && next.startsWith("http://localhost/dpop-spring-code/callback")) {
      next =
          mvc.perform(
                  get(URI.create(next).getRawPath() + "?" + URI.create(next).getRawQuery())
                      .session(session))
              .andReturn()
              .getResponse()
              .getRedirectedUrl();
    }
    assertThat(next).startsWith("/?login_error=").doesNotContain("flow=");
    assertThat(
            mvc.perform(get("/api/session").session(session))
                .andReturn()
                .getResponse()
                .getContentAsString())
        .contains("\"loggedIn\":false");
  }
}
