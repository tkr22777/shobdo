import unicodedata

from cleanup.unicode_merge import apply_in_memory, nfc, plan, report

PRE = "ছাড়া"  # ছাড়া, precomposed ড়
NUK = "ছাড়া"  # ছাড়া, nukta form (= NFC)


def meaning(text, synonyms=(), antonyms=(), example="উদাহরণ।"):
    return {
        "text": text,
        "exampleSentence": example,
        "synonyms": list(synonyms),
        "antonyms": list(antonyms),
        "partOfSpeech": "ক্রিয়া",
    }


def doc(_id, spelling, meanings, status="ACTIVE"):
    return {
        "_id": _id,
        "status": status,
        "spelling": spelling,
        "meanings": {f"M-{_id}-{i}": m for i, m in enumerate(meanings)},
    }


def run(docs):
    ops = plan(docs)
    return ops, apply_in_memory(docs, ops)


def active(docs):
    return [d for d in docs if d["status"] == "ACTIVE"]


def test_two_forms_of_one_word_become_one_entry_with_all_meanings():
    docs = [doc("a", NUK, [meaning("ক"), meaning("খ")]), doc("b", PRE, [meaning("গ")])]
    ops, after = run(docs)
    live = active(after)
    assert len(live) == 1 and live[0]["spelling"] == NUK
    assert {m["text"] for m in live[0]["meanings"].values()} == {"ক", "খ", "গ"}
    assert [d["status"] for d in after if d["_id"] == "b"] == [
        "DELETED"
    ]  # reversible, not removed


def test_the_entry_with_most_meanings_survives_and_every_meaning_keeps_its_id():
    docs = [doc("a", PRE, [meaning("গ")]), doc("b", NUK, [meaning("ক"), meaning("খ")])]
    _, after = run(docs)
    (live,) = active(after)
    assert live["_id"] == "b"
    assert set(live["meanings"]) == {"M-b-0", "M-b-1", "M-a-0"}


def test_same_meaning_text_is_not_duplicated_and_synonyms_are_unioned():
    docs = [
        doc("a", NUK, [meaning("ক", synonyms=["স১"])]),
        doc("b", PRE, [meaning("ক", synonyms=["স২"], antonyms=["বি"])]),
    ]
    _, after = run(docs)
    (m,) = active(after)[0]["meanings"].values()
    assert m["synonyms"] == ["স১", "স২"] and m["antonyms"] == ["বি"]


def test_three_variants_collapse_to_one():
    docs = [
        doc("a", NUK, [meaning("ক")]),
        doc("b", PRE, [meaning("খ")]),
        doc("c", PRE, [meaning("গ")]),
    ]
    _, after = run(docs)
    assert len(active(after)) == 1 and len(active(after)[0]["meanings"]) == 3


def test_a_lone_non_nfc_word_is_just_normalised():
    split = "কো"  # ক + ে + া  (NFC: ক + ো)
    docs = [doc("a", PRE, [meaning(split, synonyms=[split], example=split)])]
    ops, after = run(docs)
    live = active(after)[0]
    assert live["spelling"] == NUK
    (m,) = live["meanings"].values()
    assert (
        m["text"] == nfc(split)
        and m["synonyms"] == [nfc(split)]
        and m["exampleSentence"] == nfc(split)
    )
    assert [o["set"].get("status") for o in ops] == [None]  # nothing deleted


def test_a_word_that_is_already_clean_gets_no_operation():
    assert plan([doc("a", "শব্দ", [meaning("ক")])]) == []


def test_running_the_plan_twice_changes_nothing_the_second_time():
    docs = [
        doc("a", NUK, [meaning("ক")]),
        doc("b", PRE, [meaning("খ")]),
        doc("c", "শব্দ", [meaning("গ")]),
    ]
    _, once = run(docs)
    assert plan(active(once)) == []


def test_invariants_after_a_merge():
    docs = [
        doc("a", NUK, [meaning("ক")]),
        doc("b", PRE, [meaning("খ")]),
        doc("c", "আম", [meaning("গ")]),
    ]
    _, after = run(docs)
    live = active(after)
    spellings = [unicodedata.normalize("NFC", d["spelling"]) for d in live]
    assert len(spellings) == len(set(spellings))  # unique among ACTIVE
    assert all(d["spelling"] == nfc(d["spelling"]) for d in live)  # all NFC
    original_texts = {m["text"] for d in docs for m in d["meanings"].values()}
    assert original_texts == {
        m["text"] for d in live for m in d["meanings"].values()
    }  # nothing lost


def test_report_counts():
    docs = [
        doc("a", NUK, [meaning("ক")]),
        doc("b", PRE, [meaning("খ")]),
        doc("c", "আম", [meaning("গ")]),
    ]
    r = report(docs, plan(docs))
    assert (
        r["active words"] == 3
        and r["merged away (soft-deleted)"] == 1
        and r["active words after"] == 2
    )
    assert r["  meanings gained by merging"] == 1
