from types import SimpleNamespace

from gemini import ask_json, ask_json_with_usage, json_config


def test_requests_json_with_the_system_prompt():
    config = json_config("be brief")
    assert config.response_mime_type == "application/json"
    assert config.system_instruction == "be brief"


def test_all_four_safety_filters_are_off():
    # Dictionary words can be vulgar; a blocked response would silently lose a whole range.
    settings = json_config("x").safety_settings
    assert len(settings) == 4
    assert {str(s.threshold.value) for s in settings} == {"BLOCK_NONE"}
    assert len({s.category for s in settings}) == 4


class FakeClient:
    def __init__(self, response):
        self.models = SimpleNamespace(generate_content=lambda **kwargs: response)


def test_usage_reports_the_token_counts_and_finish_reason():
    response = SimpleNamespace(
        text="[1]",
        usage_metadata=SimpleNamespace(
            prompt_token_count=10,
            candidates_token_count=20,
            thoughts_token_count=5,
            total_token_count=35,
        ),
        candidates=[SimpleNamespace(finish_reason=SimpleNamespace(name="MAX_TOKENS"))],
    )
    assert ask_json_with_usage(FakeClient(response), "sys", "user") == (
        "[1]",
        {
            "prompt_tokens": 10,
            "output_tokens": 20,
            "thoughts_tokens": 5,
            "total_tokens": 35,
            "finish_reason": "MAX_TOKENS",
        },
    )
    assert ask_json(FakeClient(response), "sys", "user") == "[1]"


def test_an_empty_response_gives_empty_text_and_no_counts():
    response = SimpleNamespace(text=None, usage_metadata=None, candidates=None)
    text, usage = ask_json_with_usage(FakeClient(response), "sys", "user")
    assert text == "" and set(usage.values()) == {None}
