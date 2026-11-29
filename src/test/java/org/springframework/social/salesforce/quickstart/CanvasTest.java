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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Posts signed requests the way Salesforce does: a form field, no CSRF token, no cookies. */
@SpringBootTest(
    properties = {
      "SF_CLIENT_ID=test-key",
      "SF_CLIENT_SECRET=test-secret",
      "quickstart.salesforce.login-url=https://login.salesforce.com",
      "quickstart.enable-writes=false",
      "quickstart.canvas.consumer-secret=canvas-secret"
    })
@AutoConfigureMockMvc
class CanvasTest {

  private static final String ENVELOPE =
      """
            {"algorithm":"HMACSHA256","issuedAt":1700000000,"userId":"005xx0000012345",
             "context":{
               "user":{"fullName":"<script>alert(1)</script> Ada","userName":"ada@example.com","email":"ada@example.com",
                       "networkId":"0DB000000000001","isDefaultNetwork":true,"siteUrl":"https://acme.my.site.com","accessibilityModeEnabled":false},
               "organization":{"name":"Acme","organizationId":"00Dxx0000001234","namespacePrefix":"acme_ns","currencyIsoCode":"USD"},
               "application":{"name":"Quickstart","samlInitiationMethod":"None","isInstalledPersonalApp":false},
               "links":{"loginUrl":"https://login.example.com","restUrl":"/services/data/v68.0/"},
               "environment":{"displayLocation":"Visualforce","sublocation":"S1Phone","referer":"https://ref.example.com","parameters":{"color":"blue"}}},
             "client":{"oauthToken":"SECRET-ACCESS-TOKEN","refreshToken":"SECRET-REFRESH-TOKEN","instanceUrl":"https://acme.my.salesforce.com"}}
            """;

  private static final String VISUALFORCE =
      ENVELOPE.replace(
          "\"displayLocation\":\"Visualforce\"",
          "\"displayLocation\":\"Visualforce\",\"record\":{\"Id\":\"001xx0000012345AAA\",\"Name\":\"Acme Corp\","
              + "\"Phone\":null,\"BillingAddress\":{\"city\":null,\"state\":\"VA\"},\"ShippingAddress\":null,\"Tags\":[\"a\",\"b\"],\"Empty\":{},\"attributes\":{\"type\":\"Account\"}}");

  // Lightning sends no record, only its id; the instance URL points nowhere so the lookup fails
  // fast
  private static final String AURA =
      ENVELOPE
          .replace("\"displayLocation\":\"Visualforce\"", "\"displayLocation\":\"Aura\"")
          .replace(
              "\"parameters\":{\"color\":\"blue\"}",
              "\"parameters\":{\"recordId\":\"001xx0000012345AAA\",\"type\":\"Account\"},\"record\":{}")
          .replace("https://acme.my.salesforce.com", "https://localhost:1");

  @Autowired private MockMvc mvc;

  @Test
  void visualforceShowsTheRecordExactlyAsSent() throws Exception {
    String html = pageFor(VISUALFORCE);
    assertThat(html)
        .contains(
            "sent by Salesforce in the signed request",
            "Acme Corp",
            "001xx0000012345AAA",
            "Phone",
            "(null)");
  }

  @Test
  void nestedObjectsAndListsBecomeOneRowPerValue() throws Exception {
    String html = pageFor(VISUALFORCE);
    assertThat(html)
        .contains(
            "attributes.type",
            "attributes.url",
            "BillingAddress.state",
            "BillingAddress.city",
            "ShippingAddress",
            "Tags[0]",
            "Tags[1]",
            "Empty",
            "(empty)");
    // No raw map or list text such as {city=null, state=VA}
    assertThat(html).doesNotContain("{city=", "{type=", "[a, b]");
  }

  @Test
  void thePageShowsTheNewerPropertiesTheLibraryNowReads() throws Exception {
    String html = pageFor(VISUALFORCE);
    assertThat(html)
        .contains(
            "Namespace prefix",
            "acme_ns",
            "Network ID",
            "0DB000000000001",
            "Default network",
            "https://acme.my.site.com",
            "SAML initiation",
            "Installed personal app",
            "Login URL",
            "https://login.example.com",
            "Sub-location",
            "S1Phone",
            "Referer",
            "https://ref.example.com");
    assertThat(html).contains("attributes", "Account");
  }

  @Test
  void anEmptyRecordMeansNothingWasSent() {
    assertThat(CanvasRecords.sentWithRequest(null)).isNull();
    assertThat(
            CanvasRecords.sentWithRequest(
                new org.springframework.salesforce.canvas.CanvasRecordContext(null, null, null)))
        .isNull();
  }

  @Test
  void lightningHasNoRecordSoItIsLookedUpFromTheRecordIdParameter() throws Exception {
    String html = pageFor(AURA);
    assertThat(html)
        .contains("fetched from Salesforce with getApi()", "Could not read the record")
        .doesNotContain("SECRET-ACCESS-TOKEN");
  }

