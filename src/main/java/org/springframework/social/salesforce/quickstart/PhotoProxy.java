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

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

/**
 * Fetches the user's Salesforce profile photo on the server, because the photo URLs usually need
 * the user's access token and a browser has no Salesforce session to send. The token never reaches
 * the browser, and only Salesforce hosts over https are ever contacted.
 */
@Component
public class PhotoProxy {

  /** A downloaded image. */
  public record Image(byte[] bytes, MediaType type) {}

  private static final int MAX_REDIRECTS = 3;
  private static final int MAX_BYTES = 2 * 1024 * 1024;

  // Redirects are followed by hand so every hop is checked before the token is sent to it
  private final HttpClient http =
      HttpClient.newBuilder()
          .followRedirects(HttpClient.Redirect.NEVER)
          .connectTimeout(Duration.ofSeconds(5))
          .build();

  /** Only https URLs on Salesforce's own domains may receive the access token. */
  static boolean allowed(URI uri) {
    if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
      return false;
    }
    String host = uri.getHost().toLowerCase(Locale.ROOT);
    return host.endsWith(".salesforce.com")
        || host.endsWith(".force.com")
        || host.endsWith(".salesforce-setup.com");
  }

  /** Returns the image, or {@code null} if it is not allowed, not found or not an image. */
  public Image fetch(String url, String accessToken) {
    return fetch(url, hop -> Map.of("Authorization", "Bearer " + accessToken));
  }

  /**
   * Like {@link #fetch(String, String)}, for a caller that builds the authorization headers itself,
   * for example a DPoP proof, which is tied to the URL and so is made again for every hop.
   *
   * @param url the image URL
   * @param headers returns the headers to send to a given URI
   * @return the image, or {@code null}
   */
  public Image fetch(String url, Function<URI, Map<String, String>> headers) {
    try {
      URI uri = URI.create(url);
      for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
        if (!allowed(uri)) {
          return null;
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10));
        headers.apply(uri).forEach(builder::header);
        HttpRequest request = builder.GET().build();
        HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        int status = response.statusCode();
        if (status >= 300 && status < 400) {
          String location = response.headers().firstValue("Location").orElse(null);
          if (location == null) {
            return null;
          }
          uri = uri.resolve(location);
          continue;
        }
        String type = response.headers().firstValue("Content-Type").orElse("");
        byte[] body = response.body();
        if (status != 200
            || !type.toLowerCase(Locale.ROOT).startsWith("image/")
            || body.length > MAX_BYTES) {
          return null;
        }
        return new Image(body, MediaType.parseMediaType(type));
      }
      return null;
    } catch (IOException | IllegalArgumentException e) {
      return null;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
  }
}
