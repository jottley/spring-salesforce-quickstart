# spring-salesforce-quickstart

A runnable Spring Boot app that shows how to use **[Spring Salesforce](https://github.com/jottley/spring-salesforce)** to log in to Salesforce and call its REST API. It has one small example per library feature, and a **Show Java** button next to each that explains the code behind it.

- Library: [github.com/jottley/spring-salesforce](https://github.com/jottley/spring-salesforce) (its README covers every operation, the OAuth client and the exceptions)
- This project: [github.com/jottley/spring-salesforce-quickstart](https://github.com/jottley/spring-salesforce-quickstart)

It demonstrates **both** supported ways to connect:

| | Flow 1: Spring Salesforce only | Flow 2: Spring Security |
|---|---|---|
| Login | `SalesforceOAuth2Client` (library) | `oauth2Login` (Spring Security) |
| Token storage and refresh | You (shown: HTTP session, refresh on 401) | Spring Security |
| Start at | `/spring-salesforce/login` | `/spring-security/me` |
| Needs `spring-boot-starter-oauth2-client` | No | Yes |

Both flows expose the same endpoints under their prefix, backed by one shared class ([SalesforceExamples](src/main/java/org/springframework/social/salesforce/quickstart/SalesforceExamples.java)).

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

## 2. Configure and run
Credentials come from environment variables, never from source control:

| Variable | Meaning | Default |
|---|---|---|
| `SF_CLIENT_ID` | Consumer key | none (required) |
| `SF_CLIENT_SECRET` | Consumer secret | none (required) |
| `SF_LOGIN_URL` | Login host | `https://login.salesforce.com` |
| `QUICKSTART_ENABLE_WRITES` | Turns on the write demo (creates and deletes a test Account) | `false` |

```bash
export SF_CLIENT_ID=<consumer key>
export SF_CLIENT_SECRET=<consumer secret>
export SF_LOGIN_URL=https://mydomain.my.salesforce.com   # optional, see below
mvn spring-boot:run
# or: java -jar target/spring-salesforce-quickstart-*.jar
```

**Login host:** set `SF_LOGIN_URL` to your My Domain if Salesforce answers `invalid_client_id`, which new External Client Apps often do on the generic host. Sandboxes use `https://test.salesforce.com`.

**PKCE:** Flow 1 uses the library's `Pkce` helper and keeps the verifier in the session. Flow 2 enables Spring Security's PKCE customizer.

## 3. Use it
1. Open <http://localhost:8080>. The box at the top shows the configuration the app is using (login host, whether the client ID is set, callback URLs, scopes) and links to this README.
2. Click **Log in** under flow 1 or flow 2 and approve access in Salesforce. You return to the home page, and the header shows your name with a **Log out** button on the right.
3. Pick the flow's prefix in the dropdown (it is chosen for you after login) and click any path in the **Examples** table. The JSON response appears below the table.
4. Click **Show Java** on any row, on the login sections or on the logout row to see the explanation and the real code.
5. Log out with the header button. The tokens are revoked at Salesforce and the session ends.

If something fails, the response box shows the status code. `401` means you are not logged in for that flow; the other library errors map to `403`, `404`, `429` and so on ([ApiExceptionHandler](src/main/java/org/springframework/social/salesforce/quickstart/ApiExceptionHandler.java)).

## Endpoints
Use `/spring-salesforce` or `/spring-security` as the prefix. All return JSON.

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

## Show Java
Every example, the two logins and the logout have a **Show Java** button. It opens an explanation, some things to watch for, and the Java behind the example, with a Copy button and a link to the Salesforce docs.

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

## Server-to-server (client credentials)
No user is involved, so there is no login flow in this app. See the [Spring Salesforce README](https://github.com/jottley/spring-salesforce#client-credentials-flow) for the `clientCredentialsAccess` setup.

## Tests
`mvn test` runs without a Salesforce org: unit tests against a mocked `Salesforce`, and web tests that boot the app with dummy credentials.
