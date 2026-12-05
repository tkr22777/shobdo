package word.stores;

import word.objects.Word;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public interface WordStore {
     /* returns ACTIVE words (id + spelling only) whose spelling starts with the prefix, taken literally,
        at most `limit` of them, in no promised order */
     List<Word> searchWords(String spellingPrefix, int limit);

     /* CRUDL */
     Word create(Word word);
     Word getById(String wordId);
     Word getBySpelling(String spelling);
     /* returns the ACTIVE words with these ids in one query, in no promised order; ids without such a word are left out */
     List<Word> getByIds(Collection<String> wordIds);
     Word getRandomWord();
     Word getWordAtIndex(int index);
     Word update(Word word);
     void delete(String wordId);
     ArrayList<Word> list(String startWordId, int limit);

     List<Word> getRandomWords(int count);

     /** Number of ACTIVE (not soft-deleted) words. */
     long countActive();

     /* For test/admin purpose */
     long count();
     void deleteAll();
}
