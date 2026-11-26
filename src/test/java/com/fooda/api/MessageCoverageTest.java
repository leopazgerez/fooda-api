package com.fooda.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Every literal domain error message in main must be mentioned by some test.
 * Known ceiling: only literals right after the exception constructor (or named String constants) are extracted,
 * so messages built with String.format or concatenation are matched by their literal prefix only; and the search
 * is a plain substring match over all test sources, so a mention in a comment would also count.
 */
class MessageCoverageTest {

    private static final String EX = "new (?:ValidationException|ConflictException|ResourceNotFoundException)\\(\\s*"
            + "(?:(?:\"[^\"]*\"|null|[A-Za-z_.]+)\\s*,\\s*)?";
    private static final Pattern LITERAL = Pattern.compile(EX + "\"([^\"]+)\"");
    private static final Pattern CONSTANT = Pattern.compile(EX + "(?:[A-Za-z]+\\.)*([A-Z][A-Z_]+)\\b");
    private static final Pattern CONSTANT_DEF = Pattern.compile("String\\s+([A-Z][A-Z_]+)\\s*=\\s*\"([^\"]+)\"");

    private static String read(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new IllegalStateException(p.toString(), e);
        }
    }

    private static Stream<String> sources(String root) throws IOException {
        try (Stream<Path> s = Files.walk(Path.of(root))) {
            return s.filter(p -> p.toString().endsWith(".java")).map(MessageCoverageTest::read)
                    .collect(Collectors.toList()).stream();
        }
    }

    private static String key(String message) {
        int i = message.indexOf('%');
        return (i < 0 ? message : message.substring(0, i)).trim();
    }

    @Test
    void everyDomainErrorMessageIsExercisedByATest() throws IOException {
        String main = sources("src/main/java").collect(Collectors.joining("\n"));
        String tests = sources("src/test/java").collect(Collectors.joining("\n"));

        Map<String, String> constants = new HashMap<>();
        Matcher d = CONSTANT_DEF.matcher(main);
        while (d.find()) constants.put(d.group(1), d.group(2));

        TreeSet<String> keys = new TreeSet<>();
        Matcher l = LITERAL.matcher(main);
        while (l.find()) keys.add(key(l.group(1)));
        Matcher c = CONSTANT.matcher(main);
        while (c.find()) {
            String text = constants.get(c.group(1));
            if (text != null) keys.add(key(text));
        }
        assertThat(keys).as("messages extracted from main").hasSizeGreaterThan(100);

        TreeSet<String> uncovered = keys.stream().filter(k -> !k.isEmpty() && !tests.contains(k))
                .collect(Collectors.toCollection(TreeSet::new));
        assertThat(uncovered).as("messages no test mentions").isEmpty();
    }
}
