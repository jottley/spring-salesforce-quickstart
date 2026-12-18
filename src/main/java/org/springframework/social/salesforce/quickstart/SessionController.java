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
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tells the home page who is logged in (for the header) and how the app is configured (for the
 * configuration box). It never returns tokens or the client secret.
 */
@RestController
@RequestMapping("/api/session")
public class SessionController {

  static final String README = "https://github.com/jottley/spring-salesforce-quickstart#readme";

  private final Map<String, Object> config = new LinkedHashMap<>();
  private final PhotoProxy photos;
  private final OAuth2AuthorizedClientRepository authorizedClients;
  private final DPoPAuthorizationCodeApi dpopApi;
  private final DPoPSpringLogin dpopSpring;

  public SessionController(
      PhotoProxy photos,
      DPoPAuthorizationCodeApi dpopApi,
      DPoPSpringLogin dpopSpring,
      OAuth2AuthorizedClientRepository authorizedClients,
      @Value("${spring.application.name}") String appName,
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${spring.salesforce.consumer.key}") String clientId,
      @Value("${spring.salesforce.redirect-uri}") String redirectUri,
      @Value("${spring.security.oauth2.client.registration.salesforce.scope}") String scope,
      @Value("${quickstart.enable-writes}") boolean writes,
      @Value("${quickstart.apex-path:}") String apexPath,
      @Value("${quickstart.canvas.consumer-secret:}") String canvasSecret,
      @Value("${quickstart.client-credentials.enabled}") boolean ccEnabled,
      @Value("${quickstart.client-credentials.client-id}") String ccClientId,
      @Value("${quickstart.dpop.client-id}") String dpopClientId) {
    this.photos = photos;
    this.dpopApi = dpopApi;
    this.dpopSpring = dpopSpring;
    this.authorizedClients = authorizedClients;
    config.put("appName", appName);
    config.put("loginUrl", loginUrl);
    config.put("clientConfigured", !clientId.isBlank() && !"not-configured".equals(clientId));
    config.put(
        "redirectUris",
        new String[] {redirectUri, "http://localhost:8080/login/oauth2/code/salesforce"});
    config.put("scope", scope.replace(",", " "));
    config.put("writesEnabled", writes);
    config.put("apexPath", apexPath);
    config.put("canvasConfigured", !canvasSecret.isBlank());
    config.put("clientCredentialsEnabled", ccEnabled);
    config.put("clientCredentialsConfigured", !ccClientId.isBlank());
    config.put("dpopConfigured", !dpopClientId.isBlank());
    config.put("readme", README);
  }

  @GetMapping
  public Map<String, Object> session(
      HttpServletRequest request, @AuthenticationPrincipal OAuth2User user) {
    Map<String, Object> out = new LinkedHashMap<>();
    HttpSession session = request.getSession(false);
    if (user != null) {
      Object name = user.getAttribute("name");
      out.put("flow", "spring-security");
      out.put("name", name != null ? name.toString() : user.getName());
      out.put("hasPhoto", photoUrl(user) != null);
    } else if (session != null && session.getAttribute("salesforce.tokens") != null) {
      Object name = session.getAttribute(SpringSalesforceController.NAME);
      out.put("flow", "spring-salesforce");
      out.put("name", name != null ? name.toString() : "Salesforce user");
      out.put("hasPhoto", session.getAttribute(SpringSalesforceController.PHOTO) != null);
    } else if (dpopSpring.loggedIn(request)) {
      String name = dpopSpring.name(request);
      out.put("flow", "dpop-spring-code");
      out.put("name", name != null ? name : "Salesforce user");
      out.put("hasPhoto", dpopSpring.hasPhoto(request));
    } else if (dpopApi.loggedIn(session)) {
      Object name = session.getAttribute(DPoPAuthorizationCodeApi.NAME);
      out.put("flow", "dpop-code");
      out.put("name", name != null ? name.toString() : "Salesforce user");
      out.put("hasPhoto", session.getAttribute(DPoPAuthorizationCodeApi.PHOTO) != null);
    }
    out.put("loggedIn", out.containsKey("flow"));
    out.put("config", config);
    return out;
  }

  /** The logged-in user's profile photo, fetched with their token. 404 if there is none. */
  @GetMapping("/photo")
  public ResponseEntity<byte[]> photo(
      HttpServletRequest request,
      Authentication authentication,
      @AuthenticationPrincipal OAuth2User user) {
    String url;
    String token;
    HttpSession session = request.getSession(false);
    if (user != null) {
      url = photoUrl(user);
      OAuth2AuthorizedClient client =
          authorizedClients.loadAuthorizedClient("salesforce", authentication, request);
      token = client == null ? null : client.getAccessToken().getTokenValue();
    } else if (session != null
        && session.getAttribute("salesforce.tokens")
            instanceof SpringSalesforceController.Tokens t) {
      url = (String) session.getAttribute(SpringSalesforceController.PHOTO);
      token = t.accessToken();
    } else if (dpopSpring.loggedIn(request)) {
      return image(dpopSpring.photo(request, photos));
    } else if (dpopApi.loggedIn(session)) {
      PhotoProxy.Image signed = dpopApi.photo(session, photos);
      return signed == null
          ? ResponseEntity.notFound().build()
          : ResponseEntity.ok()
              .contentType(signed.type())
              .cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePrivate())
              .body(signed.bytes());
    } else {
      return ResponseEntity.notFound().build();
    }
    PhotoProxy.Image image = url == null || token == null ? null : photos.fetch(url, token);
    if (image == null) {
      return ResponseEntity.notFound().build();
    }
    return ResponseEntity.ok()
        .contentType(image.type())
        .cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePrivate())
        .body(image.bytes());
  }

  private static ResponseEntity<byte[]> image(PhotoProxy.Image image) {
    return image == null
        ? ResponseEntity.notFound().build()
        : ResponseEntity.ok()
            .contentType(image.type())
            .cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePrivate())
            .body(image.bytes());
  }

  /** The small photo URL from the userinfo {@code photos} attribute. */
  private static String photoUrl(OAuth2User user) {
    if (user.getAttribute("photos") instanceof Map<?, ?> photos) {
      Object url =
          photos.get("thumbnail") != null ? photos.get("thumbnail") : photos.get("picture");
      if (url != null && PhotoProxy.allowed(URI.create(url.toString()))) {
        return url.toString();
      }
    }
    return null;
  }
}
