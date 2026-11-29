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

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the explanations and source code behind the "Show Java" buttons. Public: it only exposes
 * this project's own source, never data or tokens.
 */
@RestController
@RequestMapping("/api/examples")
public class ExamplesController {

  /** An example with its code resolved. */
  public record ExampleView(
      String id,
      String title,
      String summary,
      List<String> explanation,
      List<String> keyPoints,
      List<Snippet> snippets,
      String docsUrl) {}

  /** One piece of source code. */
  public record Snippet(String caption, String file, String code) {}

  private final SourceSnippets sources;
  private volatile List<ExampleView> cache;

  public ExamplesController(SourceSnippets sources) {
    this.sources = sources;
  }

  @GetMapping
  public List<ExampleView> examples() {
    List<ExampleView> views = cache;
    if (views == null) {
      views = ExampleCatalog.all().stream().map(this::resolve).toList();
      cache = views;
    }
    return views;
  }

  private ExampleView resolve(ExampleCatalog.Example e) {
    List<Snippet> snippets =
        e.code().stream()
            .map(
                ref ->
                    new Snippet(
                        ref.caption(), ref.file(), sources.member(ref.file(), ref.member())))
            .toList();
    return new ExampleView(
        e.id(), e.title(), e.summary(), e.explanation(), e.keyPoints(), snippets, e.docsUrl());
  }
}
