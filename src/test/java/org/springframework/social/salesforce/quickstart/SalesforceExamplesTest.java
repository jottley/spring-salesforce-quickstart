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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.salesforce.api.QueryOperations;
import org.springframework.salesforce.api.QueryResult;
import org.springframework.salesforce.api.ResultItem;
import org.springframework.salesforce.api.SObjectOperations;
import org.springframework.salesforce.api.Salesforce;
import org.springframework.salesforce.connect.SalesforceProfileMapper;
import org.springframework.web.server.ResponseStatusException;

/** The examples run against a mocked {@link Salesforce}, so no org is needed. */
class SalesforceExamplesTest {

  private final Salesforce sf = mock(Salesforce.class);
  private final QueryOperations query = mock(QueryOperations.class);
  private final SObjectOperations sobjects = mock(SObjectOperations.class);
  private final SalesforceProfileMapper mapper = mock(SalesforceProfileMapper.class);

  private SalesforceExamples examples(boolean writes) {
    when(sf.queryOperations()).thenReturn(query);
    when(sf.sObjectsOperations()).thenReturn(sobjects);
    return new SalesforceExamples(mapper, "https://login.salesforce.com", writes, "");
  }

  private static ResultItem account(String id) {
    ResultItem item = new ResultItem("Account", "/services/data/v68.0/sobjects/Account/" + id);
    item.setAttributes(Map.of("Id", id));
    return item;
  }

  @Test
  void escapesSoslReservedCharacters() {
    assertThat(SalesforceExamples.escapeSosl("a&b} OR {c")).isEqualTo("a\\&b\\} OR \\{c");
    assertThat(SalesforceExamples.escapeSosl("plain")).isEqualTo("plain");
  }

  @Test
  void queryAllPagesFollowsNextRecordsUrl() {
    QueryResult first = new QueryResult(2, false);
    first.setRecords(List.of(account("001A")));
    first.setNextRecordsUrl("/services/data/v68.0/query/01g-2000");
    QueryResult second = new QueryResult(2, true);
    second.setRecords(List.of(account("001B")));
    when(query.query("SELECT Id FROM Account")).thenReturn(first);
    when(query.nextPage("/services/data/v68.0/query/01g-2000")).thenReturn(second);

    Map<String, Object> result = examples(false).queryAllPages(sf, "SELECT Id FROM Account");

    assertThat(result).containsEntry("pagesFetched", 2).containsEntry("complete", true);
    assertThat((List<?>) result.get("records")).hasSize(2);
  }

  @Test
  void describeRejectsNamesThatAreNotSObjectNames() {
    assertThatThrownBy(() -> examples(false).describe(sf, "../limits"))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void writesAreRefusedUnlessEnabled() {
    assertThatThrownBy(() -> examples(false).accountLifecycle(sf))
        .isInstanceOf(ResponseStatusException.class);
    verify(sobjects, never()).create(any(), anyMap());
  }

  @Test
  void lifecycleDeletesTheAccountItCreated() {
    when(sobjects.create(eq("Account"), anyMap())).thenReturn(Map.of("id", "001X"));
    when(sobjects.getRow(eq("Account"), eq("001X"), any(String[].class)))
        .thenReturn(Map.of("Id", "001X"));

    examples(true).accountLifecycle(sf);

    InOrder order = inOrder(sobjects);
    order.verify(sobjects).create(eq("Account"), anyMap());
    order.verify(sobjects).update(eq("Account"), eq("001X"), anyMap());
    order.verify(sobjects).delete("Account", "001X");
  }

  @Test
  void lifecycleStillDeletesWhenAnEarlierStepFails() {
    when(sobjects.create(eq("Account"), anyMap())).thenReturn(Map.of("id", "001X"));
    when(sobjects.update(eq("Account"), eq("001X"), anyMap()))
        .thenThrow(new IllegalStateException("boom"));

    assertThatThrownBy(() -> examples(true).accountLifecycle(sf))
        .isInstanceOf(IllegalStateException.class);
    verify(sobjects).delete("Account", "001X");
  }
}
