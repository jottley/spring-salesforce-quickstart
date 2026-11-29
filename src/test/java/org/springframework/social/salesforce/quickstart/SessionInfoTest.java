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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/** The header and configuration box read from /api/session. */
@SpringBootTest(
    properties = {
      "SF_CLIENT_ID=test-key",
      "SF_CLIENT_SECRET=test-secret",
      // Pinned so a developer's own SF_LOGIN_URL / QUICKSTART_ENABLE_WRITES cannot change the
      // results
      "quickstart.salesforce.login-url=https://login.salesforce.com",
      "quickstart.enable-writes=false"
    })
@AutoConfigureMockMvc
class SessionInfoTest {

  @Autowired private MockMvc mvc;

  @Test
  void anonymousVisitorSeesConfigurationButNoUser() throws Exception {
    mvc.perform(get("/api/session"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.loggedIn").value(false))
        .andExpect(jsonPath("$.name").doesNotExist())
        .andExpect(jsonPath("$.config.clientConfigured").value(true))
        .andExpect(jsonPath("$.config.readme").value(SessionController.README))
        // Secrets never leave the server
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("test-secret"))));
  }

  @Test
  void nativeFlowUserIsShownByName() throws Exception {
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        "salesforce.tokens", new SpringSalesforceController.Tokens("a", "r", "https://i"));
    session.setAttribute(SpringSalesforceController.NAME, "Ada Lovelace");
    mvc.perform(get("/api/session").session(session))
        .andExpect(jsonPath("$.loggedIn").value(true))
        .andExpect(jsonPath("$.flow").value("spring-salesforce"))
        .andExpect(jsonPath("$.name").value("Ada Lovelace"));
  }

  @Test
  void photoIsOnlyOfferedWhenThereIsOne() throws Exception {
    MockHttpSession session = new MockHttpSession();
    session.setAttribute(
        "salesforce.tokens", new SpringSalesforceController.Tokens("a", "r", "https://i"));
    mvc.perform(get("/api/session").session(session))
        .andExpect(jsonPath("$.hasPhoto").value(false));
    mvc.perform(get("/api/session/photo").session(session)).andExpect(status().isNotFound());
    mvc.perform(get("/api/session/photo")).andExpect(status().isNotFound());

    session.setAttribute(
        SpringSalesforceController.PHOTO, "https://acme.file.force.com/profilephoto/x/T");
    mvc.perform(get("/api/session").session(session)).andExpect(jsonPath("$.hasPhoto").value(true));
  }

  @Test
  void tokenIsOnlySentToSalesforceHostsOverHttps() {
    var ok = java.net.URI.create("https://acme.file.force.com/profilephoto/1/T");
    var also = java.net.URI.create("https://acme.my.salesforce.com/img");
    org.assertj.core.api.Assertions.assertThat(PhotoProxy.allowed(ok)).isTrue();
    org.assertj.core.api.Assertions.assertThat(PhotoProxy.allowed(also)).isTrue();
    for (String bad :
        new String[] {
          "http://acme.file.force.com/x",
          "https://evil.example.com/x",
          "https://force.com.evil.com/x",
          "https://evilsalesforce.com/x",
          "file:///etc/passwd"
        }) {
      org.assertj.core.api.Assertions.assertThat(PhotoProxy.allowed(java.net.URI.create(bad)))
          .as(bad)
          .isFalse();
    }
  }
}
