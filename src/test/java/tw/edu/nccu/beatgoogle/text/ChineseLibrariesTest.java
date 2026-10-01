package tw.edu.nccu.beatgoogle.text;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.houbb.opencc4j.util.ZhConverterUtil;
import com.github.houbb.opencc4j.util.ZhTwConverterUtil;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

/** Checks that the libraries behave the way PLAN.md §2.2 relies on. */
class ChineseLibrariesTest {

    @Test
    void openccConvertsSimplifiedToTraditional() {
        assertThat(ZhConverterUtil.toTraditional("机器学习")).isEqualTo("機器學習");
        assertThat(ZhConverterUtil.toTraditional("機器學習")).isEqualTo("機器學習");
    }

    @Test
    void openccTaiwanVariant() {
        assertThat(ZhTwConverterUtil.toTraditional("机器学习")).isEqualTo("機器學習");
    }

    @Test
    void jsoupDecodesBig5FromMetaCharset() throws IOException {
        String html = "<html><head><meta charset=\"big5\"><title>台灣大學資訊系</title></head>"
                + "<body><p>資料結構</p></body></html>";
        byte[] bytes = html.getBytes(Charset.forName("MS950"));
        Document doc = Jsoup.parse(new ByteArrayInputStream(bytes), null, "https://example.tw/");
        assertThat(doc.title()).isEqualTo("台灣大學資訊系");
        assertThat(doc.body().text()).isEqualTo("資料結構");
    }
}
