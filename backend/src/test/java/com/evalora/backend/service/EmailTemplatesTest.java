package com.evalora.backend.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTemplatesTest {

    @Test
    void escapesHtmlTagsQuotesAmpersandsAndApostrophesInOrganizationName() {
        String malicious = "  Acme & <script>alert(\"xss\")</script> 'Corp'  ";

        String html = EmailTemplates.hrVerificationHtml(
                "Jane Doe",
                "https://evalora.example/hr/register/verify?token=abc",
                "jane@acme.example",
                malicious);

        assertThat(html)
                .doesNotContain("<script>")
                .doesNotContain("</script>")
                .doesNotContain("alert(\"xss\")")
                .contains("Acme &amp; &lt;script&gt;alert(&quot;xss&quot;)&lt;/script&gt; &#39;Corp&#39;");
    }

    @Test
    void truncatesBeforeEscapingOrganizationNameSoEntitiesAreNeverCorrupted() {
        // 149 'a' chars followed by '<' (index 149) and '>' (index 150)
        String longOrg = "a".repeat(149) + "<>ignored";

        String html = EmailTemplates.hrVerificationHtml(
                "Jane",
                "https://evalora.example/hr/register/verify?token=abc",
                "jane@acme.example",
                longOrg);

        assertThat(html)
                .contains("a".repeat(149) + "&lt;")
                .doesNotContain("&gt;")
                .doesNotContain("ignored")
                .doesNotContain("&l;");
    }

    @Test
    void escapesDynamicPlaceholdersAcrossAllHtmlTemplates() {
        String name = "<b>O'Reilly & Co</b>";
        String email = "\"user\"@example.com";
        String url = "https://evalora.example/path?a=1&b=2";

        String activation = EmailTemplates.activationHtml(name, url, email);
        assertThat(activation)
                .doesNotContain("<b>O'Reilly")
                .contains("&lt;b&gt;O&#39;Reilly &amp; Co&lt;/b&gt;")
                .contains("&quot;user&quot;@example.com")
                .contains("https://evalora.example/path?a=1&amp;b=2");

        String otp = EmailTemplates.otpHtml(name, "123<456>");
        assertThat(otp)
                .doesNotContain("<b>O'Reilly")
                .contains("&lt;b&gt;O&#39;Reilly &amp; Co&lt;/b&gt;")
                .contains("123&lt;456&gt;");

        String approved = EmailTemplates.hrRegistrationApprovedHtml(name, url, email);
        assertThat(approved)
                .doesNotContain("<b>O'Reilly")
                .contains("&lt;b&gt;O&#39;Reilly &amp; Co&lt;/b&gt;")
                .contains("&quot;user&quot;@example.com")
                .contains("https://evalora.example/path?a=1&amp;b=2");
    }

    @Test
    void omitsOrganizationClauseWhenBlankOrNull() {
        String html = EmailTemplates.hrVerificationHtml(
                "Jane",
                "https://evalora.example/hr/register/verify?token=abc",
                "jane@acme.example",
                "   ");

        assertThat(html).contains("Evalora HR account for this email address.");
    }
}
