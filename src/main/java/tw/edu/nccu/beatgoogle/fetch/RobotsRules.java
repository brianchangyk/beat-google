package tw.edu.nccu.beatgoogle.fetch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The rules of one site's {@code robots.txt} for our crawler: {@code User-agent},
 * {@code Disallow} and {@code Allow} lines with path prefixes. The group naming our agent
 * is used if there is one, otherwise the {@code *} group. The longest matching prefix
 * wins; on a tie {@code Allow} wins. Wildcards ({@code *}, {@code $}) are not supported.
 */
public final class RobotsRules {

    private record Rule(boolean allow, String prefix) {
    }

    private record Group(List<String> agents, List<Rule> rules) {
    }

    private final List<Rule> rules;
    private final boolean blockEverything;

    private RobotsRules(List<Rule> rules, boolean blockEverything) {
        this.rules = rules;
        this.blockEverything = blockEverything;
    }

    /** Everything may be crawled (e.g. the site has no robots.txt). */
    public static RobotsRules allowAll() {
        return new RobotsRules(List.of(), false);
    }

    /** Nothing may be crawled (e.g. robots.txt returned a server error). */
    public static RobotsRules disallowAll() {
        return new RobotsRules(List.of(), true);
    }

    /** Parses robots.txt text for the crawler named {@code agent}. */
    public static RobotsRules parse(String text, String agent) {
        List<Group> groups = new ArrayList<>();
        Group current = null;
        boolean lastWasAgent = false;
        for (String rawLine : text.split("\\R")) {
            String line = rawLine.replaceAll("#.*", "").strip();
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String field = line.substring(0, colon).strip().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).strip();
            if (field.equals("user-agent")) {
                if (current == null || !lastWasAgent) {
                    current = new Group(new ArrayList<>(), new ArrayList<>());
                    groups.add(current);
                }
                current.agents().add(value.toLowerCase(Locale.ROOT));
                lastWasAgent = true;
            } else if ((field.equals("disallow") || field.equals("allow")) && current != null) {
                if (!value.isEmpty()) {
                    current.rules().add(new Rule(field.equals("allow"), value));
                }
                lastWasAgent = false;
            }
        }
        List<Rule> own = rulesFor(groups, agent.toLowerCase(Locale.ROOT));
        return new RobotsRules(own != null ? own : rulesFor(groups, "*"), false);
    }

    private static List<Rule> rulesFor(List<Group> groups, String agent) {
        List<Rule> rules = null;
        for (Group group : groups) {
            if (group.agents().contains(agent)) {
                if (rules == null) {
                    rules = new ArrayList<>();
                }
                rules.addAll(group.rules());
            }
        }
        return rules;
    }

    /** {@code true} if {@code pathAndQuery} (e.g. {@code /a/b?x=1}) may be crawled. */
    public boolean isAllowed(String pathAndQuery) {
        if (blockEverything) {
            return false;
        }
        Rule best = null;
        if (rules != null) {
            for (Rule rule : rules) {
                if (pathAndQuery.startsWith(rule.prefix())
                        && (best == null || rule.prefix().length() > best.prefix().length()
                            || (rule.prefix().length() == best.prefix().length() && rule.allow()))) {
                    best = rule;
                }
            }
        }
        return best == null || best.allow();
    }
}
