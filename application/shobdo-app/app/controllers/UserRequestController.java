package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import common.stores.MongoStoreFactory;
import exceptions.SuggestionRefused;
import play.libs.Json;
import play.mvc.BodyParser;
import play.mvc.Controller;
import play.mvc.Result;
import request.UserRequestLogic;
import request.objects.UserRequest;
import request.stores.UserRequestStoreMongoImpl;
import utilities.ShobdoLogger;
import word.caches.WordCache;
import word.WordLogic;
import word.stores.WordStoreMongoImpl;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class UserRequestController extends Controller {

    private static UserRequestLogic requestLogic;
    private static final ShobdoLogger logger = new ShobdoLogger(UserRequestController.class);

    public UserRequestController() {
        WordStoreMongoImpl wordStoreMongo = new WordStoreMongoImpl(
            MongoStoreFactory.getWordCollection()
        );
        WordLogic wordLogic = new WordLogic(wordStoreMongo, WordCache.getCache());
        UserRequestStoreMongoImpl userStoreMongo = new UserRequestStoreMongoImpl(MongoStoreFactory.getUserRequestsCollection());
        requestLogic = new UserRequestLogic(wordLogic, userStoreMongo);
    }

    /** Returns the signed-in userId from the session, or null if not authenticated. */
    private String currentUserId() {
        return Optional.ofNullable(session("userId")).orElse(null);
    }

    /* A signed-in user suggests a new word. A refusal answers {"error", "code"}; see suggestionRefused. */
    @BodyParser.Of(BodyParser.Json.class)
    public Result createUserRequestForWordCreation() {
        final String submitterId = currentUserId();
        if (submitterId == null) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Sign in required")));
        }
        final JsonNode wordJson = request().body().asJson();
        return ControllerUtils.executeEndpoint("", "", "WordCreationRequest", new HashMap<>(),
            () -> {
                try {
                    return created(
                        requestLogic.createUserRequestForWordCreation(wordJson, submitterId)
                            .jsonNode()
                    );
                } catch (SuggestionRefused ex) {
                    return suggestionRefused(ex);
                }
            }
        );
    }

    /* 400 for a spelling that is not acceptable; 409 for a word the dictionary has or that is already suggested */
    private static Result suggestionRefused(final SuggestionRefused ex) {
        final Map<String, String> answer = new HashMap<>();
        answer.put("error", ex.getMessage());
        answer.put("code", ex.getCode());
        final int status = SuggestionRefused.INVALID_SPELLING.equals(ex.getCode()) ? BAD_REQUEST : CONFLICT;
        return status(status, Json.toJson(answer));
    }

    public Result getUserRequest(final String requestId) {
        return ControllerUtils.executeEndpoint("", "", "GetUserRequest", new HashMap<>(),
            () -> ok(requestLogic.getRequest(requestId).jsonNode())
        );
    }

    public Result listPendingRequests() {
        if (!ControllerUtils.hasMinRole("REVIEWER")) {
            return forbidden(Json.toJson(Collections.singletonMap("error", "Requires REVIEWER role or above")));
        }
        try {
            final List<UserRequest> requests = requestLogic.getPendingRequests();
            return ok(Json.toJson(requests));
        } catch (Exception ex) {
            logger.error("@URC002 listPendingRequests error", ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to load pending requests")));
        }
    }

    public Result getMyRequests() {
        final String submitterId = currentUserId();
        if (submitterId == null) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Sign in required")));
        }
        try {
            final List<UserRequest> requests = requestLogic.getRequestsBySubmitter(submitterId);
            return ok(Json.toJson(requests));
        } catch (Exception ex) {
            logger.error("@URC001 getMyRequests error", ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to load requests")));
        }
    }

    public Result approveUserRequest(final String requestId) {
        if (!ControllerUtils.hasMinRole("REVIEWER")) {
            return forbidden(Json.toJson(Collections.singletonMap("error", "Requires REVIEWER role or above")));
        }
        final String approverId = currentUserId();
        return ControllerUtils.executeEndpoint("", "", "ApproveUserRequest", new HashMap<>(),
            () -> {
                requestLogic.approveUserRequest(requestId, approverId);
                return ok();
            }
        );
    }
}
