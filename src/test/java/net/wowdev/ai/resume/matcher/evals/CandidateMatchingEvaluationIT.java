package net.wowdev.ai.resume.matcher.evals;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.qdrant.client.QdrantClient;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import net.wowdev.ai.resume.matcher.ResumeMatcherApplication;
import net.wowdev.ai.resume.matcher.ingestion.CandidateEmbeddingDocumentBuilder;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchAggregator;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchRanker;
import net.wowdev.ai.resume.matcher.matching.CandidateMatchingProperties;
import net.wowdev.ai.resume.matcher.matching.RubricWeightsResolver;
import net.wowdev.ai.resume.matcher.model.Candidate;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

class CandidateMatchingEvaluationIT {

  @Test
  void shouldRunConfiguredEvaluation() {
    String productionCollection = productionCollection();
    EvaluationProperties properties =
        EvaluationProperties.fromSystemProperties(productionCollection);
    validateInputs(properties);

    try (ConfigurableApplicationContext context =
        new SpringApplicationBuilder(
                ResumeMatcherApplication.class, EvaluationTestConfiguration.class)
            .web(WebApplicationType.NONE)
            .run(
                "--resume.ingestion.enabled=false",
                "--spring.ai.chat.observations.log-prompt=false",
                "--spring.ai.chat.observations.log-completion=false",
                "--spring.ai.chat.observations.include-error-logging=false",
                "--spring.ai.chat.client.observations.log-prompt=false",
                "--spring.ai.chat.client.observations.log-completion=false",
                "--spring.ai.vectorstore.observations.log-query-response=false",
                "--spring.ai.tools.observations.include-content=false")) {
      EvaluationHarness evaluationHarness = context.getBean(EvaluationHarness.class);
      String chatModelId =
          context.getEnvironment().getProperty("spring.ai.openai.chat.model", "unknown");
      evaluationHarness.run(properties, productionCollection, chatModelId, "LIVE");
    }
  }

  private static void validateInputs(EvaluationProperties properties) {
    ObjectMapper objectMapper = new ObjectMapper();
    EvaluationResourceLoader resourceLoader = new EvaluationResourceLoader();
    List<GoldenJobCase> goldenSet =
        new GoldenSetLoader(objectMapper)
            .loadGoldenSet(
                new ByteArrayInputStream(
                    resourceLoader.read(properties.dataset(), "golden dataset")));
    CandidateFixtureLoader candidateFixtureLoader = new CandidateFixtureLoader(objectMapper);
    Map<String, Candidate> candidatesByEmail =
        candidateFixtureLoader.load(
            new ByteArrayInputStream(
                resourceLoader.read(properties.candidateFixtures(), "candidate fixtures")));
    candidateFixtureLoader.validateCoverage(goldenSet, candidatesByEmail);
  }

  private static String productionCollection() {
    return System.getProperty(
        "QDRANT_COLLECTION",
        System.getenv().getOrDefault("QDRANT_COLLECTION", "candidate-resumes"));
  }

  @TestConfiguration
  static class EvaluationTestConfiguration {

    @Bean
    EvaluationVectorStoreManager evaluationVectorStoreManager(
        QdrantClient qdrantClient, EmbeddingModel embeddingModel) {
      return new EvaluationVectorStoreManager(qdrantClient, embeddingModel);
    }

    @Bean
    EvaluationHarness evaluationHarness(
        GoldenSetLoader goldenSetLoader,
        CandidateFixtureLoader candidateFixtureLoader,
        EvaluationResourceLoader resourceLoader,
        EvaluationVectorStoreManager vectorStoreManager,
        CandidateEmbeddingDocumentBuilder documentBuilder,
        CandidateMatchRanker ranker,
        CandidateMatchAggregator aggregator,
        RubricWeightsResolver weightsResolver,
        CandidateMatchingProperties matchingProperties,
        ChatClient.Builder chatClientBuilder,
        ObjectMapper objectMapper) {
      return new EvaluationHarness(
          goldenSetLoader,
          candidateFixtureLoader,
          resourceLoader,
          vectorStoreManager,
          documentBuilder,
          ranker,
          aggregator,
          weightsResolver,
          matchingProperties,
          new RelevancyEvaluator(chatClientBuilder),
          objectMapper);
    }
  }
}
