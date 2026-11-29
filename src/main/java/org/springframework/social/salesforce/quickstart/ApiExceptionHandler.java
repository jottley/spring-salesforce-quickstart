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

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.salesforce.api.ApiException;
import org.springframework.salesforce.api.InsufficientPermissionException;
import org.springframework.salesforce.api.InvalidAuthorizationException;
import org.springframework.salesforce.api.InvalidSalesforceApiVersionException;
import org.springframework.salesforce.api.RateLimitExceededException;
import org.springframework.salesforce.api.ResourceNotFoundException;
import org.springframework.salesforce.api.SalesforceRequestException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps the library's exception hierarchy to HTTP responses. Every Salesforce failure the library
 * detects is an {@link ApiException}, so one advice covers them all; the specific subclasses let a
 * real application react differently to, say, an expired token and a rate limit.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(InvalidAuthorizationException.class)
  public ProblemDetail unauthorized(ApiException e) {
    return problem(HttpStatus.UNAUTHORIZED, e);
  }

  @ExceptionHandler(InsufficientPermissionException.class)
  public ProblemDetail forbidden(ApiException e) {
    return problem(HttpStatus.FORBIDDEN, e);
  }

  @ExceptionHandler(ResourceNotFoundException.class)
  public ProblemDetail notFound(ApiException e) {
    return problem(HttpStatus.NOT_FOUND, e);
  }

  @ExceptionHandler(RateLimitExceededException.class)
  public ProblemDetail rateLimited(ApiException e) {
    return problem(HttpStatus.TOO_MANY_REQUESTS, e);
  }

  @ExceptionHandler({SalesforceRequestException.class, InvalidSalesforceApiVersionException.class})
  public ProblemDetail badRequest(ApiException e) {
    return problem(HttpStatus.BAD_REQUEST, e);
  }

  /** Anything else Salesforce (or the connection to it) got wrong. */
  @ExceptionHandler(ApiException.class)
  public ProblemDetail badGateway(ApiException e) {
    return problem(HttpStatus.BAD_GATEWAY, e);
  }

  private static ProblemDetail problem(HttpStatus status, ApiException e) {
    return ProblemDetail.forStatusAndDetail(status, e.getMessage());
  }
}
