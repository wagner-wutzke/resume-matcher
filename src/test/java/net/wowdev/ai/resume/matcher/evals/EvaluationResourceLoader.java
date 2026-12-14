package net.wowdev.ai.resume.matcher.evals;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public final class EvaluationResourceLoader {

  public byte[] read(String location, String dataKind) {
    if (location == null || location.isBlank()) {
      throw invalid(dataKind);
    }
    try (InputStream inputStream = open(location)) {
      return inputStream.readAllBytes();
    } catch (IOException | IllegalArgumentException exception) {
      throw invalid(dataKind);
    }
  }

  private InputStream open(String location) throws IOException {
    if (location.startsWith("classpath:")) {
      return new ClassPathResource(location.substring("classpath:".length())).getInputStream();
    }
    if (location.startsWith("file:")) {
      return Files.newInputStream(Path.of(URI.create(location)));
    }
    Path path = Path.of(location);
    if (Files.isRegularFile(path)) {
      return Files.newInputStream(path);
    }
    return new ClassPathResource(location).getInputStream();
  }

  private static EvaluationDataValidationException invalid(String dataKind) {
    return new EvaluationDataValidationException("Unable to read evaluation " + dataKind);
  }
}
