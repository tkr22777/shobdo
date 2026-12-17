package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import common.stores.MongoStoreFactory;
import phrase.PhraseLogic;
import phrase.objects.Phrase;
import phrase.objects.PhraseKind;
import phrase.stores.PhraseStoreMongoImpl;
import play.libs.Json;
import play.mvc.BodyParser;
import play.mvc.Controller;
import play.mvc.Result;
import utilities.JsonUtil;

import java.util.Collections;
import java.util.function.Supplier;

/** Idioms and proverbs. Reads are public; creating, changing and deleting need ADMIN. */
public class PhraseController extends Controller {

    private final PhraseLogic phraseLogic;

    public PhraseController() {
        phraseLogic = new PhraseLogic(new PhraseStoreMongoImpl(MongoStoreFactory.getPhrasesCollection()));
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result createPhrase() {
        return asAdmin("createPhrase", () -> created(Json.toJson(phraseLogic.create(phraseOf(request().body().asJson())))));
    }

    public Result getPhrase(final String id) {
        return TestApiResults.run("getPhrase", () -> ok(Json.toJson(phraseLogic.get(id))));
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result updatePhrase(final String id) {
        return asAdmin("updatePhrase", () -> {
            final Phrase input = phraseOf(request().body().asJson());
            input.setId(null); // the id is the one in the address
            return ok(Json.toJson(phraseLogic.update(id, input)));
        });
    }

    public Result deletePhrase(final String id) {
        return asAdmin("deletePhrase", () -> {
            phraseLogic.delete(id);
            return ok();
        });
    }

    /** Body {"query": "...", "kind": "IDIOM" | "PROVERB" (optional)}; Bengali goes in the body, not the address. */
    @BodyParser.Of(BodyParser.Json.class)
    public Result searchPhrases() {
        return TestApiResults.run("searchPhrases", () -> {
            final JsonNode body = request().body().asJson();
            return ok(Json.toJson(phraseLogic.search(text(body, "query"), kindOf(body))));
        });
    }

    /** Body {"word": "...", "kind": optional}: the phrases that contain this word. */
    @BodyParser.Of(BodyParser.Json.class)
    public Result phrasesWithWord() {
        return TestApiResults.run("phrasesWithWord", () -> {
            final JsonNode body = request().body().asJson();
            return ok(Json.toJson(phraseLogic.withWord(text(body, "word"), kindOf(body))));
        });
    }

    /** ?kind=IDIOM (default) | PROVERB: the phrase of the day, the same for everyone on a UTC date. */
    public Result phraseOfTheDay(final String kind) {
        return TestApiResults.run("phraseOfTheDay", () -> {
            final PhraseKind k = kindOf(kind);
            return ok(Json.toJson(phraseLogic.ofTheDay(k == null ? PhraseKind.IDIOM : k,
                java.time.LocalDate.now(java.time.ZoneOffset.UTC))));
        });
    }

    /** ?kind=IDIOM | PROVERB, or either when left out: a random phrase. */
    public Result randomPhrase(final String kind) {
        return TestApiResults.run("randomPhrase", () -> ok(Json.toJson(phraseLogic.random(kindOf(kind)))));
    }

    /** ?kind=IDIOM | PROVERB, or both when left out. */
    public Result countPhrases(final String kind) {
        return TestApiResults.run("countPhrases", () ->
            ok(Json.toJson(Collections.singletonMap("count", phraseLogic.count(kindOf(kind))))));
    }

    private static Result asAdmin(final String endpoint, final Supplier<Result> action) {
        if (!ControllerUtils.hasMinRole("ADMIN")) {
            return forbidden(TestApiResults.error("Requires ADMIN role or above"));
        }
        return TestApiResults.run(endpoint, action);
    }

    private static Phrase phraseOf(final JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new IllegalArgumentException("a JSON object is required");
        }
        try {
            return (Phrase) JsonUtil.jNodeToObject(body, Phrase.class);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("not a valid phrase: " + ex.getMessage());
        }
    }

    private static String text(final JsonNode body, final String field) {
        return body != null && body.hasNonNull(field) ? body.get(field).asText() : "";
    }

    private static PhraseKind kindOf(final JsonNode body) {
        return kindOf(body != null && body.hasNonNull("kind") ? body.get("kind").asText() : null);
    }

    private static PhraseKind kindOf(final String kind) {
        if (kind == null || kind.isEmpty()) {
            return null;
        }
        try {
            return PhraseKind.valueOf(kind);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("kind must be IDIOM or PROVERB");
        }
    }
}
