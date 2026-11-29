package org.springframework.social.salesforce.quickstart;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.salesforce.canvas.CanvasApplicationContext;
import org.springframework.salesforce.canvas.CanvasClient;
import org.springframework.salesforce.canvas.CanvasContext;
import org.springframework.salesforce.canvas.CanvasEnvironmentContext;
import org.springframework.salesforce.canvas.CanvasLinkContext;
import org.springframework.salesforce.canvas.CanvasOrganizationContext;
import org.springframework.salesforce.canvas.CanvasRequest;
import org.springframework.salesforce.canvas.CanvasUserContext;
import org.springframework.web.util.HtmlUtils;

/**
 * Builds the HTML shown inside the Canvas iframe. Every value is HTML-escaped: the signature proves
 * the request came from Salesforce, not that the text in it (a user's name, a record's fields) is
 * safe to put in a page. The OAuth and refresh tokens are never displayed.
 */
final class CanvasPage {

    private CanvasPage() {}

    static String render(CanvasRequest request, CanvasRecords.Found record) {
        CanvasContext context = request.canvasContext();
        StringBuilder body = new StringBuilder();

        UserBlock.append(body, context == null ? null : context.userContext());
        if (context != null) {
            section(body, "Organization", organization(context.orgContext()));
            section(body, "Application", application(context.applicationContext()));
            section(body, "Environment", environment(context.envContext()));
            recordSection(body, record);
            section(body, "Links", links(context.linkContext()));
        }
        section(body, "Client", client(request.client()));
        section(body, "Signed request", signedRequest(request));
        return page("Canvas request verified", "The signature checked out, so this came from Salesforce.", body.toString());
    }

    /** A page with a heading and one paragraph, for errors and instructions. */
    static String problem(String title, String message) {
        return page(title, message, "");
    }

    // ---- what each part of the request shows -------------------------------------------------

