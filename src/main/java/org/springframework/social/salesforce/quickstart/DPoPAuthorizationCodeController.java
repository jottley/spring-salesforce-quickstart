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
import java.net.URI;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authorization code flow with DPoP and a refresh token, for an app that requires DPoP.
 *
 * <p>Try it: open {@code /dpop-code/login}. See {@link DPoPAuthorizationCodeApi}.
 */
@RestController
@RequestMapping("/dpop-code")
public class DPoPAuthorizationCodeController {

  private final DPoPAuthorizationCodeApi api;
  private final SalesforceExamples examples;

  public DPoPAuthorizationCodeController(
      DPoPAuthorizationCodeApi api, SalesforceExamples examples) {
    this.api = api;
    this.examples = examples;
  }

  @GetMapping("/login")
  public ResponseEntity<Void> login(HttpSession session) {
    return redirect(api.login(session));
  }

  @GetMapping("/oauth2/code")
  public ResponseEntity<Void> callback(
      @RequestParam(required = false) String code,
      @RequestParam(required = false) String state,
      @RequestParam(required = false) String error,
      HttpSession session) {
    api.complete(session, code, state, error);
    SalesforceExamples.Who who = api.call(session, examples::whoAmI); // shown in the page header
    if (who != null) {
      api.rememberUser(session, who);
    }
    return redirect("/?flow=dpop-code");
  }

  /** The session's token type, scope, instance URL and the key's thumbprint; never the token. */
  @GetMapping("/token")
  public Object token(HttpSession session) {
    return api.tokenInfo(session);
  }

  @GetMapping("/me")
  public Object me(HttpSession session) {
    return api.call(session, examples::userDetails);
  }

  @GetMapping("/limits")
  public Object limits(HttpSession session) {
    return api.call(session, examples::limits);
  }

  @GetMapping("/versions")
  public Object versions(HttpSession session) {
    return api.call(session, examples::apiVersions);
  }

  @GetMapping("/query")
  public Object query(
      @RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql,
      HttpSession session) {
    return api.call(session, sf -> examples.query(sf, soql));
  }

  /** Revokes the session at Salesforce with a signed proof, then ends it. */
  @PostMapping("/logout")
  public Map<String, String> logout(HttpSession session) {
    api.logout(session);
    return Map.of("status", "logged out");
  }

  private static ResponseEntity<Void> redirect(String url) {
    return ResponseEntity.status(HttpStatus.FOUND)
        .header(HttpHeaders.LOCATION, URI.create(url).toString())
        .build();
  }
}
