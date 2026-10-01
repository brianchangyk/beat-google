package tw.edu.nccu.beatgoogle.search;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.YearMonth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/**
 * Counts paid searches per calendar month and per day in a small JSON file, so the free
 * SerpApi plan (250 searches/month) is never used up by accident. Development may use
 * {@code monthlyLimit - demoReserve} searches a month; the demo may use all of them. The whole
 * site may make at most {@code dailyLimit} paid searches a day (0 = no daily limit), so one
 * person playing with the page cannot use up the month. Cached searches are free and never
 * reach this class.
 */
public class QueryBudget {

    private static final Logger log = LoggerFactory.getLogger(QueryBudget.class);

    private record Usage(String month, int used, String day, int usedToday) {
    }

    private final Path file;
    private final int monthlyLimit;
    private final int demoReserve;
    private final int dailyLimit;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();

    /** A budget without a daily limit. */
    public QueryBudget(Path file, int monthlyLimit, int demoReserve, Clock clock) {
        this(file, monthlyLimit, demoReserve, 0, clock);
    }

    public QueryBudget(Path file, int monthlyLimit, int demoReserve, int dailyLimit, Clock clock) {
        this.file = file;
        this.monthlyLimit = monthlyLimit;
        this.demoReserve = demoReserve;
        this.dailyLimit = dailyLimit;
        this.clock = clock;
    }

    /**
     * Records one paid search.
     *
     * @throws SearchException ({@code BUDGET}) if {@code purpose} has no searches left this month
     */
    public synchronized void acquire(Purpose purpose) {
        int used = used();
        if (used >= limitFor(purpose)) {
            String why = purpose == Purpose.DEVELOPMENT
                    ? "the last " + demoReserve + " searches of the month are kept for the demo"
                    : "the monthly limit of " + monthlyLimit + " searches is reached";
            throw new SearchException(SearchException.Kind.BUDGET,
                    "no searches left this month (" + used + " used; " + why + ")");
        }
        if (remainingToday() <= 0) {
            throw new SearchException(SearchException.Kind.BUDGET, "no new searches left today (" + dailyLimit
                    + " per day); searches made before still work, or try again tomorrow");
        }
        save(new Usage(month(), used + 1, today(), usedToday() + 1));
    }

    /** Paid searches so far this month. */
    public synchronized int used() {
        Usage usage = load();
        return usage != null && usage.month().equals(month()) ? usage.used() : 0;
    }

    /** Searches {@code purpose} may still make now: the smaller of what is left this month and today. */
    public synchronized int remaining(Purpose purpose) {
        return Math.min(Math.max(0, limitFor(purpose) - used()), remainingToday());
    }

    /** Searches {@code purpose} may still make this month (ignoring the daily limit). */
    public synchronized int remainingThisMonth(Purpose purpose) {
        return Math.max(0, limitFor(purpose) - used());
    }

    /** Paid searches still allowed today for the whole site ({@code Integer.MAX_VALUE} without a daily limit). */
    public synchronized int remainingToday() {
        return dailyLimit <= 0 ? Integer.MAX_VALUE : Math.max(0, dailyLimit - usedToday());
    }

    private int usedToday() {
        Usage usage = load();
        return usage != null && today().equals(usage.day()) ? usage.usedToday() : 0;
    }

    private String today() {
        return java.time.LocalDate.now(clock).toString();
    }

    private int limitFor(Purpose purpose) {
        return purpose == Purpose.DEMO ? monthlyLimit : monthlyLimit - demoReserve;
    }

    private String month() {
        return YearMonth.now(clock).toString();
    }

    private Usage load() {
        if (!Files.exists(file)) {
            return null;
        }
        try {
            return json.readValue(file.toFile(), Usage.class);
        } catch (RuntimeException e) {
            log.warn("ignoring damaged budget file {}: {}", file, e.getMessage());
            return null;
        }
    }

    private void save(Usage usage) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path tmp = Files.createTempFile(file.toAbsolutePath().getParent(), "budget", ".tmp");
            json.writeValue(tmp.toFile(), usage);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new SearchException(SearchException.Kind.FAILED, "cannot write the budget file " + file, e);
        }
    }
}
