package com.ploybot.promptshield.ner.opennlp;

import com.ploybot.promptshield.ner.DetectedEntity;
import com.ploybot.promptshield.ner.EntityDetector;
import opennlp.tools.namefind.NameFinderME;
import opennlp.tools.namefind.TokenNameFinderModel;
import opennlp.tools.sentdetect.SentenceDetectorME;
import opennlp.tools.sentdetect.SentenceModel;
import opennlp.tools.tokenize.TokenizerME;
import opennlp.tools.tokenize.TokenizerModel;
import opennlp.tools.util.Span;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class OpenNlpEntityDetector implements EntityDetector {

    private static final Logger logger = LoggerFactory.getLogger(OpenNlpEntityDetector.class);

    private final SentenceModel sentenceModel;
    private final TokenizerModel tokenizerModel;
    private final TokenNameFinderModel personModel;
    private final TokenNameFinderModel locationModel;
    private final TokenNameFinderModel organizationModel;

    public OpenNlpEntityDetector() {
        this.sentenceModel = loadModel("/models/en-sent.bin");
        this.tokenizerModel = loadModel("/models/en-token.bin");
        this.personModel = loadModel("/models/en-ner-person.bin");
        this.locationModel = loadModel("/models/en-ner-location.bin");
        this.organizationModel = loadModel("/models/en-ner-organization.bin");
    }

    /** Uses the given models; a {@code null} name finder model disables that entity type. */
    public OpenNlpEntityDetector(SentenceModel sentenceModel, TokenizerModel tokenizerModel,
                                 TokenNameFinderModel personModel, TokenNameFinderModel locationModel,
                                 TokenNameFinderModel organizationModel) {
        this.sentenceModel = sentenceModel;
        this.tokenizerModel = tokenizerModel;
        this.personModel = personModel;
        this.locationModel = locationModel;
        this.organizationModel = organizationModel;
    }

    @SuppressWarnings("unchecked")
    private <T> T loadModel(String path) {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            if (is == null) {
                logger.warn("Model not found: {}", path);
                return null;
            }
            if (path.contains("sent")) {
                return (T) new SentenceModel(is);
            } else if (path.contains("token")) {
                return (T) new TokenizerModel(is);
            } else if (path.contains("person")) {
                return (T) new TokenNameFinderModel(is);
            } else if (path.contains("location")) {
                return (T) new TokenNameFinderModel(is);
            } else if (path.contains("organization")) {
                return (T) new TokenNameFinderModel(is);
            }
        } catch (IOException e) {
            logger.error("Failed to load model: {}", path, e);
        }
        return null;
    }

    @Override
    public List<DetectedEntity> detect(String text) {
        List<DetectedEntity> entities = new ArrayList<>();

        if (text == null || text.isEmpty()) {
            return entities;
        }
        if (sentenceModel == null || tokenizerModel == null) {
            logger.warn("OpenNLP models not loaded, skipping detection");
            return entities;
        }

        SentenceDetectorME sentenceDetector = new SentenceDetectorME(sentenceModel);
        TokenizerME tokenizer = new TokenizerME(tokenizerModel);
        NameFinderME personFinder = personModel != null ? new NameFinderME(personModel) : null;
        NameFinderME locationFinder = locationModel != null ? new NameFinderME(locationModel) : null;
        NameFinderME organizationFinder = organizationModel != null ? new NameFinderME(organizationModel) : null;

        // Character spans, not strings: positions must point into the original text
        for (Span sentence : sentenceDetector.sentPosDetect(text)) {
            Span[] tokenSpans = tokenizer.tokenizePos(sentence.getCoveredText(text).toString());
            String[] tokens = Span.spansToStrings(tokenSpans, sentence.getCoveredText(text));

            detectEntities(text, sentence.getStart(), tokenSpans, tokens, personFinder, "PERSON", entities);
            detectEntities(text, sentence.getStart(), tokenSpans, tokens, locationFinder, "LOCATION", entities);
            detectEntities(text, sentence.getStart(), tokenSpans, tokens, organizationFinder, "ORGANIZATION", entities);
        }

        return entities;
    }

    private static void detectEntities(String text, int sentenceStart, Span[] tokenSpans, String[] tokens,
                                       NameFinderME nameFinder, String entityType, List<DetectedEntity> entities) {
        if (nameFinder == null || tokens.length == 0) {
            return;
        }
        Span[] names = nameFinder.find(tokens);
        entities.addAll(toEntities(text, sentenceStart, tokenSpans, names, entityType));
    }

    /**
     * Maps name spans, which index tokens, to character positions in {@code text}.
     *
     * @param sentenceStart offset of the sentence in {@code text}
     * @param tokenSpans    character spans of the tokens, relative to the sentence
     * @param names         spans over token indexes, end exclusive
     */
    static List<DetectedEntity> toEntities(String text, int sentenceStart, Span[] tokenSpans, Span[] names,
                                           String entityType) {
        List<DetectedEntity> entities = new ArrayList<>(names.length);
        for (Span name : names) {
            int start = sentenceStart + tokenSpans[name.getStart()].getStart();
            int end = sentenceStart + tokenSpans[name.getEnd() - 1].getEnd();
            entities.add(new DetectedEntity(entityType, text.substring(start, end), start, end, name.getProb()));
        }
        return entities;
    }

    @Override
    public String getName() {
        return "OpenNLP";
    }

    @Override
    public boolean isAvailable() {
        return sentenceModel != null && tokenizerModel != null;
    }
}
