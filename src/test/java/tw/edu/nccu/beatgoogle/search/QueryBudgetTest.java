package tw.edu.nccu.beatgoogle.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class QueryBudgetTest {

    @TempDir
    Path dir;

    private static Clock at(String instant) {
        return Clock.fixed(Instant.parse(instant), ZoneId.of("Asia/Taipei"));
    }

    private QueryBudget budget(Clock clock) {
        return new QueryBudget(dir.resolve("budget.json"), 5, 2, clock); // 5 per month, last 2 for the demo
    }

    @Test
    void developmentStopsBeforeTheDemoReserve() {
        QueryBudget budget = budget(at("2026-10-01T00:00:00Z"));
        for (int i = 0; i < 3; i++) {
            budget.acquire(Purpose.DEVELOPMENT);
        }
        assertThat(budget.remaining(Purpose.DEVELOPMENT)).isZero();
        assertThatThrownBy(() -> budget.acquire(Purpose.DEVELOPMENT))
                .isInstanceOf(SearchException.class)
                .hasMessageContaining("demo")
                .extracting(e -> ((SearchException) e).kind()).isEqualTo(SearchException.Kind.BUDGET);
        assertThat(budget.used()).isEqualTo(3);
    }

    @Test
    void demoMayUseTheReserveUpToTheMonthlyLimit() {
        QueryBudget budget = budget(at("2026-10-01T00:00:00Z"));
        for (int i = 0; i < 5; i++) {
            budget.acquire(Purpose.DEMO);
        }
        assertThat(budget.remaining(Purpose.DEMO)).isZero();
        assertThatThrownBy(() -> budget.acquire(Purpose.DEMO)).isInstanceOf(SearchException.class);
    }

    @Test
    void countIsKeptInAFileAcrossRestarts() {
        Clock clock = at("2026-10-15T00:00:00Z");
        budget(clock).acquire(Purpose.DEVELOPMENT);
        budget(clock).acquire(Purpose.DEVELOPMENT);
        assertThat(budget(clock).used()).isEqualTo(2);
        assertThat(budget(clock).remaining(Purpose.DEVELOPMENT)).isEqualTo(1);
        assertThat(budget(clock).remaining(Purpose.DEMO)).isEqualTo(3);
    }

    @Test
    void newMonthStartsAgain() {
        budget(at("2026-10-31T10:00:00Z")).acquire(Purpose.DEVELOPMENT);
        QueryBudget november = budget(at("2026-11-01T10:00:00Z"));
        assertThat(november.used()).isZero();
        november.acquire(Purpose.DEVELOPMENT);
        assertThat(november.used()).isEqualTo(1);
    }

    @Test
    void damagedFileStartsFromZero() throws Exception {
        java.nio.file.Files.writeString(dir.resolve("budget.json"), "{oops");
        assertThat(budget(at("2026-10-01T00:00:00Z")).used()).isZero();
    }
}
