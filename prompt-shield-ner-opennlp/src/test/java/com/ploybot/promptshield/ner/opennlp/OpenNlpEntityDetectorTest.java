package com.ploybot.promptshield.ner.opennlp;

import com.ploybot.promptshield.ner.DetectedEntity;
import opennlp.tools.namefind.NameFinderME;
import opennlp.tools.namefind.NameSample;
import opennlp.tools.namefind.NameSampleDataStream;
import opennlp.tools.namefind.TokenNameFinderFactory;
import opennlp.tools.namefind.TokenNameFinderModel;
import opennlp.tools.sentdetect.SentenceModel;
import opennlp.tools.tokenize.TokenizerModel;
import opennlp.tools.util.ObjectStream;
import opennlp.tools.util.PlainTextByLineStream;
import opennlp.tools.util.Span;
import opennlp.tools.util.TrainingParameters;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OpenNlpEntityDetectorTest {

    private static final String[] FIRST_NAMES = {"John", "Mary", "Peter", "Laura", "David", "Sarah", "James", "Emma"};
    private static final String[] LAST_NAMES = {"Smith", "Jones", "Brown", "Taylor", "Wilson", "Evans", "Walker", "White"};
    private static final String[] TEMPLATES = {
            "My name is <START:person> %s %s <END> .",
            "Please call <START:person> %s %s <END> tomorrow .",
            "The invoice was sent to <START:person> %s %s <END> yesterday .",
            "I spoke with <START:person> %s %s <END> about the contract .",
            "The meeting is on Monday at the office .",
            "Please send the report before Friday ."
    };

    private static OpenNlpEntityDetector detector;

    @BeforeAll
    static void loadModels() throws IOException {
        detector = new OpenNlpEntityDetector(
                new SentenceModel(resource("/opennlp-en-ud-ewt-sentence-1.3-2.5.4.bin")),
                new TokenizerModel(resource("/opennlp-en-ud-ewt-tokens-1.3-2.5.4.bin")),
                trainPersonModel(), null, null);
    }

    @Test
    void positionsPointIntoTheOriginalText() {
        // Irregular spacing and a second sentence: both broke positions rebuilt from joined tokens
        String text = "The meeting is on Monday.   My name is John   Smith.";

        List<DetectedEntity> entities = detector.detect(text);

        assertThat(entities).hasSize(1);
        DetectedEntity entity = entities.get(0);
        assertThat(entity.getType()).isEqualTo("PERSON");
        assertThat(entity.getValue()).isEqualTo("John   Smith");
        assertThat(text.substring(entity.getStart(), entity.getEnd())).isEqualTo(entity.getValue());
    }

    @Test
    void eachOccurrenceOfARepeatedNameGetsItsOwnPosition() {
        String text = "My name is Mary Jones. Please call Mary Jones tomorrow.";

        List<DetectedEntity> entities = detector.detect(text);

        assertThat(entities).extracting(DetectedEntity::getStart)
                .containsExactly(text.indexOf("Mary Jones"), text.lastIndexOf("Mary Jones"));
        assertThat(entities).allSatisfy(e ->
                assertThat(text.substring(e.getStart(), e.getEnd())).isEqualTo("Mary Jones"));
    }

    @Test
    void nameSpansAreMappedThroughTokenSpans() {
        String text = "x. Dr  Ana  Ruiz, hi";
        Span[] tokens = {new Span(0, 2), new Span(4, 7), new Span(9, 13), new Span(13, 14), new Span(15, 17)};

        List<DetectedEntity> entities = OpenNlpEntityDetector.toEntities(
                text, 3, tokens, new Span[]{new Span(1, 3, "person", 0.9)}, "PERSON");

        assertThat(entities).containsExactly(new DetectedEntity("PERSON", "Ana  Ruiz", 7, 16));
        assertThat(entities.get(0).getConfidence()).isEqualTo(0.9);
    }

    @Test
    void emptyTextHasNoEntities() {
        assertThat(detector.detect("")).isEmpty();
        assertThat(detector.detect(null)).isEmpty();
    }

    private static InputStream resource(String path) {
        InputStream stream = OpenNlpEntityDetectorTest.class.getResourceAsStream(path);
        assertThat(stream).as(path).isNotNull();
        return stream;
    }

    /** A tiny model, serialized and read back the way the detector loads the real ones. */
    private static TokenNameFinderModel trainPersonModel() throws IOException {
        StringBuilder data = new StringBuilder();
        for (String first : FIRST_NAMES) {
            for (String last : LAST_NAMES) {
                for (String template : TEMPLATES) {
                    data.append(String.format(template, first, last)).append('\n');
                }
            }
        }
        byte[] bytes = data.toString().getBytes(StandardCharsets.UTF_8);
        TrainingParameters parameters = TrainingParameters.defaultParams();
        parameters.put(TrainingParameters.CUTOFF_PARAM, 1);
        try (ObjectStream<NameSample> samples = new NameSampleDataStream(
                new PlainTextByLineStream(() -> new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            TokenNameFinderModel model = NameFinderME.train(
                    "en", "person", samples, parameters, new TokenNameFinderFactory());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            model.serialize(out);
            return new TokenNameFinderModel(new ByteArrayInputStream(out.toByteArray()));
        }
    }
}
