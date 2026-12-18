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

/**
 * The text that goes with each "Show Java" button. The code itself is never written here: each
 * {@link Ref} names a member of this project's source, which {@link SourceSnippets} extracts.
 */
final class ExampleCatalog {

  private static final String EXAMPLES = "SalesforceExamples.java";
  private static final String NATIVE = "SpringSalesforceController.java";
  private static final String SECURITY = "SpringSecurityController.java";
  private static final String CC = "ClientCredentialsApi.java";
  private static final String DPOP = "DPoPClientCredentialsApi.java";
  private static final String DPOP_SPRING = "DPoPSpringSecurityApi.java";
  private static final String DPOP_CODE = "DPoPAuthorizationCodeApi.java";
  private static final String DPOP_SPRING_CONFIG = "DPoPSpringLoginConfig.java";
  private static final String DPOP_SPRING_LOGIN = "DPoPSpringLogin.java";
  private static final String SECURITY_CONFIG = "SecurityConfig.java";
  private static final String REST =
      "https://developer.salesforce.com/docs/atlas.en-us.api_rest.meta/api_rest/";

  /** One example: prose plus the source members to display. */
  record Example(
      String id,
      String title,
      String summary,
      List<String> explanation,
      List<String> keyPoints,
      List<Ref> code,
      String docsUrl) {}

  /** A member of a source file, with a caption shown above it. */
  record Ref(String file, String member, String caption) {}

  private ExampleCatalog() {}

