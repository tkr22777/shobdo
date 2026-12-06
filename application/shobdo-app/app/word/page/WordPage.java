package word.page;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import word.objects.Meaning;
import word.objects.Word;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * The HTML page of one word for search engines and link previews (GET /bn/word/:spelling for
 * crawlers). It holds what a visitor sees in the app: every meaning with its part of speech,
 * example, synonyms and antonyms, the synonyms and antonyms linking to their own pages, plus
 * schema.org markup. Pure: no I/O.
 */
public final class WordPage {

    public static final String SITE = "https://www.shobdo.info";
    public static final String IMAGE = SITE + "/images/shobdo-og-image.png";
    static final int DESCRIPTION_LIMIT = 155; // characters, as search results show

    private WordPage() {
    }

    public static String url(final String spelling) {
        try {
            return SITE + "/bn/word/" + URLEncoder.encode(spelling, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String title(final String spelling) {
        return spelling + " অর্থ কী – বাংলা অভিধান | শব্দ";
    }

    /** "<word> (<part of speech>): <meaning>; <meaning> …" cut at a whole character. */
    public static String description(final Word word) {
        final StringBuilder sb = new StringBuilder(word.getSpelling());
        final List<Meaning> meanings = meanings(word);
        if (meanings.isEmpty()) {
            sb.append(" শব্দের অর্থ, উদাহরণ ও সমার্থক শব্দ।");
        } else {
            final String pos = text(meanings.get(0).getPartOfSpeech());
            sb.append(pos.isEmpty() ? "" : " (" + pos + ")").append(": ");
            final List<String> texts = new ArrayList<>();
            for (final Meaning m : meanings) {
                if (!text(m.getText()).isEmpty()) texts.add(text(m.getText()));
            }
            sb.append(String.join("; ", texts));
        }
        return cut(sb.toString(), DESCRIPTION_LIMIT);
    }

    public static String html(final Word word) {
        final String spelling = word.getSpelling();
        final String url = url(spelling);
        final String title = title(spelling);
        final String description = description(word);

        final StringBuilder h = new StringBuilder(4096);
        h.append("<!DOCTYPE html>\n<html lang=\"bn\">\n<head>\n<meta charset=\"UTF-8\">\n")
            .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
            .append("<title>").append(esc(title)).append("</title>\n")
            .append(meta("name", "description", description))
            .append("<link rel=\"canonical\" href=\"").append(url).append("\">\n")
            .append(meta("property", "og:type", "article"))
            .append(meta("property", "og:site_name", "শব্দ - বাংলা অভিধান"))
            .append(meta("property", "og:title", title))
            .append(meta("property", "og:description", description))
            .append(meta("property", "og:url", url))
            .append(meta("property", "og:image", IMAGE))
            .append(meta("name", "twitter:card", "summary_large_image"))
            .append(meta("name", "twitter:title", title))
            .append(meta("name", "twitter:description", description))
            .append(meta("name", "twitter:image", IMAGE))
            .append("<script type=\"application/ld+json\">").append(jsonLd(word, url)).append("</script>\n")
            .append("</head>\n<body>\n<header><a href=\"").append(SITE).append("/\">শব্দ - বাংলা অভিধান</a></header>\n")
            .append("<main>\n<article>\n<h1>").append(esc(spelling)).append("</h1>\n");

        final List<Meaning> meanings = meanings(word);
        if (meanings.isEmpty()) {
            h.append("<p>এই শব্দের অর্থ এখনো যোগ হয়নি।</p>\n");
        } else {
            h.append("<ol>\n");
            for (final Meaning m : meanings) {
                h.append("<li>");
                if (!text(m.getPartOfSpeech()).isEmpty()) {
                    h.append("<p><em>").append(esc(m.getPartOfSpeech())).append("</em></p>");
                }
                h.append("<p>").append(esc(text(m.getText()))).append("</p>");
                if (!text(m.getExampleSentence()).isEmpty()) {
                    h.append("<p>উদাহরণ: ").append(esc(m.getExampleSentence())).append("</p>");
                }
                h.append(wordLinks("সমার্থক শব্দ", m.getSynonyms(), spelling))
                    .append(wordLinks("বিপরীত শব্দ", m.getAntonyms(), spelling))
                    .append("</li>\n");
            }
            h.append("</ol>\n");
        }
        h.append("</article>\n</main>\n</body>\n</html>\n");
        return h.toString();
    }

    /** Meanings in the order the app shows them. */
    static List<Meaning> meanings(final Word word) {
        return word.getMeanings() == null ? Collections.emptyList() : new ArrayList<>(word.getMeanings().values());
    }

    private static String wordLinks(final String label, final Collection<String> words, final String self) {
        if (words == null || words.isEmpty()) return "";
        final List<String> links = new ArrayList<>();
        for (final String w : new TreeSet<>(words)) {
            final String t = text(w);
            if (t.isEmpty() || t.equals(self)) continue;
            links.add("<a href=\"" + url(t) + "\">" + esc(t) + "</a>");
        }
        return links.isEmpty() ? "" : "<p>" + label + ": " + String.join(", ", links) + "</p>";
    }

    static String jsonLd(final Word word, final String url) {
        final JsonNodeFactory f = JsonNodeFactory.instance;
        final ObjectNode set = f.objectNode()
            .put("@type", "DefinedTermSet").put("name", "শব্দ - বাংলা অভিধান").put("url", SITE + "/");
        final ObjectNode term = f.objectNode()
            .put("@context", "https://schema.org").put("@type", "DefinedTerm")
            .put("name", word.getSpelling()).put("url", url).put("inLanguage", "bn");
        final List<Meaning> meanings = meanings(word);
        if (!meanings.isEmpty() && !text(meanings.get(0).getText()).isEmpty()) {
            term.put("description", text(meanings.get(0).getText()));
        }
        term.set("inDefinedTermSet", set);
        // no "<" at all inside the script element, so text like "</script>" cannot end it early
        return term.toString().replace("<", "\\u003c");
    }

    private static String meta(final String attr, final String key, final String value) {
        return "<meta " + attr + "=\"" + key + "\" content=\"" + esc(value) + "\">\n";
    }

    static String esc(final String s) {
        return text(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String text(final String s) {
        return s == null ? "" : s.trim();
    }

    /** At most {@code limit} characters (code points), ending with "…" when cut. */
    static String cut(final String s, final int limit) {
        if (s.codePointCount(0, s.length()) <= limit) return s;
        final int end = s.offsetByCodePoints(0, limit - 1);
        return s.substring(0, end).trim() + "…";
    }
}