  @Test
  void theRecordIsFoundByItsKeyPrefixAndReadWithEveryField() {
    var sf = org.mockito.Mockito.mock(org.springframework.salesforce.api.Salesforce.class);
    var ops = org.mockito.Mockito.mock(org.springframework.salesforce.api.SObjectOperations.class);
    org.mockito.Mockito.when(sf.sObjectsOperations()).thenReturn(ops);
    org.mockito.Mockito.when(ops.getSObjects())
        .thenReturn(
            java.util.List.of(
                java.util.Map.of("name", "Contact", "keyPrefix", "003"),
                java.util.Map.of("name", "Account", "keyPrefix", "001")));
    org.mockito.Mockito.when(ops.getRow("Account", "001xx0000012345AAA"))
        .thenReturn(java.util.Map.of("Name", "Acme Corp"));

    var found = CanvasRecords.fetch(sf, "001xx0000012345AAA", null);
    assertThat(found.note()).isNull();
    assertThat(found.fields())
        .containsEntry("sObject type", "Account")
        .containsEntry("Name", "Acme Corp");
    // No field list is passed, so Salesforce returns all of them
    org.mockito.Mockito.verify(ops).getRow("Account", "001xx0000012345AAA");
  }

  @Test
  void theTypeParameterIsUsedWhenLightningSendsIt() {
    var sf = org.mockito.Mockito.mock(org.springframework.salesforce.api.Salesforce.class);
    var ops = org.mockito.Mockito.mock(org.springframework.salesforce.api.SObjectOperations.class);
    org.mockito.Mockito.when(sf.sObjectsOperations()).thenReturn(ops);
    org.mockito.Mockito.when(ops.getRow("Account", "001xx0000012345AAA"))
        .thenReturn(java.util.Map.of("Name", "Acme Corp"));

    var found = CanvasRecords.fetch(sf, "001xx0000012345AAA", "Account");
    assertThat(found.fields()).containsEntry("Name", "Acme Corp");
    org.mockito.Mockito.verify(ops, org.mockito.Mockito.never())
        .getSObjects(); // no describe call needed
    // A type that is not a plain sObject name is ignored rather than put in a URL
    CanvasRecords.fetch(sf, "001xx0000012345AAA", "../x");
    org.mockito.Mockito.verify(ops).getSObjects();
  }

  @Test
  void anIdThatIsNotASalesforceIdIsNeverUsed() {
    var sf = org.mockito.Mockito.mock(org.springframework.salesforce.api.Salesforce.class);
    assertThat(CanvasRecords.fetch(sf, "../../x", null).note()).contains("not a Salesforce id");
    org.mockito.Mockito.verifyNoInteractions(sf);
  }

  private String pageFor(String envelope) throws Exception {
    return mvc.perform(
            post("/canvas")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("signed_request", sign(envelope, "canvas-secret")))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  void aValidSignedRequestIsShownWithoutLoginOrCsrf() throws Exception {
    String html =
        mvc.perform(
                post("/canvas")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .param("signed_request", sign(ENVELOPE, "canvas-secret")))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html)
        .contains(
            "Acme",
            "00Dxx0000001234",
            "Issued at (internal use only)",
            "1700000000",
            "Visualforce",
            "Parameter: color",
            "blue",
            "https://acme.my.salesforce.com");
    // Text from the request is escaped, and the tokens never reach the page
    assertThat(html).contains("&lt;script&gt;").doesNotContain("<script>alert");
    assertThat(html)
        .doesNotContain("SECRET-ACCESS-TOKEN", "SECRET-REFRESH-TOKEN")
        .contains("received (hidden)");
  }

  @Test
  void salesforceMayFrameTheCanvasPageButNothingElse() throws Exception {
    mvc.perform(
            post("/canvas")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("signed_request", sign(ENVELOPE, "canvas-secret")))
        .andExpect(header().doesNotExist("X-Frame-Options"))
        .andExpect(
            header()
                .string(
                    "Content-Security-Policy",
                    org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("frame-ancestors"),
                        org.hamcrest.Matchers.containsString("https://*.salesforce.com"))));
    mvc.perform(get("/index.html")).andExpect(header().string("X-Frame-Options", "DENY"));
  }

  @Test
  void aRequestSignedWithAnotherSecretIsRejected() throws Exception {
    String forged = sign(ENVELOPE, "not-the-secret");
    String html =
        mvc.perform(
                post("/canvas")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .param("signed_request", forged))
            .andExpect(status().isForbidden())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).contains("could not be verified").doesNotContain(forged, "Acme");
  }

  @Test
  void aTamperedEnvelopeAndAMissingFieldAreRejected() throws Exception {
    String valid = sign(ENVELOPE, "canvas-secret");
    String tampered =
        valid.substring(0, valid.indexOf('.') + 1) + b64(ENVELOPE.replace("Acme", "Evil"));
    mvc.perform(
            post("/canvas")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("signed_request", tampered))
        .andExpect(status().isForbidden());
    mvc.perform(post("/canvas").contentType(MediaType.APPLICATION_FORM_URLENCODED))
        .andExpect(status().isForbidden());
  }

  @Test
  void openingTheUrlInABrowserExplainsItself() throws Exception {
    String html =
        mvc.perform(get("/canvas"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(html).contains("Canvas App URL");
  }

  @Test
  void theDebugLogCopyOfTheRequestHasNoTokens() {
    String json = CanvasController.redacted(ENVELOPE);
    assertThat(json).contains("Acme", "https://acme.my.salesforce.com", "[redacted]", "1700000000");
    assertThat(json).doesNotContain("SECRET-ACCESS-TOKEN", "SECRET-REFRESH-TOKEN");
    assertThat(CanvasController.redacted("not json")).doesNotContain("not json");
  }

  private static String sign(String envelope, String secret) throws Exception {
    String encoded = b64(envelope);
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    byte[] sig = mac.doFinal(encoded.getBytes(StandardCharsets.US_ASCII));
    return Base64.getEncoder().encodeToString(sig) + "." + encoded;
  }

  private static String b64(String text) {
    return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }
}
