package unit;

import com.fasterxml.jackson.databind.JsonNode;
import common.objects.EntityStatus;
import exceptions.EntityDoesNotExist;
import exceptions.SuggestionRefused;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import request.UserRequestLogic;
import request.objects.RequestOperation;
import request.objects.TargetType;
import request.objects.UserRequest;
import request.stores.UserRequestStore;
import utilities.JsonUtil;
import word.WordLogic;
import word.objects.Word;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyZeroInteractions;
import static org.mockito.Mockito.when;

/** Suggesting a new word and approving it, with WordLogic and the request store mocked. */
public class UserRequestLogicTest {

    private static final String SUBMITTER = "USR-request-test-submitter";
    private static final String REVIEWER = "USR-request-test-reviewer";
    private static final String REQUEST_ID = "REQ-request-test";
    private static final String SPELLING = "বাঁশ";

    /* পড়া typed with the one-letter ড় (U+09DC), and its NFC form: ড (U+09A1) + nukta (U+09BC) */
    private static final String PRECOMPOSED = "পড়া";
    private static final String NFC = "পড়া";

    private WordLogic mockWordLogic;
    private UserRequestStore mockStore;
    private UserRequestLogic requestLogic;

    /* The dictionary has no word and nothing is waiting, unless a test says otherwise */
    @Before
    public void setup() {
        mockWordLogic = mock(WordLogic.class);
        mockStore = mock(UserRequestStore.class);
        when(mockWordLogic.getWordBySpelling(anyString())).thenThrow(new EntityDoesNotExist("no such word"));
        when(mockStore.listPending()).thenReturn(new ArrayList<>());
        when(mockStore.create(any(UserRequest.class))).thenAnswer(invocation -> invocation.getArgument(0));
        requestLogic = new UserRequestLogic(mockWordLogic, mockStore);
    }

    private static JsonNode body(final String json) {
        return JsonUtil.jStringToJNode(json);
    }

    private static JsonNode spellingBody(final String spelling) {
        return JsonUtil.objectToJNode(Collections.singletonMap("spelling", spelling));
    }

    private static UserRequest storedRequest(final TargetType targetType, final RequestOperation operation,
                                             final JsonNode requestBody) {
        return UserRequest.builder()
            .id(REQUEST_ID)
            .submitterId(SUBMITTER)
            .targetIds(new HashMap<>())
            .targetType(targetType)
            .operation(operation)
            .requestBody(requestBody)
            .build();
    }

    private void wordIsInDictionary(final String spelling) {
        doReturn(Word.builder().id("WD-request-test").spelling(spelling).build())
            .when(mockWordLogic).getWordBySpelling(spelling);
    }

    private void assertRefused(final String expectedCode, final JsonNode requestBody) {
        try {
            requestLogic.createUserRequestForWordCreation(requestBody, SUBMITTER);
            fail("Expected the suggestion to be refused with " + expectedCode);
        } catch (SuggestionRefused refused) {
            assertEquals(expectedCode, refused.getCode());
        }
        verify(mockStore, never()).create(any());
    }

    /* Suggesting a new word */

    @Test
    public void suggestWord_newWord_storesTheSpellingWithTheSubmitter() {
        final UserRequest request = requestLogic.createUserRequestForWordCreation(spellingBody(SPELLING), SUBMITTER);

        final ArgumentCaptor<UserRequest> stored = ArgumentCaptor.forClass(UserRequest.class);
        verify(mockStore).create(stored.capture());
        assertEquals(request, stored.getValue());
        assertEquals(SUBMITTER, request.getSubmitterId());
        assertEquals(TargetType.WORD, request.getTargetType());
        assertEquals(RequestOperation.CREATE, request.getOperation());
        assertEquals(EntityStatus.ACTIVE, request.getStatus());
        assertTrue(request.getId().startsWith("REQ-"));
        assertEquals(spellingBody(SPELLING), request.getRequestBody());
    }

