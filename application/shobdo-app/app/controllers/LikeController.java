package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import common.stores.MongoStoreFactory;
import exceptions.EntityDoesNotExist;
import exceptions.LikeLimitReached;
import like.LikeLogic;
import like.stores.LikeStoreMongoImpl;
import play.libs.Json;
import play.mvc.BodyParser;
import play.mvc.Controller;
import play.mvc.Result;
import utilities.ShobdoLogger;
import word.stores.WordStoreMongoImpl;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class LikeController extends Controller {

    private static final ShobdoLogger log = new ShobdoLogger(LikeController.class);
    private static LikeLogic likeLogic;

    /* Values of "code" in an error answer, for the frontend to tell the cases apart */
    static final String CODE_LIKE_LIMIT_REACHED = "LIKE_LIMIT_REACHED";
    static final String CODE_WORD_NOT_FOUND = "WORD_NOT_FOUND";

    public LikeController() {
        likeLogic = new LikeLogic(
            new LikeStoreMongoImpl(MongoStoreFactory.getLikesCollection()),
            new WordStoreMongoImpl(MongoStoreFactory.getWordCollection()));
    }

    private Optional<String> getSessionUserId() {
        return Optional.ofNullable(session("userId"));
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result likeWord() {
        final Optional<String> userIdOpt = getSessionUserId();
        if (!userIdOpt.isPresent()) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Unauthorized")));
        }
        final JsonNode body = request().body().asJson();
        if (body == null || !body.has("wordId")) {
            return badRequest(Json.toJson(Collections.singletonMap("error", "wordId is required")));
        }
        final String wordId = body.get("wordId").asText();
        final String userId = userIdOpt.get();
        try {
            likeLogic.addLike(userId, wordId);
            final Map<String, Object> response = new HashMap<>();
            response.put("liked", true);
            response.put("wordId", wordId);
            return ok(Json.toJson(response));
        } catch (EntityDoesNotExist ex) {
            final Map<String, Object> response = new HashMap<>();
            response.put("error", "Word not found");
            response.put("code", CODE_WORD_NOT_FOUND);
            return notFound(Json.toJson(response));
        } catch (LikeLimitReached ex) {
            // 409: the request is fine, the user's likes are full; it works again after an unlike
            final Map<String, Object> response = new HashMap<>();
            response.put("error", "Like limit reached");
            response.put("code", CODE_LIKE_LIMIT_REACHED);
            response.put("limit", ex.getLimit());
            return status(CONFLICT, Json.toJson(response));
        } catch (Exception ex) {
            log.error("@LC001 likeWord error userId:" + userId + " wordId:" + wordId, ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to like")));
        }
    }

    public Result unlikeWord(final String wordId) {
        final Optional<String> userIdOpt = getSessionUserId();
        if (!userIdOpt.isPresent()) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Unauthorized")));
        }
        final String userId = userIdOpt.get();
        try {
            likeLogic.removeLike(userId, wordId);
            return ok();
        } catch (Exception ex) {
            log.error("@LC002 unlikeWord error userId:" + userId + " wordId:" + wordId, ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to unlike")));
        }
    }

    public Result getLikedWords() {
        final Optional<String> userIdOpt = getSessionUserId();
        if (!userIdOpt.isPresent()) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Unauthorized")));
        }
        final String userId = userIdOpt.get();
        try {
            final List<String> wordIds = likeLogic.getLikedWordIds(userId);
            return ok(Json.toJson(wordIds));
        } catch (Exception ex) {
            log.error("@LC003 getLikedWords error userId:" + userId, ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to get liked words")));
        }
    }

    /* The signed-in user's liked words with spelling and one meaning, newest like first */
    public Result listLikedWords() {
        final Optional<String> userIdOpt = getSessionUserId();
        if (!userIdOpt.isPresent()) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Unauthorized")));
        }
        final String userId = userIdOpt.get();
        try {
            return ok(Json.toJson(likeLogic.getLikedWords(userId)));
        } catch (Exception ex) {
            log.error("@LC005 listLikedWords error userId:" + userId, ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to get liked words")));
        }
    }

    public Result getLikeCount(final String wordId) {
        try {
            final long count = likeLogic.getLikeCount(wordId);
            final Map<String, Object> response = new HashMap<>();
            response.put("wordId", wordId);
            response.put("count", count);
            return ok(Json.toJson(response));
        } catch (Exception ex) {
            log.error("@LC004 getLikeCount error wordId:" + wordId, ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to get like count")));
        }
    }
}
