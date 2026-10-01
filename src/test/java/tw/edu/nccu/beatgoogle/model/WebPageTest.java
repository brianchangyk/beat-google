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
                List.of("https://a.tw/b"), null);
        assertThat(page.isOk()).isTrue();
    }

    @Test
    void linksAreCopiedAndUnmodifiable() {
        List<String> links = new ArrayList<>(List.of("https://a.tw/b"));
        WebPage page = new WebPage("https://a.tw/", null, 200, "", "", links, null);
        links.add("https://a.tw/c");
        assertThat(page.links()).containsExactly("https://a.tw/b");
        assertThatThrownBy(() -> page.links().add("x"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void nullTextBecomesEmpty() {
        WebPage page = new WebPage("https://a.tw/", null, 200, null, null, null, null);
        assertThat(page.title()).isEmpty();
        assertThat(page.body()).isEmpty();
        assertThat(page.links()).isEmpty();
    }
}
