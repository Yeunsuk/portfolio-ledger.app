package com.yeunsuk.ledger.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** 코어는 JDK와 자기 자신만 안다 (DESIGN.md 4장). */
class CoreIndependenceTest {

    private static final Pattern FOREIGN_REFERENCE = Pattern.compile(
            "^import (?!(static )?(java\\.|com\\.yeunsuk\\.ledger\\.core\\.)).*|.*org\\.springframework.*");

    @Test
    void 코어는_JDK와_코어_패키지만_참조한다() throws IOException {
        List<Path> sources;
        try (var files = Files.walk(Path.of("src/main/java/com/yeunsuk/ledger/core"))) {
            sources = files.filter(f -> f.toString().endsWith(".java")).toList();
        }
        assertThat(sources).isNotEmpty();

        List<String> violations = new ArrayList<>();
        for (Path source : sources) {
            for (String line : Files.readAllLines(source)) {
                if (FOREIGN_REFERENCE.matcher(line).matches()) {
                    violations.add(source.getFileName() + ": " + line);
                }
            }
        }
        assertThat(violations).isEmpty();
    }
}
