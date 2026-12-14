package net.wowdev.ai.resume.matcher.evals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EvaluationResourceLoaderTest {

  @TempDir Path temporaryDirectory;

  private final EvaluationResourceLoader loader = new EvaluationResourceLoader();

  @Test
  void shouldReadClasspathResource() {
    byte[] bytes = loader.read("classpath:evals/recruiter-golden-set.json", "golden dataset");

    assertThat(bytes).isNotEmpty();
  }

  @Test
  void shouldReadFileUriAndPlainPath() throws Exception {
    Path file = temporaryDirectory.resolve("fixture.json");
    Files.writeString(file, "fixture");

    assertThat(
            new String(
                loader.read(file.toUri().toString(), "fixture corpus"), StandardCharsets.UTF_8))
        .isEqualTo("fixture");
    assertThat(new String(loader.read(file.toString(), "fixture corpus"), StandardCharsets.UTF_8))
        .isEqualTo("fixture");
  }

  @Test
  void shouldHidePathAndIoDetailsFromReadErrors() {
    assertThatThrownBy(() -> loader.read("file:/missing/private/path.json", "fixture corpus"))
        .isInstanceOf(EvaluationDataValidationException.class)
        .hasMessage("Unable to read evaluation fixture corpus")
        .hasNoCause();
  }
}
