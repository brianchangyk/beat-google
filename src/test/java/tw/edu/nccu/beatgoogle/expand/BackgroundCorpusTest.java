package tw.edu.nccu.beatgoogle.expand;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

class BackgroundCorpusTest {

    @TempDir
    Path dir;

    private static final List<String> PAGES = List.of("我們使用工具 毛利", "我們使用電腦", "我們使用手機", "binary tree and tree");

    @Test
    void documentFrequencyOfTermsInAtLeastTwoPages() {
        BackgroundCorpus background = BackgroundCorpus.build(PAGES);
        assertThat(background.pages()).isEqualTo(4);
        assertThat(background.pagesContaining("我們")).isEqualTo(3);
        assertThat(background.pagesContaining("使用")).isEqualTo(3);
        assertThat(background.pagesContaining("毛利")).isZero();  // only 1 page: not stored, counts as rare
        assertThat(background.pagesContaining("tree")).isZero();  // counted once per page, 1 page
    }

    @Test
    void rareTermsGetAHigherWeight() {
        BackgroundCorpus background = BackgroundCorpus.build(PAGES);
        assertThat(background.idf("毛利")).isGreaterThan(background.idf("使用"));
        assertThat(BackgroundCorpus.empty().idf("anything")).isEqualTo(1.0); // no background: no effect
    }

    @Test
    void saveAndLoad() throws IOException {
        BackgroundCorpus background = BackgroundCorpus.build(PAGES);
        Path file = dir.resolve("background-terms.json");
        background.save(file);
        assertThat(Files.readString(file)).contains("我們"); // readable UTF-8
        try (InputStream in = Files.newInputStream(file)) {
            BackgroundCorpus loaded = BackgroundCorpus.load(in);
            assertThat(loaded.pages()).isEqualTo(4);
            assertThat(loaded.pagesContaining("使用")).isEqualTo(3);
        }
    }

    @Test
    void buildFromThePageCacheNormalizesText() throws IOException {
        Path pages = dir.resolve("pages");
        Files.createDirectories(pages);
        Files.writeString(pages.resolve("a.json"),
                "{\"url\":\"https://a.tw/\",\"status\":200,\"title\":\"机器学习\",\"body\":\"内容\",\"links\":[]}");
        Files.writeString(pages.resolve("b.json"),
                "{\"url\":\"https://b.tw/\",\"status\":200,\"title\":\"機器學習\",\"body\":\"內容\",\"links\":[]}");
        Files.writeString(pages.resolve("c.json"),
                "{\"url\":\"https://c.tw/\",\"status\":404,\"title\":\"\",\"body\":\"\",\"links\":[],\"error\":\"HTTP 404\"}");
        Files.writeString(pages.resolve("broken.json"), "{oops");
        BackgroundCorpus background = BackgroundCorpus.fromPageCache(pages, new TextNormalizer());
        assertThat(background.pages()).isEqualTo(2);                   // the failed and broken files are skipped
        assertThat(background.pagesContaining("機器學習")).isEqualTo(2); // Simplified and Traditional counted together
    }

    @Test
    void bundledBackgroundLoads() {
        BackgroundCorpus background = BackgroundCorpus.bundled();
        assertThat(background.pages()).isGreaterThan(0);
    }
}