    @Test
    public void suggestWord_spellingWithSpacesAndPrecomposedLetter_storesTrimmedNfcSpelling() {
        final UserRequest request =
            requestLogic.createUserRequestForWordCreation(spellingBody("  " + PRECOMPOSED + " \n"), SUBMITTER);

        assertEquals(spellingBody(NFC), request.getRequestBody());
        // the dictionary and the remaining checks see the same form
        verify(mockWordLogic).getWordBySpelling(NFC);
        final ArgumentCaptor<Word> validated = ArgumentCaptor.forClass(Word.class);
        verify(mockWordLogic).validateCreateWordObject(validated.capture());
        assertEquals(NFC, validated.getValue().getSpelling());
    }

    @Test
    public void suggestWord_bodyWithOtherWordFields_storesOnlyTheSpelling() {
        final UserRequest request = requestLogic.createUserRequestForWordCreation(
            body("{\"spelling\":\"" + SPELLING + "\",\"meanings\":{}}"), SUBMITTER);

        assertEquals(spellingBody(SPELLING), request.getRequestBody());
    }

    @Test
    public void suggestWord_remainingChecksFail_storesNothing() {
        doThrow(new IllegalArgumentException("User provided id")).when(mockWordLogic).validateCreateWordObject(any());

        try {
            requestLogic.createUserRequestForWordCreation(
                body("{\"spelling\":\"" + SPELLING + "\",\"id\":\"WD-given\"}"), SUBMITTER);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            verify(mockStore, never()).create(any());
        }
    }

    @Test
    public void suggestWord_noSpelling_refusedAsInvalidSpelling() {
        assertRefused(SuggestionRefused.INVALID_SPELLING, body("{}"));
    }

    @Test
    public void suggestWord_noBody_refusedAsInvalidSpelling() {
        assertRefused(SuggestionRefused.INVALID_SPELLING, null);
    }

    @Test
    public void suggestWord_blankSpelling_refusedAsInvalidSpelling() {
        assertRefused(SuggestionRefused.INVALID_SPELLING, spellingBody("  \t "));
    }

    @Test
    public void suggestWord_spellingIsNotText_refusedAsInvalidSpelling() {
        assertRefused(SuggestionRefused.INVALID_SPELLING, body("{\"spelling\":5}"));
    }

    @Test
    public void suggestWord_foreignScript_refusedAsInvalidSpelling() {
        assertRefused(SuggestionRefused.INVALID_SPELLING, spellingBody("शब्द")); // Devanagari
        assertRefused(SuggestionRefused.INVALID_SPELLING, spellingBody("বাঁশش")); // one Arabic letter
    }

    @Test
    public void suggestWord_wordIsInDictionary_refusedAsWordExists() {
        wordIsInDictionary(SPELLING);

        assertRefused(SuggestionRefused.WORD_EXISTS, spellingBody(SPELLING));
    }

    @Test
    public void suggestWord_wordIsInDictionaryInAnotherUnicodeForm_refusedAsWordExists() {
        wordIsInDictionary(NFC);

        assertRefused(SuggestionRefused.WORD_EXISTS, spellingBody(" " + PRECOMPOSED));
    }

    @Test
    public void suggestWord_sameWordIsWaiting_refusedAsAlreadySuggested() {
        when(mockStore.listPending()).thenReturn(Collections.singletonList(
            storedRequest(TargetType.WORD, RequestOperation.CREATE, spellingBody(SPELLING))));

        assertRefused(SuggestionRefused.ALREADY_SUGGESTED, spellingBody(SPELLING));
    }

    /* A request stored before spellings were trimmed and normalised still counts */
    @Test
    public void suggestWord_sameWordIsWaitingInAnotherUnicodeForm_refusedAsAlreadySuggested() {
        when(mockStore.listPending()).thenReturn(Collections.singletonList(
            storedRequest(TargetType.WORD, RequestOperation.CREATE, spellingBody(PRECOMPOSED + " "))));

        assertRefused(SuggestionRefused.ALREADY_SUGGESTED, spellingBody(NFC));
    }

