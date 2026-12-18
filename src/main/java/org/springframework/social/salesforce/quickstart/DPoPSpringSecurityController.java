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

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Client credentials flow with a DPoP-bound token, using Spring Security's authorized client
 * manager. The same calls as {@link DPoPClientCredentialsController}; the difference is how the
 * token is obtained and kept. See {@link DPoPSpringSecurityApi}.
 */
@RestController
@RequestMapping("/dpop-spring")
public class DPoPSpringSecurityController {

  private final DPoPSpringSecurityApi api;
  private final SalesforceExamples examples;

  public DPoPSpringSecurityController(DPoPSpringSecurityApi api, SalesforceExamples examples) {
    this.api = api;
    this.examples = examples;
  }

  /** What the app holds: token type, scope and instance URL. The token itself is never shown. */
  @GetMapping("/token")
  public Object token() {
    return api.tokenInfo();
  }

  @GetMapping("/limits")
  public Object limits() {
    return api.call(examples::limits);
  }

  @GetMapping("/versions")
  public Object versions() {
    return api.call(examples::apiVersions);
  }

  @GetMapping("/query")
  public Object query(@RequestParam(defaultValue = SalesforceExamples.DEFAULT_SOQL) String soql) {
    return api.call(sf -> examples.query(sf, soql));
  }
}
