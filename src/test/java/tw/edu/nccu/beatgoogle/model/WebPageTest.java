package tw.edu.nccu.beatgoogle.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WebPageTest {

    @Test
    void failedPageHasErrorAndNoContent() {
        WebPage page = WebPage.failed("https://dead.example/", "HTTP 404");
        assertThat(page.isOk()).isFalse();
        assertThat(page.error()).isEqualTo("HTTP 404");
        assertThat(page.title()).isEmpty();
        assertThat(page.body()).isEmpty();
        assertThat(page.links()).isEmpty();
    }

    @Test
    void okPage() {
        WebPage page = new WebPage("https://a.tw/", "https://a.tw/", 200, "標題", "內文",
                List.of(new Link("https://a.tw/b", "b")), null);
        assertThat(page.isOk()).isTrue();
    }

    @Test
    void linksAreCopiedAndUnmodifiable() {
        List<Link> links = new ArrayList<>(List.of(new Link("https://a.tw/b", "b")));
        WebPage page = new WebPage("https://a.tw/", null, 200, "", "", links, null);
        links.add(new Link("https://a.tw/c", "c"));
        assertThat(page.links()).containsExactly(new Link("https://a.tw/b", "b"));
        assertThatThrownBy(() -> page.links().add(new Link("x", "")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void linkTextIsNeverNull() {
        assertThat(new Link("https://a.tw/", null).text()).isEmpty();
    }

    @Test
    void nullTextBecomesEmpty() {
        WebPage page = new WebPage("https://a.tw/", null, 200, null, null, null, null);
        assertThat(page.title()).isEmpty();
        assertThat(page.body()).isEmpty();
        assertThat(page.links()).isEmpty();
    }
}
