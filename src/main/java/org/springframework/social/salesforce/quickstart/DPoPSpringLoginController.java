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
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The DPoP login done the Spring Security way: {@code @RegisteredOAuth2AuthorizedClient} hands over
 * the stored client, refreshed through the library's DPoP refresh client when it has expired, and
 * {@link DPoPSpringLogin#api} turns it into a {@code Salesforce} that signs every request.
 *
 * <p>Try it: open {@code /oauth2/authorization/salesforce-dpop-code}, or any endpoint below; Spring
 * Security sends you to Salesforce and back.
 */
@RestController
@RequestMapping("/dpop-spring-code")
public class DPoPSpringLoginController {

  private static final String ID = DPoPSpringLoginConfig.REGISTRATION_ID;

  private final DPoPSpringLogin login;
  private final SalesforceExamples examples;

  public DPoPSpringLoginController(DPoPSpringLogin login, SalesforceExamples examples) {
    this.login = login;
    this.examples = examples;
  }

  /**
   * Where Salesforce sends the user back. Spring Security has already tried the code exchange; when
   * it failed (or the user refused) it sends the browser here with {@code error} parameters, so a
   * failed login must not be reported as a success.
   */
  @GetMapping("/callback")
  public void callback(HttpServletRequest request, HttpServletResponse response)
      throws IOException {
    String error = request.getParameter("error");
    if (error != null) {
      String detail = request.getParameter("error_description");
      response.sendRedirect(
          "/?login_error="
              + URLEncoder.encode(
                  detail == null ? error : error + ": " + detail, StandardCharsets.UTF_8));
      return;
    }
    response.sendRedirect("/?flow=dpop-spring-code");
  }

  @GetMapping("/token")
  public Object token(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return login.tokenInfo(client);
  }

  @GetMapping("/me")
  public Object me(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.userDetails(login.api(client));
  }

  @GetMapping("/profile")
  public Object profile(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.chatterProfile(login.api(client));
  }

  @GetMapping("/versions")
  public Object versions(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.apiVersions(login.api(client));
  }

  @GetMapping("/sobjects")
  public Object sObjects(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.sObjects(login.api(client));
  }

  @GetMapping("/sobjects/{name}")
  public Object describe(
      @PathVariable String name,
      @RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.describe(login.api(client), name);
  }

  @GetMapping("/query")
  public Object query(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      @RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.query(login.api(client), soql);
  }

  @GetMapping("/query/all-pages")
  public Object queryAllPages(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      @RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.queryAllPages(login.api(client), soql);
  }

  @GetMapping("/search")
  public Object search(
      @RequestParam("q") String term,
      @RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.search(login.api(client), term);
  }

  @GetMapping("/recent")
  public Object recent(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.recent(login.api(client));
  }

  @GetMapping("/limits")
  public Object limits(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.limits(login.api(client));
  }

  @GetMapping("/communities")
  public Object communities(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.communities(login.api(client));
  }

  @GetMapping("/apex")
  public Object apex(@RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.apex(login.api(client));
  }

  /**
   * Creates, updates and deletes a test Account; refused unless {@code quickstart.enable-writes}.
   */
  @PostMapping("/demo/account-lifecycle")
  public Object accountLifecycle(
      @RegisteredOAuth2AuthorizedClient(ID) OAuth2AuthorizedClient client) {
    return examples.accountLifecycle(login.api(client));
  }

  /** Revokes with a signed proof, then ends the session. */
  @PostMapping("/logout")
  public void logout(HttpServletRequest request, HttpServletResponse response) {
    login.logout(request, response);
    var session = request.getSession(false);
    if (session != null) {
      session.invalidate();
    }
  }
}
