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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.salesforce.connect.SalesforceProfileMapper;
import org.springframework.salesforce.connect.SalesforceServiceProvider;

/**
 * Wires the Spring Salesforce connection classes: the {@link SalesforceServiceProvider} (OAuth2
 * client and API factory) pointed at the configured login host, and a {@link
 * SalesforceProfileMapper}.
 */
@Configuration
public class SalesforceConfig {

  private static final Logger log = LoggerFactory.getLogger(SalesforceConfig.class);

  @Bean
  public SalesforceServiceProvider salesforceServiceProvider(
      @Value("${spring.salesforce.consumer.key}") String consumerKey,
      @Value("${spring.salesforce.consumer.secret}") String consumerSecret,
      @Value("${quickstart.salesforce.login-url}") String loginUrl) {
    if ("not-configured".equals(consumerKey)) {
      log.warn(
          "SF_CLIENT_ID / SF_CLIENT_SECRET are not set; logging in to Salesforce will fail. "
              + "See the README.");
    }
    String base = loginUrl.replaceAll("/+$", "");
    return new SalesforceServiceProvider(
        consumerKey,
        consumerSecret,
        base + SalesforceServiceProvider.AUTHORIZE_PATH,
        base + SalesforceServiceProvider.TOKEN_PATH);
  }

  @Bean
  public SalesforceProfileMapper salesforceProfileMapper() {
    return new SalesforceProfileMapper();
  }
}
