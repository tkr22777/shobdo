"""
models.py — TypedDicts mirroring the Shobdo REST API response shapes.

These are not validated at runtime — they exist to make type hints readable
and serve as living documentation of the API contract.
"""

from typing_extensions import TypedDict


class MeaningRecord(TypedDict, total=False):
    id: str
    text: str
    partOfSpeech: str | None  # NOUN, VERB, ADJECTIVE, ADVERB, ...
    synonyms: list[str]
    antonyms: list[str]
    exampleSentence: str | None
    status: str  # ACTIVE, DRAFT, PENDING, DELETED


class WordRecord(TypedDict, total=False):
    id: str
    spelling: str
    status: str  # ACTIVE, DRAFT, DELETED
    meanings: dict[str, MeaningRecord]  # meaningId → MeaningRecord
