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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.salesforce.api.Photo;
import org.springframework.salesforce.api.QueryResult;
import org.springframework.salesforce.api.ResultItem;
import org.springframework.salesforce.api.SObjectDetail;
import org.springframework.salesforce.api.SObjectOperations;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.api.SalesforceUserDetails;
import org.springframework.salesforce.connect.SalesforceProfileMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * One small example per Spring Salesforce feature. Every method takes the {@link Salesforce} API
 * for the current user, so the same code serves both login flows.
 */
@Service
public class SalesforceExamples {

  static final String DEFAULT_SOQL = "SELECT Id, Name FROM Account ORDER BY Name LIMIT 10";

  private static final int MAX_PAGES = 5;
  private static final Pattern SOBJECT_NAME = Pattern.compile("[A-Za-z0-9_]{1,80}");
  // Characters with a special meaning in a SOSL search term
  private static final String SOSL_RESERVED = "?&|!{}[]()^~*:\\\"'+-";

  private final SalesforceProfileMapper profileMapper;
  private final boolean writesEnabled;
  private final String apexPath;
  private final String loginUrl;

  public SalesforceExamples(
      SalesforceProfileMapper profileMapper,
      @Value("${quickstart.salesforce.login-url}") String loginUrl,
      @Value("${quickstart.enable-writes:false}") boolean writesEnabled,
      @Value("${quickstart.apex-path:}") String apexPath) {
    this.profileMapper = profileMapper;
    this.writesEnabled = writesEnabled;
    this.apexPath = apexPath;
    this.loginUrl = loginUrl.replaceAll("/+$", "");
  }

  /** OpenID Connect user info (the {@code userinfo} endpoint). */
  public Object userDetails(Salesforce sf) {
    // The userinfo endpoint lives on the login host, so tell the library which one
    return sf.userOperations(loginUrl).getSalesforceUserDetails();
  }

  /** Who is signed in, for the page header. */
  public record Who(String name, String photoUrl) {}

  /** The signed-in user's name and photo URL, or {@code null} if they cannot be read. */
  public Who whoAmI(Salesforce sf) {
    try {
      SalesforceUserDetails details = sf.userOperations(loginUrl).getSalesforceUserDetails();
      Photo photo = details.getPhoto();
      String url =
          photo == null
              ? null
              : photo.getSmallPhotoUrl() != null
                  ? photo.getSmallPhotoUrl()
                  : photo.getLargePhotoUrl();
      return new Who(details.getName(), url);
    } catch (RuntimeException e) {
      return null; // the header is cosmetic; never fail a login because of it
    }
  }

  /** Chatter profile of the current user. */
  public Object chatterProfile(Salesforce sf) {
    return profileMapper.getUserProfile(sf);
  }

