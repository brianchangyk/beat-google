package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URISyntaxException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import tw.edu.nccu.beatgoogle.model.SearchHit;
import tw.edu.nccu.beatgoogle.text.QueryParser;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class FileSearchProviderTest {

    private final QueryParser parser = new QueryParser(new TextNormalizer());

    private FileSearchProvider provider() throws URISyntaxException {
        Path dir = Path.of(getClass().getResource("/fixtures/saved").toURI());
        return new FileSearchProvider(dir, parser);
    }

    @Test
    void findsSavedResultsByEquivalentQuery() throws Exception {
        assertThat(provider().search("代理 机器学习", SearchLocale.ZH_TW).hits())
                .extracting(SearchHit::url).containsExactly("https://a.tw/", "https://b.tw/");
        assertThat(provider().search("AI Agent", SearchLocale.EN).hits()).hasSize(1);
    }

    @Test
    void unknownQueryIsAnError() {
        assertThatThrownBy(() -> provider().search("unknown", SearchLocale.EN))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("no saved results");
    }

    @Test
    void name() throws Exception {
        assertThat(provider().name()).isEqualTo("file");
    }
}
