package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import exceptions.AttemptRefused;
import exceptions.EntityDoesNotExist;
import exceptions.NoTestAvailable;
import exceptions.PhraseRefused;
import play.libs.Json;
import play.mvc.Result;
import play.mvc.Results;
import utilities.ShobdoLogger;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Turns the errors of the word test and phrase endpoints into JSON responses with the right status. */
/* package private */ final class TestApiResults {

    private static final ShobdoLogger log = new ShobdoLogger(TestApiResults.class);

    private TestApiResults() {}

    static Result run(final String endpoint, final Supplier<Result> action) {
        try {
            return action.get();
        } catch (EntityDoesNotExist ex) {
            return Results.notFound(error(ex.getMessage()));
        } catch (AttemptRefused ex) {
            return Results.status(409, error(ex.getMessage(), ex.getCode()));
        } catch (PhraseRefused ex) {
            final int status = PhraseRefused.PHRASE_EXISTS.equals(ex.getCode()) ? 409 : 400;
            return Results.status(status, error(ex.getMessage(), ex.getCode()));
        } catch (NoTestAvailable ex) {
            return Results.status(503, error(ex.getMessage()));
        } catch (IllegalArgumentException ex) {
            return Results.badRequest(error(ex.getMessage()));
        } catch (Exception ex) {
            log.error("@TA001 " + endpoint + " failed", ex);
            return Results.internalServerError(error("Internal error"));
        }
    }

    static JsonNode error(final String message) {
        return error(message, null);
    }

    static JsonNode error(final String message, final String code) {
        final Map<String, String> body = new LinkedHashMap<>();
        body.put("error", message);
        if (code != null) {
            body.put("code", code);
        }
        return Json.toJson(body);
    }
}