  /** API versions the org supports, and the version this client sends requests to. */
  public Map<String, Object> apiVersions(Salesforce sf) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("currentVersion", sf.apiOperations().getVersion());
    out.put("supportedVersions", sf.apiOperations().getVersions());
    return out;
  }

  /** All sObjects the user can see. */
  public List<Map<String, Object>> sObjects(Salesforce sf) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Map<?, ?> o : sf.sObjectsOperations().getSObjects()) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("name", o.get("name"));
      row.put("label", o.get("label"));
      row.put("queryable", o.get("queryable"));
      out.add(row);
    }
    return out;
  }

  /** Full metadata of one sObject, reduced to its fields. */
  public Map<String, Object> describe(Salesforce sf, String name) {
    if (!SOBJECT_NAME.matcher(name).matches()) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sObject name");
    }
    SObjectDetail detail = sf.sObjectsOperations().describeSObject(name);
    List<Map<String, Object>> fields =
        detail.getFields().stream()
            .map(
                f -> {
                  Map<String, Object> m = new LinkedHashMap<String, Object>();
                  m.put("name", f.getName());
                  m.put("label", f.getLabel());
                  m.put("type", f.getType());
                  return m;
                })
            .toList();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("name", name);
    out.put("fieldCount", fields.size());
    out.put("fields", fields);
    return out;
  }

  /** Runs a SOQL query and returns the first page only. */
  public Map<String, Object> query(Salesforce sf, String soql) {
    return toMap(sf.queryOperations().query(soql));
  }

  /** Follows {@code nextRecordsUrl} until the result is {@code done} (capped for the demo). */
  public Map<String, Object> queryAllPages(Salesforce sf, String soql) {
    QueryResult page = sf.queryOperations().query(soql);
    List<Map<String, Object>> records = new ArrayList<>(records(page));
    int pages = 1;
    while (!page.isDone() && pages < MAX_PAGES) {
      page = sf.queryOperations().nextPage(page.getNextRecordsUrl());
      records.addAll(records(page));
      pages++;
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("totalSize", page.getTotalSize());
    out.put("pagesFetched", pages);
    out.put("complete", page.isDone());
    out.put("records", records);
    return out;
  }

  /** SOSL search across accounts, contacts and opportunities. */
  public List<Map<String, Object>> search(Salesforce sf, String term) {
    String sosl =
        "FIND {"
            + escapeSosl(term)
            + "} IN ALL FIELDS RETURNING "
            + "Account(Id, Name LIMIT 5), Contact(Id, Name LIMIT 5), Opportunity(Id, Name LIMIT 5)";
    return sf.searchOperations().search(sosl).stream().map(SalesforceExamples::item).toList();
  }

  /** Recently viewed records. */
  public List<Map<String, Object>> recent(Salesforce sf) {
    return sf.recentOperations().recent().stream().map(SalesforceExamples::item).toList();
  }

  /**
   * Org limits and the daily API usage the library tracks from the {@code Sforce-Limit-Info}
   * header.
   */
  public Map<String, Object> limits(Salesforce sf) {
    var daily = sf.limitsOperations().getLimits().getDailyApiRequests();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("dailyApiRequestsMax", daily.getMax());
    out.put("dailyApiRequestsRemaining", daily.getRemaining());
    // Populated from response headers, so it reflects the calls made so far on this client
    out.put("trackedDailyApiLimit", sf.limitsOperations().getDailyApiLimit());
    out.put("trackedDailyApiUsed", sf.limitsOperations().getDailyApiUsed());
    return out;
  }

  /** Digital Experience sites. Fails with 404 in orgs that have not enabled them. */
  public Object communities(Salesforce sf) {
    return sf.connectOperations().getCommunities();
  }

  /** GET of a custom Apex REST resource, configured with {@code quickstart.apex-path}. */
  public Object apex(Salesforce sf) {
    if (apexPath == null || apexPath.isBlank()) {
      throw new ResponseStatusException(
          HttpStatus.NOT_IMPLEMENTED,
          "Set quickstart.apex-path to an @RestResource path such as /MyService/ping");
    }
    return sf.customApiOperations().getForApexObject(apexPath, Object.class);
  }

  /**
   * Create, read, update and delete one Account. Disabled unless {@code
   * quickstart.enable-writes=true}.
   */
  public Map<String, Object> accountLifecycle(Salesforce sf) {
    if (!writesEnabled) {
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN,
          "Writes are disabled. Set quickstart.enable-writes=true (it creates and deletes a test Account in the org you are logged in to).");
    }
    SObjectOperations ops = sf.sObjectsOperations();
    Map<String, Object> steps = new LinkedHashMap<>();

    Map<String, Object> created =
        ops.create("Account", Map.of("Name", "Quickstart demo " + UUID.randomUUID()));
    String id = String.valueOf(created.get("id"));
    steps.put("1-create", created);
    try {
      ops.update("Account", id, Map.of("Phone", "555-0100"));
      steps.put("2-update", "Phone set to 555-0100");
      steps.put("3-read", ops.getRow("Account", id, "Id", "Name", "Phone"));
    } finally {
      ops.delete("Account", id);
      steps.put("4-delete", "deleted " + id);
    }
    return steps;
  }

  static String escapeSosl(String term) {
    StringBuilder sb = new StringBuilder(term.length());
    for (char c : term.toCharArray()) {
      if (SOSL_RESERVED.indexOf(c) >= 0) {
        sb.append('\\');
      }
      sb.append(c);
    }
    return sb.toString();
  }

  private static Map<String, Object> toMap(QueryResult result) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("totalSize", result.getTotalSize());
    out.put("done", result.isDone());
    out.put("nextRecordsUrl", result.getNextRecordsUrl());
    out.put("records", records(result));
    return out;
  }

  private static List<Map<String, Object>> records(QueryResult result) {
    return result.getRecords().stream().map(SalesforceExamples::item).toList();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> item(ResultItem item) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("type", item.getType());
    m.putAll((Map<String, Object>) item.getAttributes());
    return m;
  }
}