  static List<Example> all() {
    return List.of(
        new Example(
            "login-native",
            "Log in with Spring Salesforce only",
            "The library's own OAuth2 client runs the authorization code flow with PKCE. No Spring Security needed.",
            List.of(
                "Step 1 (`login`): create a random `state` and a PKCE verifier and keep both in the user's HTTP session. Send the user to Salesforce with `state` and the verifier's hash (the challenge). The verifier itself never leaves your server.",
                "Step 2 (`callback`): Salesforce redirects back with a `code`. Check that `state` matches, then call `exchangeForAccess(code, redirectUri, verifier)` to get an `AccessGrant` holding the access token, refresh token and instance URL.",
                "Step 3 (`api`): build a `Salesforce` client for that user. Always pass the user's own instance URL."),
            List.of(
                "Store tokens per user (here, in the session), never in a controller field: controllers are shared by every request.",
                "`provider.getApi(token)` falls back to the last instance URL the OAuth client saw, which is shared by all users. Use `getApi(token, instanceUrl)`.",
                "The library does not store the verifier. Keep it between the redirect and the callback, like `state`.",
                "External Client Apps require PKCE by default. The older `buildAuthorizeUrl(redirectUri, scope, state)` still works for apps that do not."),
            List.of(
                new Ref(NATIVE, "login", "Step 1: redirect the user to Salesforce"),
                new Ref(NATIVE, "callback", "Step 2: exchange the code for tokens"),
                new Ref(NATIVE, "Tokens", "What is kept for each user"),
                new Ref(NATIVE, "api", "Step 3: create the API client"),
                new Ref(NATIVE, "call", "Refreshing an expired access token")),
            "https://help.salesforce.com/s/articleView?id=sf.remoteaccess_oauth_web_server_flow.htm"),
        new Example(
            "login-security",
            "Log in with Spring Security",
            "Spring Security's oauth2Login does the login and keeps the tokens. The library only makes the API calls.",
            List.of(
                "`SecurityConfig` turns on `oauth2Login` and asks Spring Security to add PKCE, which it only does for public clients by default.",
                "Each handler receives the user's `OAuth2AuthorizedClient` through `@RegisteredOAuth2AuthorizedClient`. Spring Security refreshes the access token for you.",
                "`api` wraps the access token in a `Salesforce` client. Spring Security does not keep the token response's `instance_url`, so the instance URL is read from the `urls.rest` entry of the userinfo response."),
            List.of(
                "Set `client-authentication-method=client_secret_post` on the registration; Salesforce reads the client id and secret from the request body.",
                "Without an instance URL the library sends requests to its default host and they fail for most orgs.",
                "Only `https` instance URLs are accepted, and the value comes from Salesforce, not from the user."),
            List.of(
                new Ref(
                    "SecurityConfig.java",
                    "securityFilterChain",
                    "Security configuration with PKCE"),
                new Ref(SECURITY, "me", "A handler receives the authorized client"),
                new Ref(SECURITY, "api", "Create the API client"),
                new Ref(SECURITY, "instanceUrl", "Work out the instance URL")),
            "https://docs.spring.io/spring-security/reference/servlet/oauth2/login/core.html"),
        new Example(
            "me",
            "User details",
            "Who is logged in, from Salesforce's OpenID Connect userinfo endpoint.",
            List.of(
                "`userOperations().getSalesforceUserDetails()` calls `/services/oauth2/userinfo` and returns a `SalesforceUserDetails` with the user id, name, email, preferred username, nickname and organization id.",
                "The userinfo endpoint lives on the login host, not the instance. Passing the login URL to `userOperations(...)` tells the library which host to call."),
            List.of(
                "It worked here with the `api` and `refresh_token` scopes.",
                "The default login host is `login.salesforce.com`; pass yours if you use My Domain or a sandbox."),
            List.of(new Ref(EXAMPLES, "userDetails", "User details")),
            "https://help.salesforce.com/s/articleView?id=sf.remoteaccess_using_userinfo_endpoint.htm"),
        new Example(
            "profile",
            "Chatter profile",
            "The current user's Chatter profile.",
            List.of(
                "`SalesforceProfileMapper.getUserProfile` wraps `chatterOperations().getUserProfile()` and returns a `SalesforceProfile`: id, name, email, first and last name, and photo."),
            List.of(
                "`getUserProfile(userId)` reads another user's profile.",
                "The Chatter status methods (`getStatus`, `updateStatus`) are deprecated; Salesforce retired that resource."),
            List.of(new Ref(EXAMPLES, "chatterProfile", "Chatter profile")),
            REST + "resources_list.htm"),
        new Example(
            "versions",
            "API versions",
            "Which API versions the org supports, and which one this client uses.",
            List.of(
                "`apiOperations().getVersions()` lists every version the org offers. `getVersion()` is the version the client sends requests to; it defaults to `ApiOperations.DEFAULT_API_VERSION` (`v68.0`).",
                "Call `apiOperations().setVersion(\"v62.0\")` to use another."),
            List.of(
                "Versions below `v31.0`, and anything not shaped like `v` + number + `.` + digit, throw `InvalidSalesforceApiVersionException`."),
            List.of(new Ref(EXAMPLES, "apiVersions", "API versions")),
            REST + "intro_versions.htm"),
        new Example(
            "sobjects",
            "List sObjects",
            "Every object the user can see.",
            List.of(
                "`sObjectsOperations().getSObjects()` returns one `Map` per object with its name, label and capability flags. `getSObjectSummary(name)` returns the typed `SObjectSummary` for one object."),
            List.of("The list is limited by the user's permissions."),
            List.of(new Ref(EXAMPLES, "sObjects", "List sObjects")),
            REST + "resources_list.htm"),
        new Example(
            "describe",
            "Describe an sObject",
            "Full metadata for one object: its fields and their types.",
            List.of(
                "`describeSObject(name)` returns an `SObjectDetail`. `getFields()` gives each `Field` with its name, label, type, length and picklist values; `getChildRelationships()` and `getRecordTypeInfos()` are there too."),
            List.of(
                "The name goes into the request URL, so the example accepts only letters, digits and underscores. Do the same with names that come from users.",
                "Describe a custom object by its API name, for example `MyThing__c`."),
            List.of(new Ref(EXAMPLES, "describe", "Describe an sObject")),
            REST + "resources_list.htm"),
        new Example(
            "query",
            "SOQL query",
            "Run a SOQL query and read the first page of results.",
            List.of(
                "`queryOperations().query(soql)` returns a `QueryResult`: `getTotalSize()`, `isDone()`, `getRecords()` and, when there is more, `getNextRecordsUrl()`.",
                "Each record is a `ResultItem`: its type and URL, plus a map of attributes holding the selected fields. The helper below flattens one into a plain `Map` for JSON."),
            List.of(
                "Salesforce returns a page at a time, so `isDone()` can be false even when you wanted everything. See the paging example.",
                "`query(soql, true)` includes deleted records; `queryAll(soql)` pages through every result for you.",
                "Anything in the SOQL string comes from the caller. In your own app, never build SOQL by concatenating untrusted input."),
            List.of(
                new Ref(EXAMPLES, "query", "Run the query"),
                new Ref(EXAMPLES, "toMap", "Turn a QueryResult into a Map"),
                new Ref(EXAMPLES, "item", "Turn a ResultItem into a Map")),
            REST + "resources_query.htm"),
        new Example(
            "all-pages",
            "SOQL paging",
            "Follow nextRecordsUrl until the result is complete.",
            List.of(
                "While `isDone()` is false, pass `getNextRecordsUrl()` to `nextPage(...)` for the next batch. The example stops after a few pages so a large org cannot flood the demo."),
            List.of(
                "`nextPage` accepts a path or a locator and sends the request to the instance URL the client already uses, so a value like `//other.host/x` cannot redirect your token elsewhere.",
                "To load everything with no cap, `queryAll(soql)` does this loop for you. Mind the memory use on big result sets."),
            List.of(new Ref(EXAMPLES, "queryAllPages", "Paging through a result")),
            REST + "resources_query.htm"),
        new Example(
            "search",
            "SOSL search",
            "Search several objects at once.",
            List.of(
                "`searchOperations().search(sosl)` runs a SOSL query and returns a `List<ResultItem>`.",
                "The user's search term goes inside `FIND {...}`, so reserved characters must be escaped with a backslash first. `escapeSosl` does that."),
            List.of(
                "Unescaped characters such as `{`, `}` or `\"` change the query or break it.",
                "`LIMIT` inside each `RETURNING` object caps the results per object."),
            List.of(
                new Ref(EXAMPLES, "search", "Run the search"),
                new Ref(EXAMPLES, "escapeSosl", "Escape the search term")),
            REST + "resources_search.htm"),
        new Example(
            "recent",
            "Recently viewed",
            "Records the user recently viewed.",
            List.of(
                "`recentOperations().recent()` returns a `List<ResultItem>` in the same shape as a query."),
            List.of("The list is per user."),
            List.of(new Ref(EXAMPLES, "recent", "Recently viewed")),
            REST + "resources_list.htm"),
        new Example(
            "limits",
            "Org limits and API usage",
            "How many API calls the org allows, and how many are left.",
            List.of(
                "`limitsOperations().getLimits()` returns a `LimitsResults` with one `LimitResult` (max and remaining) for each limit, such as `getDailyApiRequests()`.",
                "The library also reads Salesforce's `Sforce-Limit-Info` header on every response. `getDailyApiLimit()` and `getDailyApiUsed()` expose it for free, with no extra call."),
            List.of(
                "The header values cover the calls made on that client object. This app creates a new client for each request, so they only reflect the request being served.",
                "Keep one client per user if you want a running total."),
            List.of(new Ref(EXAMPLES, "limits", "Limits and tracked usage")),
            REST + "resources_list.htm"),
        new Example(
            "communities",
            "Communities",
            "Digital Experience sites in the org.",
            List.of(
                "`connectOperations().getCommunities()` returns `Community` objects with id, name, status and URLs. `getCommunityUsers(communityId)` lists a site's members."),
            List.of(
                "Orgs without Digital Experiences usually answer with an error, which the library raises as an `ApiException`; this app turns it into an HTTP error response."),
            List.of(new Ref(EXAMPLES, "communities", "Communities")),
            REST + "resources_list.htm"),
        new Example(
            "apex",
            "Custom Apex REST",
            "Call your own @RestResource Apex class.",
            List.of(
                "`customApiOperations().getForApexObject(path, type)` sends a GET to `{instanceUrl}/services/apexrest{path}` and converts the JSON to `type`. `postForApexObject`, `putForApexObject`, `patchForApexObject` and `deleteForApexObject` work the same way.",
                "Set `quickstart.apex-path` to try it, for example `/MyService/ping`."),
            List.of(
                "The path must start with `/`. Apex REST has no API version in the URL.",
                "Pass a class of your own as the response type to get a typed result; this example uses `Object`.",
                "`executeApexApi(...)` gives you the full `ResponseEntity` when you need headers or the status."),
            List.of(new Ref(EXAMPLES, "apex", "GET a custom Apex resource")),
            "https://developer.salesforce.com/docs/atlas.en-us.apexcode.meta/apexcode/apex_rest.htm"),
        new Example(
            "lifecycle",
            "Create, update, read, delete",
            "The full write cycle on one Account.",
            List.of(
                "`sObjectsOperations()` has `create`, `update`, `getRow` and `delete`. `create` returns a map holding the new record's `id`; `update` takes the id and the changed fields; `getRow` takes the fields to read.",
                "The deletion sits in a `finally` block so the test record is removed even if an earlier step fails."),
            List.of(
                "Disabled unless `quickstart.enable-writes=true`. It runs against whichever org you logged in to and does not check the org type, so enable it only where creating and deleting a test Account is acceptable.",
                "Fields are a `Map<String, Object>` keyed by API name, so custom fields work the same way.",
                "Failures raise exceptions such as `InsufficientPermissionException` or `SalesforceRequestException`."),
            List.of(new Ref(EXAMPLES, "accountLifecycle", "Create, update, read and delete")),
            REST + "dome_sobject_retrieve.htm"),
        new Example(
            "client-credentials",
            "Client credentials (no login)",
            "Server-to-server: the app asks Salesforce for a token with its own key and secret. No user logs in.",
            List.of(
                "`clientCredentialsAccess(scope)` posts the app's key and secret to the token endpoint and returns an `AccessGrant`. There is no redirect and no refresh token.",
                "Every call then runs as the app's \"run-as\" user, chosen when the Connected or External Client App was set up. The token belongs to the whole application, so one is kept in `ClientCredentialsApi` and shared.",
                "When Salesforce rejects the token it has expired. There is nothing to refresh, so `call` asks again and retries once."),
            List.of(
                "The flow works only against your My Domain URL, not `login.salesforce.com`.",
                "Nobody logs in, so these endpoints would let anyone who can reach this app read the run-as user's data. They are off unless `QUICKSTART_ENABLE_CLIENT_CREDENTIALS=true` and the app's key and secret are set.",
                "An app that requires DPoP refuses this plain Bearer flow. See the DPoP example for that case.",
                "The token is never returned in a response; `/token` shows only its type, scope and instance URL."),
            List.of(
                new Ref(CC, "token", "Ask Salesforce for a token, once"),
                new Ref(CC, "api", "Build the API client"),
                new Ref(CC, "call", "Run a call, replacing an expired token")),
            "https://help.salesforce.com/s/articleView?id=sf.remoteaccess_oauth_flows.htm"),
        new Example(
            "dpop",
            "Client credentials with DPoP",
            "The same flow for an app that requires DPoP (RFC 9449): the token is bound to a key this application holds, and every request carries a proof signed with it.",
            List.of(
                "`DPoPBinding.generate()` creates a P-256 key pair. Pass it to `clientCredentialsAccess(scope, binding)`: the library signs the token request, answers Salesforce's nonce challenge, and throws `DPoPException` if the token that comes back is not DPoP-bound.",
                "`getApi(token, instanceUrl, binding)` builds a `Salesforce` that sends `Authorization: DPoP` and a new proof on every request, and never a Bearer header. When Salesforce rejects a proof because the nonce is stale, the library gets a new nonce and retries once.",
                "This example keeps the key in memory, one per application. The library stores nothing: keeping a key, token or nonce between runs is up to you. `/token` shows the key's thumbprint, which identifies it without revealing it."),
            List.of(
                "Use the binding that the token was issued to. A Bearer call with a DPoP-bound token looks like an expired session (`INVALID_SESSION_ID`), which would send a refresh-on-401 loop the wrong way.",
                "DPoP needs a My Domain URL, and the app must be set to require it. A different app from the plain example is needed, because a DPoP-requiring app refuses plain Bearer requests.",
                "Treat the private key like a client secret: never log it or return it. `DPoPBinding.toString()` never shows key material.",
                "Same safety switch as the plain example: off unless `QUICKSTART_ENABLE_CLIENT_CREDENTIALS=true` and `SF_DPOP_CLIENT_ID` / `SF_DPOP_CLIENT_SECRET` are set."),
            List.of(
                new Ref(DPOP, "token", "Get a DPoP-bound token"),
                new Ref(DPOP, "api", "Build a client that signs every request"),
                new Ref(DPOP, "call", "Run a call, replacing a rejected token")),
            "https://www.rfc-editor.org/rfc/rfc9449"),
        new Example(
            "dpop-spring",
            "Client credentials with DPoP, using Spring Security",
            "The DPoP example again, with Spring Security's authorized client manager getting and keeping the token. Spring Security has no client-side DPoP, so the library adds it.",
            List.of(
                "Register the client as usual (`client_credentials`, `client_secret_post`, the My Domain token URI) and build an `OAuth2AuthorizedClientManager`. The one change is the provider's token response client: `DPoPClientCredentialsTokenResponseClient` signs the token request with the registration's key, answers Salesforce's nonce challenge, and throws `DPoPException` if the token is not DPoP-bound.",
                "`manager.authorize(...)` sends a token request only when there is no unexpired token, so there is no token field to keep. `SalesforceDPoP.api(authorizedClient)` then builds a `Salesforce` that sends `Authorization: DPoP` and a new proof on every request, and never a Bearer header.",
                "Share one `DPoPBindings` and one nonce store between the two classes: the token is bound to the registration's key, and the first REST call reuses the nonce the token endpoint issued. When a nonce is stale the library gets a new one and retries once."),
            List.of(
                "Spring Security's authorized client drops the token response's `instance_url`, so `api(client)` uses the origin of the token URI, which is the My Domain URL. Pass the instance URL as a second argument if yours differs.",
                "`InMemoryDPoPBindings` keeps one key per registration in memory: a restart means a new key and a new token. That is fine for client credentials; implement `DPoPBindings` to keep keys elsewhere.",
                "`spring-security-oauth2-client` is an optional dependency of the library, built against Spring Security 7.0 and tested against 7.2. This app brings its own.",
                "Same app and safety switch as the native DPoP example: off unless `QUICKSTART_ENABLE_CLIENT_CREDENTIALS=true` and `SF_DPOP_CLIENT_ID` / `SF_DPOP_CLIENT_SECRET` are set."),
            List.of(
                new Ref(
                    DPOP_SPRING,
                    "registration",
                    "Register the Salesforce app as a Spring Security client"),
                new Ref(DPOP_SPRING, "manager", "Give the manager the DPoP token response client"),
                new Ref(
                    DPOP_SPRING, "token", "Get the authorized client (a token only when needed)"),
                new Ref(DPOP_SPRING, "api", "Build a client that signs every request"),
                new Ref(DPOP_SPRING, "call", "Run a call, replacing a rejected token")),
            "https://www.rfc-editor.org/rfc/rfc9449"),
        new Example(
            "dpop-code",
            "Log in with DPoP and keep the session refreshed",
            "The authorization code flow for an app that requires DPoP: the key is made at login, the refresh token is rotated on every refresh, and logout revokes the session with a signed proof.",
            List.of(
                "Salesforce wants the key's thumbprint on the authorize request (`dpop_jkt`), so `login` makes the `DPoPBinding` first and keeps it in the server-side session beside `state` and the PKCE verifier. PKCE is required. The key never goes into a cookie, a URL or a response.",
                "`exchangeForAccess(code, redirectUri, verifier, binding)` signs the code exchange, answers Salesforce's nonce challenge, and throws `DPoPException` if the token is not DPoP-bound. The refresh token and the key are then saved through a `DPoPRefreshStore`.",
                "Salesforce rotates the refresh token on every refresh, and replaying an old one revokes the whole family. `DPoPRefreshCoordinator.refresh(key)` therefore runs refreshes for one key one after the other and saves the new refresh token before it returns the new access token. When the refresh token no longer works (expired, revoked or replayed: Salesforce does not say which) it throws `DPoPReauthorizationRequiredException` and the user logs in again.",
                "Logout calls `revokeToken(refreshToken, binding)`: revoke needs a proof too, and the plain `revokeToken(token)` would leave a DPoP session alive."),
            List.of(
                "The store here keeps the credential in the HTTP session, as bytes, and is an example only. Keep real refresh tokens and private keys encrypted, in a database or vault, and never log them.",
                "The coordinator's lock is per process. With several instances, add your own lock (a database row lock, for instance) around `refresh`.",
                "If `save` fails after a refresh, `RotatedTokenNotPersistedException` carries the new grant, the only copy of the new refresh token. This example cannot recover it and asks the user to log in again.",
                "Needs the DPoP app with this callback URL, the `refresh_token` scope, PKCE required and refresh token rotation. A DPoP login needs a My Domain URL."),
            List.of(
                new Ref(DPOP_CODE, "login", "Make the key and send the user to Salesforce"),
                new Ref(
                    DPOP_CODE,
                    "complete",
                    "Exchange the code with the key, then save the credential"),
                new Ref(DPOP_CODE, "call", "Run a call, refreshing through the coordinator"),
                new Ref(DPOP_CODE, "logout", "Revoke with a signed proof")),
            "https://www.rfc-editor.org/rfc/rfc9449"),
        new Example(
            "dpop-spring-code",
            "Log in with DPoP through Spring Security",
            "The same DPoP login as above, but Spring Security runs the redirect, the code exchange and the refresh; the library supplies the DPoP parts.",
            List.of(
                "Spring Security has no client-side DPoP, so three pieces come from the library. `DPoPAuthorizationRequestCustomizer` makes a new key for each login, adds `dpop_jkt` and keeps the key in the authorization request, which lives in the server-side session. `DPoPAuthorizationCodeTokenResponseClient` signs the code exchange with that key. `DPoPRefreshTokenTokenResponseClient` signs each refresh.",
                "Spring's refresh request does not say which user it is for, so the key is found by refresh token, through a `DPoPTokenBindings` that you implement over your own store. The refresh client takes a lock per token, moves the key to the rotated token and forgets it when Salesforce reports `invalid_grant`.",
                "This uses `oauth2Client`, not `oauth2Login`: `oauth2Login` calls Salesforce's userinfo endpoint with a plain Bearer header, which a DPoP-bound token refuses. The name and photo in the header come from a signed API call instead.",
                "`SalesforceDPoP.userApi(client, tokenBindings)` builds the `Salesforce` for the authorized client. Logout revokes the refresh token with a signed proof."),
            List.of(
                "Spring Security takes one token response client per grant, so the beans here send this registration to the DPoP clients and every other registration to Spring's own.",
                "The key store here is in memory, so a restart means logging in again. Keep real keys and refresh tokens encrypted and never log them.",
                "Spring saves the refreshed client after the refresh returns, so a crash in between can lose the rotated refresh token. The native flow above saves first and avoids that.",
                "Refreshes of one token are serialized in this process only. With several instances add your own lock."),
            List.of(
                new Ref(
                    SECURITY_CONFIG, "securityFilterChain", "Key per login, and the DPoP clients"),
                new Ref(DPOP_SPRING_CONFIG, "codeTokenClient", "Exchange the code with the key"),
                new Ref(DPOP_SPRING_CONFIG, "refreshTokenClient", "Refresh with the key"),
                new Ref(DPOP_SPRING_CONFIG, "authorizedClientManager", "Refresh when expired"),
                new Ref(DPOP_SPRING_LOGIN, "api", "Build a client that signs every request"),
                new Ref(DPOP_SPRING_LOGIN, "logout", "Revoke with a signed proof")),
            "https://www.rfc-editor.org/rfc/rfc9449"),
        new Example(
            "canvas",
            "Receive a Salesforce Canvas app request",
            "Verify the signed request Salesforce POSTs when a Canvas component loads, then show what it carries.",
            List.of(
                "When a Canvas component loads, Salesforce POSTs a form field named `signed_request` to your Canvas URL, from an iframe on a Salesforce page. The value is a signature, a period, and the request details, both Base64 encoded.",
                "`new SalesforceCanvasServiceProvider(signedRequest, secret)` checks the HMAC-SHA256 signature with the Canvas app's consumer secret first, and only then reads the details. A forged or altered request throws `SecurityException`. `getCanvasRequest()` returns the decoded `CanvasRequest`: user, organization, application, environment, links and client.",
                "Where the component is shown changes what the request carries. In Visualforce it includes the record's properties, which the page shows as sent. In Lightning (`displayLocation` is `aura`) it carries only the record's id and object name, in the `recordId` and `type` parameters, so `getApi()` builds a client from the request's token and the record is read from Salesforce.",
                "The request is the login. There is no session and no redirect: the page is the response to the POST. The same provider can also build a `Salesforce` client from the request's token with `getApi()`."),
            List.of(
                "The signature proves the request came from Salesforce, not that the text in it is safe. Names and record fields are escaped before they go into the page.",
                "Use the consumer secret of the Connected App that has Canvas enabled. It is `CANVAS_CONSUMER_SECRET`, and may differ from `SF_CLIENT_SECRET`.",
                "Salesforce cannot send a CSRF token, and the page is shown in Salesforce's iframe. So `/canvas` has its own security rules: CSRF off for that path only, and a `frame-ancestors` policy instead of `X-Frame-Options: DENY`.",
                "The OAuth and refresh tokens in the request are never displayed or logged.",
                "The library checks the signature but not the age of the request, so a captured request could be replayed. Salesforce documents `issuedAt` as for internal use only, so do not build an age check on it. The page shows it as sent, labelled accordingly. Serve `/canvas` over https and keep the consumer secret private.",
                "Salesforce accepts an `http://localhost` Canvas URL for local testing. Any other host must use https."),
            List.of(
                new Ref("CanvasController.java", "canvas", "Verify the signed request and show it"),
                new Ref("CanvasController.java", "record", "Which record is the component on?"),
                new Ref(
                    "CanvasRecords.java",
                    "sentWithRequest",
                    "Visualforce: the record Salesforce sent (environment.record)"),
                new Ref("CanvasRecords.java", "fetch", "Lightning: read the record with getApi()"),
                new Ref(
                    "SecurityConfig.java",
                    "canvasSecurityFilterChain",
                    "Security rules for /canvas")),
            "https://developer.salesforce.com/docs/atlas.en-us.platform_connect.meta/platform_connect/canvas_framework_intro.htm"),
        new Example(
            "logout",
            "Log out and revoke tokens",
            "End the session and revoke the Salesforce token.",
            List.of(
                "`revokeToken(token)` revokes a token at Salesforce. Revoking the refresh token also revokes the access tokens issued from it, so one call is enough.",
                "A token that is already revoked or expired makes Salesforce answer with an error. A logout should not fail because of that, so the error is logged and ignored.",
                "With Spring Security the tokens live in the session, so they must be revoked before the session is destroyed. That is why the handler ends the session itself, afterwards."),
            List.of(
                "Revoking only the access token leaves the refresh token usable.",
                "Without revocation, tokens stay valid until they expire, even after the user has logged out of your app."),
            List.of(
                new Ref(NATIVE, "logout", "Flow 1: revoke, then end the session"),
                new Ref(
                    "SalesforceRevokeLogoutHandler.java",
                    "logout",
                    "Flow 2: revoke before Spring Security ends the session"),
                new Ref(
                    "SalesforceRevokeLogoutHandler.java",
                    "revoke",
                    "Choosing which token to revoke")),
            "https://help.salesforce.com/s/articleView?id=sf.remoteaccess_oauth_endpoints.htm"));
  }
}