    private static Map<String, Object> organization(CanvasOrganizationContext o) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (o != null) {
            m.put("Name", o.name());
            m.put("Organization ID", o.organizationId());
            m.put("Multicurrency", o.multicurrencyEnabled());
            m.put("Currency", o.currencyIsoCode());
            m.put("Namespace prefix", o.namespacePrefix());
        }
        return m;
    }

    private static Map<String, Object> application(CanvasApplicationContext a) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (a != null) {
            m.put("Name", a.name());
            m.put("Developer name", a.developerName());
            m.put("Version", a.version());
            m.put("Namespace", a.namespace());
            m.put("Authentication", a.authType());
            m.put("SAML initiation", a.samlInitiationMethod());
            m.put("Installed personal app", a.isInstalledPersonalApp());
            m.put("Canvas URL", a.canvasUrl());
            m.put("Options", a.options().isEmpty() ? null : String.join(", ", a.options()));
            m.put("Application ID", a.applicationId());
            m.put("Reference ID", a.referenceId());
        }
        return m;
    }

    private static Map<String, Object> environment(CanvasEnvironmentContext e) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (e != null) {
            m.put("Display location", e.displayLocation());
            m.put("Sub-location", e.sublocation());
            m.put("Referer", e.referer());
            m.put("Location URL", e.locationUrl());
            m.put("UI theme", e.uiTheme());
            if (e.version() != null) {
                m.put("API version", e.version().api());
                m.put("Release", e.version().season());
            }
            if (e.dimensions() != null) {
                m.put("Size", e.dimensions().width() + " x " + e.dimensions().height());
                m.put("Maximum size", e.dimensions().maxWidth() + " x " + e.dimensions().maxHeight());
            }
            e.parameters().forEach((k, v) -> m.put("Parameter: " + k, v));
        }
        return m;
    }

    /** The record the component sits on: every property, as Salesforce provided it. */
    private static void recordSection(StringBuilder body, CanvasRecords.Found record) {
        if (record == null) {
            return;
        }
        body.append("<section><h2>Record</h2><p class=\"note\">").append(esc(record.source())).append("</p>");
        if (record.note() != null) {
            body.append("<p class=\"warn\">").append(esc(record.note())).append("</p>");
        }
        Map<String, Object> rows = new LinkedHashMap<>();
        record.fields().forEach((k, v) -> rows.put(k, v == null ? "(null)" : v));
        table(body, rows);
        body.append("</section>");
    }

    private static Map<String, Object> links(CanvasLinkContext l) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (l != null) {
            m.put("Login URL", l.loginUrl());
            m.put("REST", l.restUrl());
            m.put("sObjects", l.sobjectUrl());
            m.put("Query", l.queryUrl());
            m.put("Search", l.searchUrl());
            m.put("Recent items", l.recentItemsUrl());
            m.put("User profile", l.userProfileUrl());
            m.put("Enterprise SOAP", l.enterpriseUrl());
            m.put("Partner SOAP", l.partnerUrl());
            m.put("Metadata SOAP", l.metadataUrl());
            m.put("Chatter feeds", l.chatterFeedsUrl());
        }
        return m;
    }

    private static Map<String, Object> client(CanvasClient c) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (c != null) {
            m.put("Instance URL", c.instanceUrl());
            m.put("Target origin", c.targetOrigin());
            m.put("Instance ID", c.instanceId());
            m.put("OAuth token", c.oauthToken() == null ? "not sent" : "received (hidden)");
            m.put("Refresh token", c.refreshToken() == null ? "not sent" : "received (hidden)");
        }
        return m;
    }

    private static Map<String, Object> signedRequest(CanvasRequest r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Algorithm", r.algorithm() == null ? "HMACSHA256 (default)" : r.algorithm());
        m.put("User ID", r.userId());
        if (r.issuedAt() != null) {
            // Shown as sent. Salesforce documents it as for internal use only, so do not rely on it
            m.put("Issued at (internal use only)", r.issuedAt());
        }
        return m;
    }

    /** The signed-in user: photo, name and details. */
    private static final class UserBlock {
        static void append(StringBuilder body, CanvasUserContext u) {
            if (u == null) {
                return;
            }
            String photo = u.profileThumbnailUrl() != null ? u.profileThumbnailUrl() : u.profilePhotoUrl();
            body.append("<section><h2>User</h2><div class=\"who\">");
            if (photo != null && photo.startsWith("https://")) {
                body.append("<img src=\"").append(esc(photo)).append("\" alt=\"\" onerror=\"this.remove()\">");
            }
            body.append("<strong>").append(esc(u.fullName())).append("</strong></div>");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("User name", u.userName());
            m.put("Email", u.email());
            m.put("User ID", u.userId());
            m.put("User type", u.userType());
            m.put("Profile ID", u.profileId());
            m.put("Role ID", u.roleId());
            m.put("Locale", u.locale());
            m.put("Language", u.language());
            m.put("Time zone", u.timeZone());
            m.put("Currency", u.currencyISOCode());
            m.put("Accessibility mode", u.accessibilityModeEnabled());
            m.put("Default network", u.isDefaultNetwork());
            m.put("Network ID", u.networkId());
            m.put("Site URL", u.siteUrl());
            m.put("Site URL prefix", u.siteUrlPrefix());
            table(body, m);
            body.append("</section>");
        }
    }

    // ---- HTML helpers -----------------------------------------------------------------------

    private static void section(StringBuilder body, String title, Map<String, Object> rows) {
        if (rows.values().stream().allMatch(v -> v == null)) {
            return;
        }
        body.append("<section><h2>").append(esc(title)).append("</h2>");
        table(body, rows);
        body.append("</section>");
    }

    /** A row per value. A top-level null is left out; nested objects and lists become several rows. */
    private static void table(StringBuilder body, Map<String, Object> rows) {
        Map<String, Object> flat = new LinkedHashMap<>();
        rows.forEach((k, v) -> {
            if (v != null) {
                flatten(k, v, 0, flat);
            }
        });
        body.append("<table>");
        flat.forEach((k, v) ->
                body.append("<tr><th>").append(esc(k)).append("</th><td>").append(esc(String.valueOf(v))).append("</td></tr>"));
        body.append("</table>");
    }

    private static final int MAX_DEPTH = 6;

    /**
     * Turns a JSON object or list into one row per leaf, named by its path: {@code BillingAddress.city},
     * {@code attributes.type}, {@code Tags[0]}. Salesforce's own nulls inside an object show as
     * {@code (null)} so nothing it sent is hidden.
     */
    private static void flatten(String path, Object value, int depth, Map<String, Object> out) {
        if (value == null) {
            out.put(path, "(null)");
        } else if (value instanceof Map<?, ?> map && depth < MAX_DEPTH) {
            if (map.isEmpty()) {
                out.put(path, "(empty)");
            }
            map.forEach((k, v) -> flatten(path + "." + k, v, depth + 1, out));
        } else if (value instanceof java.util.List<?> list && depth < MAX_DEPTH) {
            if (list.isEmpty()) {
                out.put(path, "(empty)");
            }
            for (int i = 0; i < list.size(); i++) {
                flatten(path + "[" + i + "]", list.get(i), depth + 1, out);
            }
        } else {
            out.put(path, value);
        }
    }

    private static String esc(String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text);
    }

    private static String page(String title, String subtitle, String body) {
        return """
                <!doctype html>
                <html lang="en"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                <style>
                  body { font: 14px/1.45 system-ui, sans-serif; margin: 0; padding: .75rem 1rem; color: #1b1f24; background: #fff; }
                  h1 { font-size: 1.15rem; margin: 0; }
                  .sub { margin: .1rem 0 .8rem; opacity: .8; }
                  section { border: 1px solid #d8dee4; border-radius: 8px; padding: .4rem .9rem .6rem; margin-bottom: .7rem; }
                  h2 { margin: .2rem 0 .3rem; font-size: .8rem; text-transform: uppercase; letter-spacing: .05em; opacity: .7; }
                  .note { margin: 0 0 .3rem; opacity: .75; font-style: italic; }
                  .warn { margin: 0 0 .3rem; color: #b3261e; font-weight: 600; }
                  .who { display: flex; align-items: center; gap: .6rem; margin-bottom: .3rem; }
                  .who img { width: 40px; height: 40px; border-radius: 50%%; object-fit: cover; }
                  table { border-collapse: collapse; width: 100%%; }
                  th, td { text-align: left; padding: .15rem .5rem .15rem 0; vertical-align: top; }
                  th { white-space: nowrap; width: 1%%; font-weight: 600; padding-right: 1rem; }
                  td { overflow-wrap: anywhere; }
                  @media (prefers-color-scheme: dark) { body { background: #14181d; color: #e6edf3; } section { border-color: #30363d; } }
                </style></head>
                <body><h1>%s</h1><p class="sub">%s</p>%s</body></html>
                """.formatted(esc(title), esc(title), esc(subtitle), body);
    }
}
