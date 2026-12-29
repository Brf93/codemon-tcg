package ar.edu.utn.frc.tup.piii.game.engine;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * El motor no usa fuentes de azar predecibles: nada de {@code Collections.shuffle} sin
 * generador, {@code new Random}, {@code ThreadLocalRandom} ni {@code Math.random}.
 */
class EngineRandomSourceTest {

    private static final Path ENGINE = Path.of("src/main/java/ar/edu/utn/frc/tup/piii/game/engine");
    private static final Pattern PREDICTABLE = Pattern.compile(
        "Collections\\.shuffle\\((?:[^(),]|\\([^()]*\\))*\\)"
            + "|new\\s+(?:java\\.util\\.)?Random\\b|ThreadLocalRandom|Math\\.random");

    @Test
    void engineDoesNotUsePredictableRandomness() throws IOException {
        try (Stream<Path> files = Files.walk(ENGINE)) {
            List<String> offenders = files
                .filter(file -> file.toString().endsWith(".java"))
                .flatMap(EngineRandomSourceTest::offendingLines)
                .toList();
            assertThat(offenders).isEmpty();
        }
    }

    private static Stream<String> offendingLines(Path file) {
        try {
            return Files.readAllLines(file).stream()
                .filter(line -> PREDICTABLE.matcher(line).find())
                .map(line -> file.getFileName() + ": " + line.trim());
        } catch (IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }
}