    @Test
    public void suggestWord_otherRequestsAreWaiting_storesTheRequest() {
        when(mockStore.listPending()).thenReturn(Arrays.asList(
            storedRequest(TargetType.WORD, RequestOperation.CREATE, spellingBody("অন্যশব্দ")),
            storedRequest(TargetType.WORD, RequestOperation.UPDATE, spellingBody(SPELLING)),
            storedRequest(TargetType.MEANING, RequestOperation.DELETE, null)));

        requestLogic.createUserRequestForWordCreation(spellingBody(SPELLING), SUBMITTER);

        verify(mockStore).create(any(UserRequest.class));
    }

    /* Approving */

    @Test
    public void approve_newWordRequest_createsTheWordAndMarksTheRequestMerged() {
        final UserRequest request = storedRequest(TargetType.WORD, RequestOperation.CREATE, spellingBody(SPELLING));
        when(mockStore.get(REQUEST_ID)).thenReturn(request);

        assertTrue(requestLogic.approveUserRequest(REQUEST_ID, REVIEWER));

        verify(mockWordLogic).createWord(spellingBody(SPELLING));
        final ArgumentCaptor<UserRequest> updated = ArgumentCaptor.forClass(UserRequest.class);
        verify(mockStore).update(updated.capture());
        assertEquals(REQUEST_ID, updated.getValue().getId());
        assertEquals(EntityStatus.DELETED, updated.getValue().getStatus());
        assertEquals(REVIEWER, updated.getValue().getDeleterId());
        assertNotNull(updated.getValue().getDeletionDate());
    }

    @Test
    public void approve_wordCannotBeCreated_requestStaysPending() {
        final UserRequest request = storedRequest(TargetType.WORD, RequestOperation.CREATE, spellingBody(SPELLING));
        when(mockStore.get(REQUEST_ID)).thenReturn(request);
        when(mockWordLogic.createWord(any(JsonNode.class))).thenThrow(new IllegalArgumentException("Spelling exists"));

        try {
            requestLogic.approveUserRequest(REQUEST_ID, REVIEWER);
            fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            verify(mockStore, never()).update(any());
            assertEquals(EntityStatus.ACTIVE, request.getStatus());
        }
    }

    @Test
    public void approve_requestOfAnEarlierKind_refusedAndNothingIsWritten() {
        final Object[][] earlierKinds = {
            {TargetType.WORD, RequestOperation.UPDATE},
            {TargetType.WORD, RequestOperation.DELETE},
            {TargetType.MEANING, RequestOperation.CREATE},
            {TargetType.MEANING, RequestOperation.UPDATE},
            {TargetType.MEANING, RequestOperation.DELETE},
        };
        for (final Object[] kind : earlierKinds) {
            final UserRequest request = storedRequest((TargetType) kind[0], (RequestOperation) kind[1],
                body("{\"spelling\":\"" + SPELLING + "\",\"text\":\"একটি অর্থ\"}"));
            when(mockStore.get(REQUEST_ID)).thenReturn(request);

            try {
                requestLogic.approveUserRequest(REQUEST_ID, REVIEWER);
                fail("Expected " + kind[0] + "/" + kind[1] + " to be refused");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains(kind[0] + "/" + kind[1]));
            }
            assertEquals(EntityStatus.ACTIVE, request.getStatus());
            assertNull(request.getDeleterId());
        }
        // nothing reached the dictionary and no request was changed
        verifyZeroInteractions(mockWordLogic);
        verify(mockStore, never()).update(any());
    }

    @Test(expected = EntityDoesNotExist.class)
    public void approve_unknownRequest_throwsEntityDoesNotExist() {
        requestLogic.approveUserRequest("REQ-no-such-request", REVIEWER);
    }
}
