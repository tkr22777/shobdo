package request;

import com.fasterxml.jackson.databind.JsonNode;
import common.objects.EntityStatus;
import exceptions.EntityDoesNotExist;
import exceptions.SuggestionRefused;
import org.joda.time.DateTime;
import org.joda.time.DateTimeZone;
import request.objects.RequestOperation;
import request.objects.TargetType;
import request.objects.UserRequest;
import request.stores.UserRequestStore;
import utilities.BanglaUtil;
import utilities.Constants;
import utilities.JsonUtil;
import word.objects.Word;
import word.WordLogic;

import javax.validation.constraints.NotNull;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/* Users can suggest one thing: a new word. A reviewer's approval creates it. */
public class UserRequestLogic {
    private final WordLogic wordLogic;
    private final UserRequestStore userRequestDao;

    public UserRequestLogic(final WordLogic wordLogic,
                            final UserRequestStore userRequestDao) {
        this.wordLogic = wordLogic;
        this.userRequestDao = userRequestDao;
    }

    private String generateUserRequestId() {
        return String.format("%s-%s", Constants.PREFIX_REQUEST_ID, UUID.randomUUID());
    }

    public List<UserRequest> getRequestsBySubmitter(final String submitterId) {
        return userRequestDao.listBySubmitterId(submitterId);
    }

    public List<UserRequest> getPendingRequests() {
        return userRequestDao.listPending();
    }

    public UserRequest getRequest(@NotNull final String requestId) {
        if (requestId == null || requestId.trim().length() == 0) {
            throw new IllegalArgumentException(Constants.MESSAGES_ID_NULLOREMPTY + requestId);
        }
        final UserRequest request = userRequestDao.get(requestId);
        if (request == null) {
            throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(requestId));
        }
        return request;
    }

    /* Stores a suggestion for a new word. Only the spelling is kept, trimmed and in NFC form.
       Throws SuggestionRefused for a spelling that is not acceptable, a word the dictionary
       already has, and a word that is already waiting for a reviewer. */
    public UserRequest createUserRequestForWordCreation(final JsonNode wordJNode, final String submitterId) {

        final String spelling = spellingOf(wordJNode);
        if (spelling.isEmpty() || BanglaUtil.containsForeignScript(spelling)) {
            throw new SuggestionRefused(SuggestionRefused.INVALID_SPELLING, "Not a Bengali spelling: '" + spelling + "'");
        }
        if (isInDictionary(spelling)) {
            throw new SuggestionRefused(SuggestionRefused.WORD_EXISTS, Constants.Messages.SpellingExists(spelling));
        }
        if (isWaitingForReview(spelling)) {
            throw new SuggestionRefused(SuggestionRefused.ALREADY_SUGGESTED, "Already suggested: '" + spelling + "'");
        }

        // The remaining checks: no id and no meanings in the body
        final Word createWord = (Word) JsonUtil.jNodeToObject(wordJNode, Word.class);
        createWord.setSpelling(spelling);
        wordLogic.validateCreateWordObject(createWord);

        final UserRequest createRequest = UserRequest.builder()
            .id(generateUserRequestId())
            .submitterId(submitterId)
            .targetIds(new HashMap<>())
            .targetType(TargetType.WORD)
            .operation(RequestOperation.CREATE)
            .requestBody(JsonUtil.objectToJNode(Collections.singletonMap(Constants.KEY_SPELLING, spelling)))
            .build();

        return userRequestDao.create(createRequest);
    }

    /* The spelling in a request body, trimmed and in NFC form; empty when there is none */
    private static String spellingOf(final JsonNode body) {
        final JsonNode spelling = body == null ? null : body.get(Constants.KEY_SPELLING);
        if (spelling == null || !spelling.isTextual()) {
            return "";
        }
        return BanglaUtil.normalize(spelling.asText()).trim();
    }

    private boolean isInDictionary(final String spelling) {
        try {
            wordLogic.getWordBySpelling(spelling);
            return true;
        } catch (EntityDoesNotExist ex) {
            return false;
        }
    }

    private static boolean isWordCreation(final UserRequest request) {
        return request.getTargetType() == TargetType.WORD && request.getOperation() == RequestOperation.CREATE;
    }

    private boolean isWaitingForReview(final String spelling) {
        for (final UserRequest pending : userRequestDao.listPending()) {
            if (isWordCreation(pending) && spelling.equals(spellingOf(pending.getRequestBody()))) {
                return true;
            }
        }
        return false;
    }

    //todo make transactional
    /* Creates the suggested word and closes the request. Requests of the kinds that could be
       made earlier (word updates, meaning changes) are refused and stay as they are. */
    public boolean approveUserRequest(final String requestId, final String approverId) {

        final UserRequest request = getRequest(requestId);
        if (!isWordCreation(request)) {
            throw new IllegalArgumentException(String.format(
                "Only new-word requests can be approved. Request %s is %s/%s.",
                requestId, request.getTargetType(), request.getOperation()));
        }
        wordLogic.createWord(request.getRequestBody());
        saveRequestAsMerged(approverId, request);
        return true;
    }

    private void saveRequestAsMerged(final String approverId, final UserRequest request) {
        request.setStatus(EntityStatus.DELETED);
        request.setDeleterId(approverId);
        final String deletionDateString = (new DateTime(DateTimeZone.UTC)).toString();
        request.setDeletionDate(deletionDateString);
        userRequestDao.update(request);
    }
}
