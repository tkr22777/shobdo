package unit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;
import word.objects.Meaning;
import word.objects.Word;
import word.page.WordPage;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WordPageTest {

    private static Meaning meaning(final String id, final String pos, final String text, final String example,
                                   final String[] synonyms, final String[] antonyms) {
        return Meaning.builder().id(id).partOfSpeech(pos).text(text).exampleSentence(example)
            .synonyms(new HashSet<>(Arrays.asList(synonyms)))
            .antonyms(new HashSet<>(Arrays.asList(antonyms))).build();
    }

    private static Word word(final String spelling, final Meaning... meanings) {
        final LinkedHashMap<String, Meaning> map = new LinkedHashMap<>();
        for (final Meaning m : meanings) map.put(m.getId(), m);
        final Word w = Word.builder().id("WD-1").spelling(spelling).build();
        w.setMeanings(new java.util.HashMap<>(map));
        return w;
    }

    private static final Word ABHIMAN = word("অভিমান",
        meaning("M1", "বিশেষ্য", "অহংকার, গর্ব, দেমাক", "তার কথায় অভিমান ঝরে পড়ল।",
            new String[]{"গর্ব", "দর্প"}, new String[]{"বিনয়"}));

    @Test
    public void page_holdsEveryPartOfTheEntry() {
        final String html = WordPage.html(ABHIMAN);
        assertTrue(html.contains("<h1>অভিমান</h1>"));
        assertTrue(html.contains("<em>বিশেষ্য</em>"));
        assertTrue(html.contains("অহংকার, গর্ব, দেমাক"));
        assertTrue(html.contains("উদাহরণ: তার কথায় অভিমান ঝরে পড়ল।"));
        assertTrue(html.contains("সমার্থক শব্দ: "));
        assertTrue(html.contains("বিপরীত শব্দ: "));
    }

    @Test
    public void synonymsAndAntonyms_linkToTheirOwnPages() {
        final String html = WordPage.html(ABHIMAN);
        assertTrue(html.contains("<a href=\"" + WordPage.url("গর্ব") + "\">গর্ব</a>"));
        assertTrue(html.contains("<a href=\"" + WordPage.url("বিনয়") + "\">বিনয়</a>"));
    }

    @Test
    public void aSynonymThatIsTheWordItself_isNotLinked() {
        final Word w = word("জল", meaning("M1", "বিশেষ্য", "পানি", "", new String[]{"জল", "পানি"}, new String[]{}));
        final String html = WordPage.html(w);
        assertFalse(html.contains(">জল</a>"));
        assertTrue(html.contains(">পানি</a>"));
    }

    @Test
    public void head_hasTitleDescriptionCanonicalAndPreviewImage() {
        final String html = WordPage.html(ABHIMAN);
        assertTrue(html.contains("<title>অভিমান অর্থ কী – বাংলা অভিধান | শব্দ</title>"));
        assertTrue(html.contains("<meta name=\"description\" content=\"অভিমান (বিশেষ্য): অহংকার, গর্ব, দেমাক\">"));
        assertTrue(html.contains("<link rel=\"canonical\" href=\"https://www.shobdo.info/bn/word/%E0%A6%85%E0%A6%AD%E0%A6%BF%E0%A6%AE%E0%A6%BE%E0%A6%A8\">"));
        assertTrue(html.contains("og:image\" content=\"https://www.shobdo.info/images/shobdo-og-image.png\""));
    }

    @Test
    public void page_doesNotRedirect() {
        assertFalse(WordPage.html(ABHIMAN).contains("location"));
    }

    @Test
    public void description_isCutAtAWholeCharacter() {
        final StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 100; i++) longText.append("অর্থ ");
        final Word w = word("শব্দ", meaning("M1", "", longText.toString(), "", new String[]{}, new String[]{}));
        final String d = WordPage.description(w);
        assertEquals(155, d.codePointCount(0, d.length()));
        assertTrue(d.endsWith("…"));
        assertTrue(d.startsWith("শব্দ: অর্থ"));
    }

    @Test
    public void description_joinsAllMeanings() {
        final Word w = word("কাল",
            meaning("M1", "বিশেষ্য", "সময়", "", new String[]{}, new String[]{}),
            meaning("M2", "বিশেষণ", "কালো", "", new String[]{}, new String[]{}));
        final String d = WordPage.description(w);
        assertTrue(d.contains("সময়"));
        assertTrue(d.contains("কালো"));
        assertTrue(d.contains("; "));
    }

    @Test
    public void aWordWithoutMeanings_stillGetsAPage() {
        final Word w = Word.builder().id("WD-2").spelling("নতুন").build();
        final String html = WordPage.html(w);
        assertTrue(html.contains("<h1>নতুন</h1>"));
        assertTrue(html.contains("এই শব্দের অর্থ এখনো যোগ হয়নি।"));
        assertTrue(WordPage.description(w).startsWith("নতুন শব্দের অর্থ"));
    }

    @Test
    public void textIsEscaped() {
        final Word w = word("ক", meaning("M1", "", "<b>\"x\" & y</b>", "", new String[]{}, new String[]{}));
        final String html = WordPage.html(w);
        assertTrue(html.contains("&lt;b&gt;&quot;x&quot; &amp; y&lt;/b&gt;"));
        assertFalse(html.contains("<b>"));
    }

    @Test
    public void structuredData_isValidJsonAndCannotEndTheScriptEarly() throws Exception {
        final Word w = word("ক", meaning("M1", "", "a </script> b", "", new String[]{}, new String[]{}));
        final String html = WordPage.html(w);
        final int start = html.indexOf("<script type=\"application/ld+json\">") + "<script type=\"application/ld+json\">".length();
        final String json = html.substring(start, html.indexOf("</script>", start));
        final JsonNode node = new ObjectMapper().readTree(json);
        assertEquals("DefinedTerm", node.get("@type").asText());
        assertEquals("ক", node.get("name").asText());
        assertEquals("a </script> b", node.get("description").asText());
        assertEquals("DefinedTermSet", node.get("inDefinedTermSet").get("@type").asText());
    }
}
