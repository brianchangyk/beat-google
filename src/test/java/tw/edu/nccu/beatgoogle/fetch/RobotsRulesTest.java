package tw.edu.nccu.beatgoogle.fetch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RobotsRulesTest {

    private static final String AGENT = "BeatGoogleBot";

    @Test
    void disallowedPrefix() {
        RobotsRules rules = RobotsRules.parse("User-agent: *\nDisallow: /private\n", AGENT);
        assertThat(rules.isAllowed("/private/x")).isFalse();
        assertThat(rules.isAllowed("/private")).isFalse();
        assertThat(rules.isAllowed("/public")).isTrue();
        assertThat(rules.isAllowed("/")).isTrue();
    }

    @Test
    void ourOwnGroupWinsOverStar() {
        String text = "User-agent: BeatGoogleBot\nDisallow: /\n\nUser-agent: *\nDisallow:\n";
        assertThat(RobotsRules.parse(text, AGENT).isAllowed("/a")).isFalse();
        assertThat(RobotsRules.parse(text, "OtherBot").isAllowed("/a")).isTrue();
    }

    @Test
    void emptyDisallowAllowsEverything() {
        assertThat(RobotsRules.parse("User-agent: *\nDisallow:\n", AGENT).isAllowed("/x")).isTrue();
    }

    @Test
    void longestMatchWinsBetweenAllowAndDisallow() {
        RobotsRules rules = RobotsRules.parse("User-agent: *\nDisallow: /a\nAllow: /a/b\n", AGENT);
        assertThat(rules.isAllowed("/a/b/c")).isTrue();
        assertThat(rules.isAllowed("/a/c")).isFalse();
    }

    @Test
    void commentsCaseAndSharedGroups() {
        String text = "# comment\nUSER-AGENT: foo\nuser-agent: *   # everyone\nDISALLOW: /tmp # no\n";
        RobotsRules rules = RobotsRules.parse(text, AGENT);
        assertThat(rules.isAllowed("/tmp/1")).isFalse();
        assertThat(rules.isAllowed("/ok")).isTrue();
    }

    @Test
    void groupForOtherAgentsDoesNotApply() {
        RobotsRules rules = RobotsRules.parse("User-agent: Googlebot\nDisallow: /\n", AGENT);
        assertThat(rules.isAllowed("/anything")).isTrue();
    }

    @Test
    void allowAllAndDisallowAll() {
        assertThat(RobotsRules.allowAll().isAllowed("/x")).isTrue();
        assertThat(RobotsRules.disallowAll().isAllowed("/x")).isFalse();
    }
}
