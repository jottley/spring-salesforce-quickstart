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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/** The "Show Java" dialogs must always be backed by real, current source. */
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
class ExamplesTest {

  private static final java.util.regex.Pattern STRING_LITERAL =
      java.util.regex.Pattern.compile("\"(\\\\.|[^\"\\\\])*\"");

  @Autowired private MockMvc mvc;
  @Autowired private ExamplesController controller;

  @Test
  void everyCatalogEntryResolvesToSource() {
    List<ExamplesController.ExampleView> views = controller.examples();
    assertThat(views).hasSameSizeAs(ExampleCatalog.all());
    views.forEach(
        v -> {
          assertThat(v.snippets()).as(v.id()).isNotEmpty();
          v.snippets()
              .forEach(s -> assertThat(s.code()).as(v.id() + " / " + s.caption()).isNotBlank());
        });
  }

  @Test
  void snippetsAreTheRealMethods() {
    String lifecycle = snippet("lifecycle");
    assertThat(lifecycle)
        .contains("accountLifecycle(Salesforce sf)", "ops.delete(\"Account\", id);");
    // Braces inside string literals (the SOSL text) must not cut the method short
    assertThat(snippet("search")).contains("FIND {", "RETURNING");
  }

  @Test
  void snippetsStartAtTheJavadocAndEndAtTheClosingBrace() {
    controller
        .examples()
        .forEach(
            v ->
                v.snippets()
                    .forEach(
                        s -> {
                          String where = v.id() + " / " + s.caption();
                          String code = s.code();
                          assertThat(code).as(where).endsWith("}").doesNotStartWith(" ");
                          // One whole member: braces balance once string literals are ignored
                          String noStrings = STRING_LITERAL.matcher(code).replaceAll("");
                          assertThat(noStrings.chars().filter(c -> c == '{').count())
                              .as(where)
                              .isEqualTo(noStrings.chars().filter(c -> c == '}').count());
                        }));
  }

  @Test
  void loginAndLogoutSnippetsShowTheLibraryCalls() {
    assertThat(snippet("login-native"))
        .contains(
            "Pkce.generateCodeVerifier()",
            "exchangeForAccess(",
            "record Tokens(",
            "refreshAccess(");
    assertThat(snippet("login-security"))
        .contains("withPkce()", "urls", "@RegisteredOAuth2AuthorizedClient");
    assertThat(snippet("logout")).contains("revokeToken(");
  }

  @Test
  void everyExampleMethodOnTheHomePageHasAButton() throws Exception {
    String html = Files.readString(Path.of("src/main/resources/static/index.html"));
    Set<String> buttons =
        java.util.regex.Pattern.compile("data-ex=\"([^\"]+)\"")
            .matcher(html)
            .results()
            .map(m -> m.group(1))
            .collect(Collectors.toSet());
    Set<String> ids =
        ExampleCatalog.all().stream().map(ExampleCatalog.Example::id).collect(Collectors.toSet());
    assertThat(buttons).isEqualTo(ids);
  }

  @Test
  void endpointIsPublicJson() throws Exception {
    mvc.perform(get("/api/examples"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value("login-native"))
        .andExpect(jsonPath("$[0].snippets[0].code").isNotEmpty());
  }

  private String snippet(String id) {
    return controller.examples().stream()
        .filter(v -> v.id().equals(id))
        .findFirst()
        .orElseThrow()
        .snippets()
        .stream()
        .map(ExamplesController.Snippet::code)
        .collect(Collectors.joining("\n"));
  }
}
