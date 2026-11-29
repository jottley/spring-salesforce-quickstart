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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Pulls a method (with its Javadoc and annotations) out of this project's own source, so the code
 * shown on the home page is the code that actually runs and cannot drift from it.
 *
 * <p>The sources are copied onto the classpath under {@code snippets/} by the {@code pom.xml}
 * resources configuration. When running from an IDE that skips that step, the files are read from
 * {@code src/main/java} instead.
 */
@Component
public class SourceSnippets {

  private static final String PACKAGE_DIR = "org/springframework/social/salesforce/quickstart/";

  /** Members of a top-level class are indented by this much (Google Java Format: two spaces). */
  private static final String INDENT = "  ";

  private final Map<String, List<String>> sources = new ConcurrentHashMap<>();

  /**
   * Returns the source of one member of a class in this package.
   *
   * @param file the file name, such as {@code SalesforceExamples.java}
   * @param member a method name, or a nested record name
   * @throws IllegalStateException if the file or member cannot be found
   */
  public String member(String file, String member) {
    List<String> lines = sources.computeIfAbsent(file, this::load);
    return extract(lines, member, file);
  }

  private List<String> load(String file) {
    try (InputStream in =
        new ClassPathResource("snippets/" + PACKAGE_DIR + file).getInputStream()) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
    } catch (IOException notOnClasspath) {
      try {
        return Files.readAllLines(Path.of("src/main/java", PACKAGE_DIR, file));
      } catch (IOException e) {
        throw new IllegalStateException("Cannot find source for " + file, e);
      }
    }
  }

  static String extract(List<String> lines, String member, String file) {
    Pattern method =
        Pattern.compile(
            "^"
                + INDENT
                + "(?:(?:public|private|protected|static|final|synchronized)\\s+)*(?:<[^>]+>\\s+)?[\\w.<>\\[\\],? ]+\\s+"
                + Pattern.quote(member)
                + "\\(.*");
    Pattern record =
        Pattern.compile("^" + INDENT + "(?:\\w+ )*record " + Pattern.quote(member) + "\\(.*");

    int start = -1;
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      String trimmed = line.trim();
      boolean memberLevel = line.startsWith(INDENT) && !line.startsWith(INDENT + " ");
      if (memberLevel
          && !trimmed.startsWith("return")
          && (method.matcher(line).matches() || record.matcher(line).matches())) {
        start = i;
        break;
      }
    }
    if (start < 0) {
      throw new IllegalStateException("No member '" + member + "' in " + file);
    }

    // Include annotations and the Javadoc directly above
    int first = start;
    while (first > 0 && lines.get(first - 1).trim().startsWith("@")) {
      first--;
    }
    if (first > 0 && lines.get(first - 1).trim().endsWith("*/")) {
      int j = first - 1;
      while (j > 0 && !lines.get(j).trim().startsWith("/**")) {
        j--;
      }
      first = j;
    }

    int last = endOfMember(lines, start);
    StringBuilder out = new StringBuilder();
    for (int i = first; i <= last; i++) {
      String line = lines.get(i);
      out.append(line.startsWith(INDENT) ? line.substring(INDENT.length()) : line).append('\n');
    }
    return out.toString().stripTrailing();
  }

  /**
   * Finds the line where the member's braces close, ignoring braces inside strings and comments.
   */
  private static int endOfMember(List<String> lines, int start) {
    int depth = 0;
    boolean opened = false;
    boolean inBlockComment = false;
    for (int i = start; i < lines.size(); i++) {
      String line = lines.get(i);
      for (int c = 0; c < line.length(); c++) {
        char ch = line.charAt(c);
        if (inBlockComment) {
          if (ch == '*' && c + 1 < line.length() && line.charAt(c + 1) == '/') {
            inBlockComment = false;
            c++;
          }
          continue;
        }
        if (ch == '/' && c + 1 < line.length()) {
          char next = line.charAt(c + 1);
          if (next == '/') {
            break; // rest of the line is a comment
          }
          if (next == '*') {
            inBlockComment = true;
            c++;
            continue;
          }
        }
        if (ch == '"' || ch == '\'') {
          c = skipLiteral(line, c, ch);
          continue;
        }
        if (ch == '{') {
          depth++;
          opened = true;
        } else if (ch == '}') {
          depth--;
          if (opened && depth == 0) {
            return i;
          }
        } else if (ch == ';' && !opened && depth == 0) {
          return i; // declaration without a body
        }
      }
    }
    throw new IllegalStateException("Unbalanced braces starting at line " + (start + 1));
  }

  private static int skipLiteral(String line, int from, char quote) {
    int c = from + 1;
    while (c < line.length() && line.charAt(c) != quote) {
      if (line.charAt(c) == '\\') {
        c++;
      }
      c++;
    }
    return c;
  }
}
