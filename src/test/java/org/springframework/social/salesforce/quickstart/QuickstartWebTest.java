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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.server.ResponseStatusException;

/** Boots the whole app with dummy credentials; nothing here talks to Salesforce. */
@SpringBootTest(
    properties = {
      "SF_CLIENT_ID=test-key",
      "SF_CLIENT_SECRET=test-secret",
      // Configured, so the DPoP login answers 401 (not logged in) instead of 503 (switched off)
      "quickstart.dpop.client-id=test-dpop-key",
      // Pinned so a developer's own SF_LOGIN_URL / QUICKSTART_ENABLE_WRITES cannot change the
      // results
      "quickstart.salesforce.login-url=https://login.salesforce.com",
      "quickstart.enable-writes=false"
    })
@AutoConfigureMockMvc
class QuickstartWebTest {

  @Autowired private MockMvc mvc;

  @Test
  void landingPageIsPublic() throws Exception {
    mvc.perform(get("/index.html")).andExpect(status().isOk());
  }

  @Test
  void securityFlowRedirectsAnonymousUsersToLogin() throws Exception {
    mvc.perform(get("/spring-security/me")).andExpect(status().is3xxRedirection());
  }

  @Test
  void nativeLoginRedirectsToSalesforceWithState() throws Exception {
    MockHttpSession session = new MockHttpSession();
    MvcResult result =
        mvc.perform(get("/spring-salesforce/login").session(session))
            .andExpect(status().isFound())
            .andExpect(
                header()
                    .string(
                        "Location",
                        org.hamcrest.Matchers.startsWith("https://login.salesforce.com/")))
            .andReturn();
    String location = result.getResponse().getHeader("Location");
    assertThat(location)
        .contains("client_id=test-key", "state=", "code_challenge_method=S256", "code_challenge=");
  }

  @Test
  void securityLoginSendsPkceChallenge() throws Exception {
    mvc.perform(get("/oauth2/authorization/salesforce"))
        .andExpect(status().is3xxRedirection())
        .andExpect(
            header()
                .string(
                    "Location",
                    org.hamcrest.Matchers.containsString("code_challenge_method=S256")));
  }

  @Test
  void homePageShowsLoginLinksAndExamples() throws Exception {
    String html = mvc.perform(get("/index.html")).andReturn().getResponse().getContentAsString();
    assertThat(html).contains("/spring-salesforce/login", "/spring-security/me", "flow");
  }

  @Test
  void theDPoPSpringLoginSendsTheKeyThumbprintAndPkce() throws Exception {
    MvcResult result =
        mvc.perform(get("/oauth2/authorization/salesforce-dpop-code"))
            .andExpect(status().is3xxRedirection())
            .andReturn();
    String location = result.getResponse().getRedirectedUrl();
    assertThat(location).contains("/services/oauth2/authorize");
    assertThat(location).contains("dpop_jkt=").contains("code_challenge=").contains("S256");
    // Only the thumbprint is sent; the key stays in the session
    assertThat(location).doesNotContain("private");
    assertThat(location).contains("redirect_uri=http://localhost/dpop-spring-code/callback");
  }

  @Test
  void thePlainLoginIsNotMadeDPoP() throws Exception {
    MvcResult result =
        mvc.perform(get("/oauth2/authorization/salesforce"))
            .andExpect(status().is3xxRedirection())
            .andReturn();
    assertThat(result.getResponse().getRedirectedUrl()).doesNotContain("dpop_jkt");
  }

  @Test
  void everyExampleIsAlsoAvailableForTheDPoPSpringLogin() throws Exception {
    for (String path :
        new String[] {
          "/token",
          "/me",
          "/profile",
          "/versions",
          "/sobjects",
          "/sobjects/Account",
          "/query",
          "/query/all-pages",
          "/search?q=a",
          "/recent",
          "/limits",
          "/communities",
          "/apex"
        }) {
      // Not logged in: Spring Security starts the authorization code flow
      MvcResult result =
          mvc.perform(get("/dpop-spring-code" + path))
              .andExpect(status().is3xxRedirection())
              .andReturn();
      assertThat(result.getResponse().getRedirectedUrl())
          .as(path)
          .contains("/services/oauth2/authorize")
          .contains("dpop_jkt=");
    }
  }

  @Test
  void theDPoPSpringWritesStayBehindLogin() throws Exception {
    mvc.perform(post("/dpop-spring-code/demo/account-lifecycle").with(csrf()))
        .andExpect(status().is3xxRedirection());
  }

  @Test
  void everyExampleIsAlsoAvailableForTheDPoPLogin() throws Exception {
    // Not logged in: a mapping that exists answers 401, a missing one 404
    for (String path :
        new String[] {
          "/me", "/profile", "/versions", "/sobjects", "/sobjects/Account", "/query",
          "/query/all-pages", "/search?q=acme", "/recent", "/limits", "/communities", "/apex"
        }) {
      mvc.perform(get("/dpop-code" + path)).andExpect(status().isUnauthorized());
    }
  }

  @Test
  void dpopWritesStayBehindTheSwitch() throws Exception {
    // Without a login there is nothing to write with; with one, accountLifecycle itself refuses
    // unless quickstart.enable-writes=true (see SalesforceExamplesTest)
    mvc.perform(post("/dpop-code/demo/account-lifecycle").with(csrf()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void nativeLogoutEndsTheSession() throws Exception {
    MockHttpSession session = new MockHttpSession();
    mvc.perform(post("/spring-salesforce/logout").with(csrf()).session(session))
        .andExpect(status().isOk());
    assertThat(session.isInvalid()).isTrue();
  }

  @Test
  void securityLogoutRedirectsHome() throws Exception {
    mvc.perform(post("/logout").with(csrf()))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "/"));
  }

  @Test
  void nativeCallbackRejectsWrongState() throws Exception {
    mvc.perform(get("/spring-salesforce/login").session(new MockHttpSession()));
    mvc.perform(
            get("/spring-salesforce/oauth2/code")
                .param("code", "abc")
                .param("state", "forged")
                .session(new MockHttpSession()))
        .andExpect(status().isBadRequest());
  }

  @Test
  void nativeApiRequiresLogin() throws Exception {
    mvc.perform(get("/spring-salesforce/me")).andExpect(status().isUnauthorized());
  }

  @Test
  void postsRequireCsrfToken() throws Exception {
    mvc.perform(post("/spring-salesforce/demo/account-lifecycle"))
        .andExpect(status().isForbidden());
  }

  @Test
  void instanceUrlComesFromUserinfoUrls() {
    OAuth2User user =
        new DefaultOAuth2User(
            java.util.List.of(),
            Map.of(
                "preferred_username",
                "u",
                "urls",
                Map.of("rest", "https://acme.my.salesforce.com/services/data/v{version}/")),
            "preferred_username");
    assertThat(SpringSecurityController.instanceUrl(user))
        .isEqualTo("https://acme.my.salesforce.com");

    OAuth2User none =
        new DefaultOAuth2User(
            java.util.List.of(), Map.of("preferred_username", "u"), "preferred_username");
    org.assertj.core.api.Assertions.assertThatThrownBy(
            () -> SpringSecurityController.instanceUrl(none))
        .isInstanceOf(ResponseStatusException.class);
  }
}
