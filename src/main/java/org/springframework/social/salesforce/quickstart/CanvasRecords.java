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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.canvas.CanvasRecordContext;

/**
 * Finds the record a Canvas component is placed on. Where the component is shown decides how:
 *
 * <ul>
 *   <li><b>Visualforce</b> (and similar): Salesforce sends the record inside the signed request
 *       ({@code environment.record}), so we show exactly what it sent.
 *   <li><b>Lightning ({@code aura})</b>: no record data is sent, only the record's id in the {@code
 *       recordId} parameter. We ask Salesforce for the record, using the token from the request.
 * </ul>
 */
final class CanvasRecords {

  /** The record to show, where it came from, and a note if something went wrong. */
  record Found(String source, Map<String, Object> fields, String note) {}

  private static final Pattern SOBJECT_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
  private static final Pattern RECORD_ID = Pattern.compile("[a-zA-Z0-9]{15}|[a-zA-Z0-9]{18}");

  private CanvasRecords() {}

  /**
   * The record exactly as Salesforce sent it in the signed request: the id, the {@code attributes}
   * (object type and URL) and every field, nulls included.
   *
   * @return the record's properties, or {@code null} if the request carried none (Lightning sends
   *     an empty record)
   */
  static Map<String, Object> sentWithRequest(CanvasRecordContext record) {
    if (record == null
        || (record.Id() == null && record.attributes() == null && record.fields().isEmpty())) {
      return null;
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("Id", record.Id());
    if (record.attributes() != null) {
      Map<String, Object> attributes = new LinkedHashMap<>(); // keep type before url
      attributes.put("type", record.attributes().type());
      attributes.put("url", record.attributes().url());
      out.put("attributes", attributes);
    }
    out.putAll(record.fields());
    return out;
  }

  /**
   * Reads the record from Salesforce with the request's own token. Lightning also passes the
   * sObject name in the {@code type} parameter, so that is used when present. Otherwise the type
   * comes from the id's three character key prefix. With no field list, {@code getRow} returns
   * every field the user can see.
   *
   * @param sf a client built from the Canvas request ({@code provider.getApi()})
   * @param recordId the record id from the {@code recordId} parameter
   * @param type the sObject name from the {@code type} parameter, or {@code null}
   */
  static Found fetch(Salesforce sf, String recordId, String type) {
    if (recordId == null || !RECORD_ID.matcher(recordId).matches()) {
      return new Found(
          "recordId parameter", Map.of(), "The recordId parameter is not a Salesforce id.");
    }
    try {
      String sObject =
          type != null && SOBJECT_NAME.matcher(type).matches()
              ? type
              : sObjectForPrefix(sf, recordId);
      if (sObject == null) {
        return new Found(
            "fetched from Salesforce with getApi()",
            Map.of(),
            "No sObject the user can see has the key prefix " + recordId.substring(0, 3) + ".");
      }
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("sObject type", sObject);
      sf.sObjectsOperations()
          .getRow(sObject, recordId)
          .forEach((k, v) -> row.put(String.valueOf(k), v));
      return new Found("fetched from Salesforce with getApi()", row, null);
    } catch (RuntimeException e) {
      return new Found(
          "fetched from Salesforce with getApi()",
          Map.of(),
          "Could not read the record: " + e.getMessage());
    }
  }

  /**
   * Finds the sObject whose three character key prefix starts the id, for example 001 for Account.
   */
  private static String sObjectForPrefix(Salesforce sf, String recordId) {
    String prefix = recordId.substring(0, 3);
    for (Map<?, ?> sObject : sf.sObjectsOperations().getSObjects()) {
      if (prefix.equals(sObject.get("keyPrefix"))) {
        return String.valueOf(sObject.get("name"));
      }
    }
    return null;
  }
}
