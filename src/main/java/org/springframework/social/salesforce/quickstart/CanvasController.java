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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.salesforce.canvas.CanvasRequest;
import org.springframework.salesforce.connect.SalesforceCanvasServiceProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Canvas App endpoint. When a Canvas component loads in Salesforce, Salesforce POSTs a form
 * field named {@code signed_request} to the app's Canvas URL, from inside an iframe on a Salesforce
 * page. This controller proves the request came from Salesforce, then shows what it carries.
 *
 * <p>There is no login and no session: the signature <em>is</em> the authentication, and the answer
 * is the page itself. Salesforce sends no CSRF token and the page is framed by Salesforce, so
 * {@link SecurityConfig} gives {@code /canvas} its own rules.
 */
@RestController
@RequestMapping("/canvas")
public class CanvasController {

  private static final Logger log = LoggerFactory.getLogger(CanvasController.class);

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private final String consumerSecret;

  public CanvasController(@Value("${quickstart.canvas.consumer-secret:}") String consumerSecret) {
    this.consumerSecret = consumerSecret;
  }

  /**
   * Receives Salesforce's POST. {@code SalesforceCanvasServiceProvider} checks the HMAC-SHA256
   * signature with the Canvas app's consumer secret before anything in the request is read.
   */
  @PostMapping(
      consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
      produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> canvas(
      @RequestParam(name = "signed_request", required = false) String signedRequest) {
    if (consumerSecret.isBlank()) {
      return html(
          HttpStatus.SERVICE_UNAVAILABLE,
          CanvasPage.problem(
              "Canvas is not configured",
              "Set CANVAS_CONSUMER_SECRET to the Canvas app's consumer secret and restart the app."));
    }
    try {
      SalesforceCanvasServiceProvider provider =
          new SalesforceCanvasServiceProvider(signedRequest, consumerSecret);
      if (log.isDebugEnabled()) {
        log.debug(
            "Canvas signed request (tokens redacted):\n{}",
            redacted(provider.getCanvasRequestJson()));
      }
      CanvasRequest request = provider.getCanvasRequest();
      return html(HttpStatus.OK, CanvasPage.render(request, record(provider, request)));
    } catch (SecurityException e) {
      // Say why in the log, but never echo the input or the reason back to the caller
      log.warn("Rejected a Canvas request: {}", e.getMessage());
      return html(
          HttpStatus.FORBIDDEN,
          CanvasPage.problem(
              "This request could not be verified",
              "It was not signed with this app's Canvas consumer secret. Check that CANVAS_CONSUMER_SECRET matches the Canvas app in Salesforce."));
    }
  }

  /**
   * The record the component is on. Visualforce sends it with the request; Lightning sends only its
   * id in the {@code recordId} parameter, so then the record is read from Salesforce.
   */
  private static CanvasRecords.Found record(
      SalesforceCanvasServiceProvider provider, CanvasRequest request) {
    var environment = request.canvasContext() == null ? null : request.canvasContext().envContext();
    Map<String, Object> sent =
        CanvasRecords.sentWithRequest(environment == null ? null : environment.recordContext());
    if (sent != null) {
      return new CanvasRecords.Found("sent by Salesforce in the signed request", sent, null);
    }
    Object recordId = environment == null ? null : environment.parameters().get("recordId");
    Object type = environment == null ? null : environment.parameters().get("type");
    return recordId == null
        ? null
        : CanvasRecords.fetch(
            provider.getApi(), recordId.toString(), type == null ? null : type.toString());
  }

  /** Opened directly in a browser: explain how this page is meant to be reached. */
  @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
  public ResponseEntity<String> instructions() {
    return html(
        HttpStatus.OK,
        CanvasPage.problem(
            "This is the Canvas App URL",
            "Salesforce calls it with a POST when a Canvas component loads. Open a Salesforce page that contains the component instead."));
  }

  /**
   * The verified request as pretty JSON for the debug log, with the OAuth and refresh tokens
   * replaced: they are credentials and must not end up in log files.
   */
  static String redacted(String json) {
    try {
      JsonNode root = MAPPER.readTree(json);
      if (root.path("client") instanceof ObjectNode client) {
        for (String field : new String[] {"oauthToken", "refreshToken"}) {
          if (client.hasNonNull(field)) {
            client.put(field, "[redacted]");
          }
        }
      }
      return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root);
    } catch (IOException e) {
      return "[could not format the request: "
          + e.getMessage()
          + "]"; // never fall back to the raw text
    }
  }

  private static ResponseEntity<String> html(HttpStatus status, String body) {
    return ResponseEntity.status(status).contentType(MediaType.TEXT_HTML).body(body);
  }
}
