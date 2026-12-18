# spring-salesforce-quickstart

A runnable Spring Boot app that shows how to use **[Spring Salesforce](https://github.com/jottley/spring-salesforce)** to log in to Salesforce and call its REST API. It has one small example per library feature, and a **Show Java** button next to each that explains the code behind it.

- Library: [github.com/jottley/spring-salesforce](https://github.com/jottley/spring-salesforce) (its README covers every operation, the OAuth client and the exceptions)
- This project: [github.com/jottley/spring-salesforce-quickstart](https://github.com/jottley/spring-salesforce-quickstart)

It demonstrates **both** supported ways to log a user in, plus three server-to-server examples with no login (see [Client credentials](#4-client-credentials-no-login)). For an app that requires **DPoP** ([RFC 9449](https://www.rfc-editor.org/rfc/rfc9449)) it shows the two logins again, and the server-to-server examples include DPoP versions (see [DPoP](#5-dpop)):

| | Flow 1: Spring Salesforce only | Flow 2: Spring Security |
|---|---|---|
| Login | `SalesforceOAuth2Client` (library) | `oauth2Login` (Spring Security) |
| Token storage and refresh | You (shown: HTTP session, refresh on 401) | Spring Security |
| Start at | `/spring-salesforce/login` | `/spring-security/me` |
| Needs `spring-boot-starter-oauth2-client` | No | Yes |

Every login flow, including the two DPoP ones, exposes the same endpoints under its prefix, backed by one shared class ([SalesforceExamples](src/main/java/org/springframework/social/salesforce/quickstart/SalesforceExamples.java)).

## Requirements
- Java 21 and Maven 3.9+
- A Salesforce org you are comfortable creating test data in (Developer Edition, sandbox, scratch org, ...). Only the optional write demo changes data, and it is off by default.
- A Connected App or External Client App (step 1 below)

## Build

```bash
mvn clean package        # compiles, runs the tests, builds target/*.jar
mvn test                 # tests only; no Salesforce org needed
```

The `spring-salesforce` dependency (`org.springframework:spring-salesforce`, version set by `spring.salesforce.version` in `pom.xml`) is downloaded from the project's Repsy repository, which `pom.xml` already lists. To build against a local checkout of the library instead:

```bash
git clone https://github.com/jottley/spring-salesforce.git
cd spring-salesforce && mvn install      # installs it into ~/.m2
```

Then build this project as above (add `-o` to work offline).

## 1. Create the Salesforce app
Create a Connected App or External Client App with OAuth enabled and these **callback URLs**:

```
http://localhost:8080/spring-salesforce/oauth2/code
http://localhost:8080/login/oauth2/code/salesforce
```

Scopes: `api` and `refresh_token`. Enable the authorization code flow and note the consumer key and secret. Leave "Require PKCE" on; the app sends a PKCE challenge in both flows. New apps may need a few minutes before they work.

**For DPoP (optional, section 5):** create a second app. An app that requires DPoP refuses plain Bearer requests, so it cannot be the app above. Give it these callback URLs, the `api` and `refresh_token` scopes, **Require PKCE**, **Require DPoP**, and refresh token rotation. (By 2027-03-30 Salesforce expects new apps to use refresh token rotation, PKCE and a proof-of-possession control such as DPoP.)

```
http://localhost:8080/dpop-code/oauth2/code
http://localhost:8080/dpop-spring-code/callback
```

The DPoP examples need your My Domain as `SF_LOGIN_URL`. The server-to-server DPoP examples also need the client credentials flow enabled on this app (section 4).

## 2. Configure and run
Credentials come from environment variables, never from source control:

| Variable | Meaning | Default |
|---|---|---|
| `SF_CLIENT_ID` | Consumer key | none (required) |
| `SF_CLIENT_SECRET` | Consumer secret | none (required) |
| `SF_LOGIN_URL` | Login host | `https://login.salesforce.com` |
| `SF_DPOP_CLIENT_ID`, `SF_DPOP_CLIENT_SECRET` | Key and secret of the DPoP app (section 5) | none (the DPoP examples are off) |
| `SF_DPOP_REDIRECT_URI` | Callback of the native DPoP login, if you changed it | `http://localhost:8080/dpop-code/oauth2/code` |
| `CANVAS_CONSUMER_SECRET` | Consumer secret of the Canvas app (only for the Canvas page) | none (`/canvas` is off) |
| `QUICKSTART_ENABLE_WRITES` | Turns on the write demo (creates and deletes a test Account) | `false` |

```bash
export SF_CLIENT_ID=<consumer key>
export SF_CLIENT_SECRET=<consumer secret>
export SF_LOGIN_URL=https://mydomain.my.salesforce.com   # optional, see below
mvn spring-boot:run
# or: java -jar target/spring-salesforce-quickstart-*.jar
```

**Or use a properties file.** Every variable above can also be set in a properties file, under the same name, because the placeholders in `application.properties` resolve from Spring's whole environment. Create `config/application.properties` next to where you run the app (Spring Boot reads it automatically and it overrides the bundled file):

```properties
SF_CLIENT_ID=<consumer key>
SF_CLIENT_SECRET=<consumer secret>
SF_LOGIN_URL=https://mydomain.my.salesforce.com
SF_DPOP_CLIENT_ID=<consumer key of the DPoP app>
SF_DPOP_CLIENT_SECRET=<consumer secret>
```

`config/` is in `.gitignore`, so it is not committed; keep secrets out of any file that is. An environment variable wins over the file, so you can mix the two.

**Login host:** set `SF_LOGIN_URL` to your My Domain if Salesforce answers `invalid_client_id`, which new External Client Apps often do on the generic host. Sandboxes use `https://test.salesforce.com`.

**PKCE:** Flow 1 uses the library's `Pkce` helper and keeps the verifier in the session. Flow 2 enables Spring Security's PKCE customizer.

## 3. Use it
1. Open <http://localhost:8080>. The box at the top shows the configuration the app is using (login host, whether the client ID is set, callback URLs, scopes) and links to this README.
2. Click **Log in** on one of the cards (flows 1 and 2, or the two DPoP logins from section 5) and approve access in Salesforce. You return to the home page, and the header shows your name with a **Log out** button on the right.
3. Pick the flow's prefix in the dropdown (it is chosen for you after login) and click any path in the **Examples** table. The JSON response appears below the table.
4. Click **Show Java** on any row, on the login sections or on the logout row to see the explanation and the real code.
5. Log out with the header button. The tokens are revoked at Salesforce and the session ends.

If something fails, the response box shows the status code. `401` means you are not logged in for that flow; the other library errors map to `403`, `404`, `429` and so on ([ApiExceptionHandler](src/main/java/org/springframework/social/salesforce/quickstart/ApiExceptionHandler.java)).

## 4. Client credentials (no login)
Server-to-server: the app asks Salesforce for a token with its own key and secret and calls the API as the app's run-as user. Three examples, each under its own prefix:

| Prefix | Token | Needs |
|---|---|---|
| `/client-credentials/**` | plain Bearer | an app with the client credentials flow enabled and a run-as user |
| `/dpop/**` | DPoP-bound ([RFC 9449](https://www.rfc-editor.org/rfc/rfc9449)) | an app that **requires DPoP**; needs Spring Salesforce 3.1.1 or later |
| `/dpop-spring/**` | DPoP-bound, through Spring Security's `OAuth2AuthorizedClientManager` | the same DPoP app as `/dpop/**` |

Each has `/token` (type, scope, instance URL, and for DPoP the key's thumbprint; never the token), `/limits`, `/versions` and `/query`. They need **two different Salesforce apps**: an app that requires DPoP refuses plain Bearer requests. Both flows need your My Domain as `SF_LOGIN_URL`, because the client credentials flow is not available on `login.salesforce.com`.

They are **off by default**, because there is no login: anyone who can reach this app would read the run-as user's data. To use them:

| Variable | Meaning |
|---|---|
| `QUICKSTART_ENABLE_CLIENT_CREDENTIALS` | `true` to turn both on (default `false`) |
| `SF_CC_CLIENT_ID`, `SF_CC_CLIENT_SECRET` | The plain app's key and secret |
| `SF_DPOP_CLIENT_ID`, `SF_DPOP_CLIENT_SECRET` | The DPoP app's key and secret |
| `SF_CC_SCOPE` | Optional scope to request |

An example whose key and secret are missing stays off (404). The DPoP example keeps its key pair in memory, one per run; the library stores nothing, so keeping a key or token between runs is up to your app. Click **Show Java** on either row of the home page for the code. `/dpop-spring/**` does the same as `/dpop/**` with Spring Security getting and keeping the token (the library adds DPoP, which Spring Security does not have on the client side) and shares the DPoP app's variables.

## 5. DPoP
For an app that requires DPoP ([RFC 9449](https://www.rfc-editor.org/rfc/rfc9449)), every request carries a fresh signed proof, and the token is bound to a key the app holds. A stolen token is useless without the key. The library makes the key and the proofs; this section shows four ways to use it. Set up the DPoP app first (section 1) and set `SF_DPOP_CLIENT_ID` and `SF_DPOP_CLIENT_SECRET`.

| Prefix | How the user is logged in | Token and refresh |
|---|---|---|
| `/dpop-code/**` | native library login (`SalesforceOAuth2Client`) | `DPoPRefreshCoordinator`, you store the credential |
| `/dpop-spring-code/**` | Spring Security `oauth2Client` plus the library's DPoP token clients | Spring Security, with the library's refresh client |
| `/dpop/**`, `/dpop-spring/**` | no login (client credentials) | see [section 4](#4-client-credentials-no-login) |

The two login flows offer every endpoint listed under [Endpoints](#endpoints), and the writes stay behind `quickstart.enable-writes`. **Log out** (in the header, or on the card) revokes the session with a signed proof. If a login fails, the page shows Salesforce's reason.

### Log in with DPoP (`/dpop-code/**`)
Click **Log in** on the "DPoP login" card, or open `/dpop-code/login`; then `/dpop-code/token` and every example under "Try the API" work, with `/dpop-code` as the prefix.

- The key is made at login (Salesforce wants its thumbprint as `dpop_jkt` on the authorize request) and is kept in the server-side session with `state` and the PKCE verifier, never in a cookie or URL.
- Salesforce rotates the refresh token on every refresh. `DPoPRefreshCoordinator` saves the new one before the new access token is used. The store in this example keeps the credential in the HTTP session and is for demonstration only; encrypt and persist yours.
- If the refresh token stops working (expired, revoked or replayed: Salesforce does not say which) the user has to log in again.

### Log in with DPoP through Spring Security (`/dpop-spring-code/**`)
Click **Log in** on the "DPoP login with Spring Security" card (or open `/oauth2/authorization/salesforce-dpop-code`); then use `/dpop-spring-code` as the prefix.

- It is `oauth2Client`, not `oauth2Login`: `oauth2Login` calls Salesforce's userinfo with a plain Bearer header, which a DPoP-bound token refuses. The header's name and photo come from a signed API call.
- Spring's refresh request does not say which user it is for, so the key is found by refresh token (`DPoPTokenBindings`, in memory here). Spring takes one token response client per grant, so `DPoPSpringLoginConfig` routes the DPoP registration to the library's clients and every other registration to Spring's.
- Spring saves the refreshed client after the refresh returns, so a crash in between can lose the rotated refresh token. The native flow above saves first.

## Endpoints
Use the prefix of the flow you logged in with: `/spring-salesforce`, `/spring-security`, `/dpop-code` or `/dpop-spring-code`. All return JSON.

| Path | Library feature |
|---|---|
| `/me` | `userOperations().getSalesforceUserDetails()` |
| `/profile` | `chatterOperations().getUserProfile()` |
| `/versions` | `apiOperations()` versions |
| `/sobjects`, `/sobjects/{name}` | `sObjectsOperations()` list and describe |
| `/query?soql=` | `queryOperations().query()` (first page) |
| `/query/all-pages?soql=` | `queryOperations().nextPage()` paging (capped at 5 pages) |
| `/search?q=` | `searchOperations()` SOSL, with input escaped |
| `/recent` | `recentOperations()` |
| `/limits` | `limitsOperations()` |
| `/communities` | `connectOperations()` (404 if Digital Experiences are off) |
| `/apex` | `customApiOperations()`; set `quickstart.apex-path` (e.g. `/MyService/ping`) |
| `POST /demo/account-lifecycle` | `sObjectsOperations()` create, update, read, delete |

The write demo is off by default. Enable it with `quickstart.enable-writes=true` (or `QUICKSTART_ENABLE_WRITES=true`) **only for an org where creating and deleting a test Account is acceptable**. The app does not check what kind of org it is (Developer Edition, sandbox, production, ...); that judgment is yours. POSTs need the CSRF token; the landing page's button handles that.

## Canvas app (`/canvas`)
A third way in: Salesforce calls the app. When a Canvas component loads on a Salesforce page, Salesforce POSTs a `signed_request` to the app's Canvas URL. `/canvas` verifies the signature with `SalesforceCanvasServiceProvider` and shows the user, organization, application, environment, record and links from the request. It needs spring-salesforce 3.0.1 or later.

### What to create in Salesforce
Four things, in this order. The names below are the ones this quickstart uses; keep them consistent wherever they appear.

**1. A Connected App with Canvas enabled** (Setup, App Manager, New Connected App)
- Fill in the basic information, and under **API (Enable OAuth Settings)** choose the scopes. They decide what the token in the signed request may do: `api` is enough for the Lightning record lookup below. Salesforce requires a **Callback URL**, but Signed Request never calls it, so any URL in a valid format will do (for example `https://localhost/callback`).
- Under **Canvas App Settings**, tick *Force.com Canvas* and set:
  - **Canvas App URL**: `http://localhost:8080/canvas` for local testing (Salesforce allows `http` for localhost only). Any other host must use `https`, for example a deployed copy or a tunnel such as ngrok.
  - **Access Method**: *Signed Request (POST)*.
  - **Locations**: tick *Lightning Component* and *Visualforce Page* (add others, such as Chatter Tab, if you use them).
- Save. The **API Name** (here `Spring_Salesforce_Quickstart`) is what the component and the Visualforce page refer to. The **Consumer Secret** is what signs each request, so it is the value for `CANVAS_CONSUMER_SECRET`.

**2. Access for your users** (Setup, Manage Connected Apps, the app, Edit Policies)
Set **Permitted Users** to *Admin approved users are pre-authorized*, then assign the app to a profile or permission set that includes your users. Without this, users are asked to approve the app, or it does not load.

**3. A way to show it on a record page**: either or both of the following.

*Lightning component* (Developer Console or VS Code, Aura bundle). `force:canvasApp` is an Aura component, so the wrapper is Aura. The controller passes the record's id and object name to the Canvas app as parameters:

```xml
<!-- SpringSalesforceCanvas.cmp -->
<aura:component implements="flexipage:availableForRecordHome,force:hasRecordId,force:hasSObjectName,forceCommunity:availableForAllPageTypes">
    <aura:attribute name="canvasParameters" type="string" access="global"/>
    <aura:handler name="init" value="{!this}" action="{!c.doInit}"/>
    <force:canvasApp developerName="Spring_Salesforce_Quickstart" height="450px" width="1300px" parameters="{!v.canvasParameters}"/>
</aura:component>
```

```javascript
// SpringSalesforceCanvasController.js
({
    doInit : function(cmp, evt, helper) {
        var recordId = cmp.get("v.recordId");
        var sObjectName = cmp.get("v.sObjectName");
        cmp.set("v.canvasParameters", JSON.stringify({
            recordId: recordId,
            type: sObjectName
        }));
    }
})
```

- `force:hasRecordId` and `force:hasSObjectName` give the component the record's id and object name; `flexipage:availableForRecordHome` lets you drop it on a record page.
- `developerName` is the Connected App's API Name.
- The parameters must be a JSON **string**, and the names `recordId` and `type` are the ones this quickstart reads from `environment.parameters`.

*Visualforce page* (Setup, Visualforce Pages, New):

```xml
<apex:page docType="html-5.0" standardController="Account">
     <apex:canvasApp id="AlfCanvas3" applicationName="Spring_Salesforce_Quickstart" width="100%" height="450px" scrolling="auto"/>
</apex:page>
```

- `standardController="Account"` is what makes the page available on Account records. Use another object to show it on that object.
- `applicationName` is the Connected App's name (here its API Name).

**4. Place it on the record page**
- *Lightning component*: open an Account record, choose Setup (gear), **Edit Page**, drag your component (here *SpringSalesforceCanvas*) from the Custom list onto the page, then **Save** and **Activate**.
- *Visualforce page*: tick **Available for Lightning Experience, Experience Builder, and the mobile app** on the page's definition, then in Lightning App Builder drag the **Visualforce** component onto the page and choose the page. In Salesforce Classic, use the page layout editor's **Visualforce Pages** section instead.

### What the app receives
Where the component is shown changes what the signed request carries:

| | Visualforce page | Lightning component |
|---|---|---|
| `displayLocation` | `Visualforce` | `Aura` |
| Record in the request (`environment.record`) | the full record, every field the user can see | empty (`{}`) |
| `environment.parameters` | empty | whatever the component passed (`recordId`, `type`) |
| How `/canvas` gets the record | shows it as sent | reads it with `getApi()`, using `recordId` and `type` |

### Try it
1. Start the app with the Canvas app's consumer secret, which is not necessarily the same as `SF_CLIENT_SECRET`:
   ```bash
   export CANVAS_CONSUMER_SECRET=<canvas app consumer secret>
   mvn spring-boot:run
   ```
2. Open an Account record page that has the component or the Visualforce page. The Canvas section shows the verified request. Opening `/canvas` directly in a browser only explains how it is meant to be used, since only Salesforce can supply a valid POST.

If it does not work:

| Symptom | Likely cause |
|---|---|
| The component area stays blank | The Canvas App URL is not reachable from your browser, or is `http` on a host other than localhost |
| "App not authorized" or an approval prompt | The user's profile or permission set is not assigned to the Connected App |
| The page says the request could not be verified (403) | `CANVAS_CONSUMER_SECRET` is not the consumer secret of this Connected App |
| The page says Canvas is not configured (503) | `CANVAS_CONSUMER_SECRET` is not set |
| Lightning shows "Could not read the record" | The Connected App's scopes do not include `api`, or the user cannot read that object |

To compare what Salesforce sent with what the page shows, turn on debug logging for the controller and each verified request is logged as formatted JSON, with the OAuth and refresh tokens replaced by `[redacted]`:
```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--logging.level.org.springframework.social.salesforce.quickstart.CanvasController=DEBUG
```
(or uncomment the matching line in `application.properties`). It contains names and email addresses, so leave it off outside debugging.

The page never shows the OAuth or refresh tokens, and escapes every value it displays. `/canvas` has its own security rules, because Salesforce sends no CSRF token and shows the page in an iframe: CSRF is off for that path only, and a `frame-ancestors` policy for Salesforce's domains replaces `X-Frame-Options: DENY`. The rest of the app keeps the strict defaults. See **Show Java** on the home page for the code.

## Show Java
Every example, the two logins, the Canvas app and the logout have a **Show Java** button. It opens an explanation, some things to watch for, and the Java behind the example, with a Copy button and a link to the Salesforce docs.

The code is not copied into the page. [SourceSnippets](src/main/java/org/springframework/social/salesforce/quickstart/SourceSnippets.java) reads it from this project's own source by method name, so what you see is what runs. The text lives in [ExampleCatalog](src/main/java/org/springframework/social/salesforce/quickstart/ExampleCatalog.java); a test fails if a method it names is renamed or removed. To add an example, add a method to `SalesforceExamples`, an entry to the catalog, and a button with a matching `data-ex` in `index.html`.

## Things this quickstart gets right (and you should copy)
- **Per-user state.** Tokens live in the user's session, never in a controller field. Controllers are shared by all requests.
- **Pass the instance URL.** Use `provider.getApi(accessToken, instanceUrl)`. The one-argument `getApi(token)` falls back to the last instance URL the OAuth client saw, which is shared across users. In the Spring Security flow the instance URL is read from the userinfo `urls.rest` value.
- **Verify `state`** and use **PKCE** on the OAuth callback (flow 1).
- **Refresh on expiry.** Flow 1 catches `InvalidAuthorizationException`, calls `refreshAccess`, and retries once.
- **Never return tokens** in a response or log them.
- **Revoke on logout.** Both logouts call `revokeToken` (the refresh token, which also revokes its access tokens) before ending the session. A failed revoke is logged and ignored so it can't block the logout.
- **Handle the exception hierarchy** in one place: [ApiExceptionHandler](src/main/java/org/springframework/social/salesforce/quickstart/ApiExceptionHandler.java).
- **Least privilege scopes** (`api refresh_token`, not `full`).

## Tests
`mvn test` runs without a Salesforce org: unit tests against a mocked `Salesforce`, and web tests that boot the app with dummy credentials.
