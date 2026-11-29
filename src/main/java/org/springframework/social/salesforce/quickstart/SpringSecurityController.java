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

import java.net.URI;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.SalesforceServiceProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Flow 2: Spring Security does the login; Spring Salesforce makes the API calls.
 *
 * <p>Spring Security's {@code oauth2Login} runs the OAuth2 flow, stores and refreshes the tokens,
 * and hands the current user's {@link OAuth2AuthorizedClient} to each handler method. All that is
 * left for the library is to wrap the access token in a {@link Salesforce} client.
 *
 * <p>Try it: open {@code /spring-security/me}; you are redirected to Salesforce to log in.
 */
@RestController
@RequestMapping("/spring-security")
public class SpringSecurityController {

  private static final String REGISTRATION_ID = "salesforce";

  private final SalesforceServiceProvider provider;
  private final SalesforceExamples examples;

  public SpringSecurityController(SalesforceServiceProvider provider, SalesforceExamples examples) {
    this.provider = provider;
    this.examples = examples;
  }

  @GetMapping("/me")
  public Object me(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.userDetails(api(client, user));
  }

  @GetMapping("/profile")
  public Object profile(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.chatterProfile(api(client, user));
  }

  @GetMapping("/versions")
  public Object versions(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.apiVersions(api(client, user));
  }

  @GetMapping("/sobjects")
  public Object sObjects(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.sObjects(api(client, user));
  }

  @GetMapping("/sobjects/{name}")
  public Object describe(
      @PathVariable String name,
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.describe(api(client, user), name);
  }

  @GetMapping("/query")
  public Object query(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.query(api(client, user), soql);
  }

  @GetMapping("/query/all-pages")
  public Object queryAllPages(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.queryAllPages(api(client, user), soql);
  }

  @GetMapping("/search")
  public Object search(
      @RequestParam("q") String term,
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.search(api(client, user), term);
  }

  @GetMapping("/recent")
  public Object recent(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.recent(api(client, user));
  }

  @GetMapping("/limits")
  public Object limits(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.limits(api(client, user));
  }

  @GetMapping("/communities")
  public Object communities(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.communities(api(client, user));
  }

  @GetMapping("/apex")
  public Object apex(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.apex(api(client, user));
  }

  @PostMapping("/demo/account-lifecycle")
  public Object accountLifecycle(
      @RegisteredOAuth2AuthorizedClient(REGISTRATION_ID) OAuth2AuthorizedClient client,
      @AuthenticationPrincipal OAuth2User user) {
    return examples.accountLifecycle(api(client, user));
  }

  /**
   * The token response's {@code instance_url} is not kept by Spring Security, so it is taken from
   * the {@code urls.rest} entry of the userinfo response, which Spring Security stores on the
   * {@link OAuth2User}. Without it the library would send requests to its default host.
   */
  private Salesforce api(OAuth2AuthorizedClient client, OAuth2User user) {
    return provider.getApi(client.getAccessToken().getTokenValue(), instanceUrl(user));
  }

  static String instanceUrl(OAuth2User user) {
    Object urls = user.getAttributes().get("urls");
    if (urls instanceof Map<?, ?> map && map.get("rest") instanceof String rest) {
      // The userinfo value is a template: https://<instance>/services/data/v{version}/
      URI uri = URI.create(rest.replace("{version}", "0"));
      if ("https".equals(uri.getScheme()) && uri.getHost() != null) {
        return "https://" + uri.getRawAuthority();
      }
    }
    throw new ResponseStatusException(
        HttpStatus.BAD_GATEWAY, "Salesforce userinfo did not include an instance URL");
  }
}
