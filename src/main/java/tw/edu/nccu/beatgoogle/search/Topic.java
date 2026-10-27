package tw.edu.nccu.beatgoogle.search;

import java.util.ArrayList;
import java.util.List;
import tw.edu.nccu.beatgoogle.model.Keyword;
import tw.edu.nccu.beatgoogle.text.TextNormalizer;

/**
 * The site's topic: one keyword added to every search, so all results stay on that topic
 * (e.g. 職涯). Chinese and mixed queries get the Chinese topic, English-only queries the
 * English one (so they still go to google.com). The topic is sent to Google and counts like a
 * typed keyword (also for coverage). It is not added if the user already typed it.
 */
public final class Topic {

    /**
     * A query with the topic added.
     *
     * @param keywords the keywords to match: the typed ones, plus the topic if it was added
     * @param query    the text sent to Google
     * @param topic    the topic for this query (added or already typed), or null if there is none
     */
    public record Applied(List<Keyword> keywords, String query, Keyword topic) {
    }

    private final Keyword chinese;
    private final Keyword english;

    /**
     * @param chinese topic for Chinese and mixed queries (blank = none)
     * @param english topic for English-only queries (blank = none)
     * @param weight  the topic's weight in scoring (typed keywords have 1.0)
     */
    public Topic(String chinese, String english, double weight, TextNormalizer normalizer) {
        this.chinese = keyword(chinese, weight, normalizer);
        this.english = keyword(english, weight, normalizer);
    }

    /** No topic: queries stay as typed. */
    public static Topic none() {
        return new Topic("", "", 1.0, new TextNormalizer());
    }

    /** Adds the topic to the typed keywords and query (the language is chosen from the typed keywords). */
    public Applied apply(List<Keyword> keywords, String query) {
        Keyword topic = SearchLocale.forKeywords(keywords) == SearchLocale.EN ? english : chinese;
        if (topic == null) {
            return new Applied(keywords, query, null);
        }
        if (alreadyTyped(keywords, topic.text())) {
            return new Applied(keywords, query, topic);
        }
        List<Keyword> withTopic = new ArrayList<>(keywords);
        withTopic.add(topic);
        String typed = query == null ? "" : query.strip();
        String text = topic.display().contains(" ") ? "\"" + topic.display() + "\"" : topic.display();
        return new Applied(withTopic, typed.isEmpty() ? text : typed + " " + text, topic);
    }

    /** Chinese: some keyword contains the topic. English: some keyword has it as a whole word. */
    private static boolean alreadyTyped(List<Keyword> keywords, String topic) {
        for (Keyword k : keywords) {
            boolean found = TextNormalizer.containsCjk(topic)
                    ? k.text().contains(topic)
                    : (" " + k.text() + " ").contains(" " + topic + " ");
            if (found) {
                return true;
            }
        }
        return false;
    }

    private static Keyword keyword(String text, double weight, TextNormalizer normalizer) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String display = text.strip().replaceAll("\\s+", " ");
        return new Keyword(normalizer.normalize(display), weight, display);
    }
}
